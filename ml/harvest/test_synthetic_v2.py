import json
import unittest
from importlib.util import find_spec
from pathlib import Path
from tempfile import TemporaryDirectory

import synthetic as base
import synthetic_v2 as paired


class PairedHarvestTest(unittest.TestCase):
    def test_deterministic_simulation_uses_only_previous_covariates(self):
        for crop, farm in (("banano", "SIM-B17"), ("platano", "SIM-P17")):
            weeks = list(paired.simulate(crop, farm))
            self.assertEqual(weeks, list(paired.simulate(crop, farm)))
            self.assertEqual(base.WEEKS, len(weeks))
            for i, potential in enumerate(base.simulate(crop, farm)):
                expected = round(potential * paired.harvest_factor(weeks[:i]), 2)
                self.assertEqual(expected, weeks[i].harvested_kg)
                self.assertTrue(all(value >= 0 for value in weeks[i]))
                self.assertLessEqual(weeks[i].disease_pct, 100)
                self.assertLessEqual(weeks[i].soil_moisture_pct, 100)

    def test_all_seven_covariates_have_delayed_effects_without_reusing_harvest(self):
        weeks = [paired.Week(400, 27, 10, 34, 10, 4, 7, 0)] * 6
        initial = paired.harvest_factor(weeks)
        for key, lag, value in [
            ("temperature_c", 2, 31), ("rainfall_mm", 4, 15), ("soil_moisture_pct", 3, 22),
            ("irrigation_mm", 2, 0), ("nitrogen_kg_ha", 6, 12), ("bunch_age_weeks", 1, 9),
            ("disease_pct", 1, 20),
        ]:
            changed = weeks.copy()
            changed[-lag] = changed[-lag]._replace(**{key: value})
            self.assertNotEqual(initial, paired.harvest_factor(changed))
        self.assertEqual(initial, paired.harvest_factor([w._replace(harvested_kg=1) for w in weeks]))

    def test_reads_exact_generated_csv_and_rejects_modified_or_incomplete_series(self):
        with TemporaryDirectory() as directory:
            path = Path(directory) / "banano.csv"
            paired.write_csv(path, "banano")
            farms = paired.read_farms(path)
            self.assertEqual(16, len(farms["train"]))
            self.assertEqual(4, len(farms["test"]))
            self.assertTrue(farms["train"].keys().isdisjoint(farms["test"]))
            self.assertEqual(list(paired.simulate("banano", "SIM-B17")), farms["test"]["SIM-B17"])
            original = path.read_text()
            first_row = original.splitlines()[1].split(",")
            for column, replacement in [(0, "SIM-P01"), (1, "2022-01-10"), (2, "42"), (3, "test"),
                                        (4, "field"), (5, "platano"), (6, "999"), (8, "nan"), (12, "")]:
                altered = first_row.copy()
                altered[column] = replacement
                with self.subTest(column=column), self.assertRaises(ValueError):
                    path.write_text(original.replace(",".join(first_row), ",".join(altered), 1))
                    paired.read_farms(path)
            path.write_text("\n".join(original.splitlines()[:-1]))
            with self.assertRaises(ValueError):
                paired.read_farms(path)

    def test_uses_exact_v1_prefix_then_current_values_and_four_week_means(self):
        weeks = [paired.Week(i, *(i + k for k in range(7))) for i in range(1, 53)]
        for horizon in base.HORIZONS:
            row, scale = paired.features(weeks, horizon)
            expected, expected_scale = base.features(list(range(1, 53)), horizon)
            self.assertEqual((expected, expected_scale), (row[:8], scale))
            self.assertEqual(list(range(52, 59)), row[8:15])
            self.assertEqual([50.5 + k for k in range(7)], row[15:])
        with self.assertRaises(ValueError):
            paired.features(weeks[:-1], 1)

    def test_unseen_observations_change_only_the_target(self):
        weeks = list(paired.simulate("banano", "SIM-B01"))
        for horizon in base.HORIZONS:
            target = 51 + horizon
            changed = weeks[:52] + [paired.Week(*([999999] * 8))] * horizon
            row, = paired.examples({"farm": changed}, horizon, target, target + 1)
            self.assertEqual((*paired.features(weeks[:52], horizon), 999999), row)

    @unittest.skipUnless(find_spec("catboost"), "requires ml/harvest/requirements.txt")
    def test_paired_models_reload_reproduce_scores_and_exclude_purged_observations(self):
        from catboost import CatBoostRegressor

        with TemporaryDirectory() as directory:
            output = Path(directory)
            paired.generate(output)
            report = json.loads((output / "metrics.json").read_text())
            self.assertLess(report["last_training_target"], report["first_test_origin"])
            cases = json.loads((output / "parity.json").read_text())
            self.assertEqual(368, len(cases))
            for crop in ("banano", "platano"):
                farms = paired.read_farms(output / f"{crop}.csv")
                models = []
                for version, width in (("v1", 8), ("v2", 22)):
                    model = CatBoostRegressor()
                    model.load_model(str(output / f"{crop}_{version}.cbm"))
                    self.assertEqual(list(paired.FEATURE_NAMES[:width]), model.feature_names_)
                    info = json.loads((output / f"{crop}_{version}.json").read_text())["model_info"]
                    self.assertEqual(("synthetic", crop, "kg", version),
                                     (info["source"], info["crop"], info["unit"], info["version"]))
                    models.append(model)
                for key in ("depth", "iterations", "learning_rate", "random_seed", "grow_policy"):
                    self.assertEqual(models[0].get_param(key), models[1].get_param(key))
                scores = paired.evaluate(*models, farms["test"])
                self.assertEqual(report["crops"][crop]["horizons"], scores)
                self.assertEqual(list(base.HORIZONS), [row["horizon"] for row in scores])
                for row in scores:
                    self.assertEqual(208, row["count"])
                    for method in ("v1", "v2", "mean_4w", "seasonal_5w"):
                        self.assertGreaterEqual(row[method]["mae"], 0)
                        self.assertGreaterEqual(row[method]["wape_percent"], 0)

                # All weeks from the first test origin onward must be irrelevant to fit.
                for weeks in farms["train"].values():
                    del weeks[base.TRAIN_END:]
                v1, v2, count = paired.train(crop, farms["train"])
                self.assertEqual(10528, count)
                expected = [case for case in cases if case["crop"] == crop]
                self.assertEqual(expected, list(paired.parity_cases(crop, v1, v2, farms["test"])))
