import json
import unittest
from importlib.util import find_spec
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import Mock

import synthetic


class SyntheticHarvestTest(unittest.TestCase):
    def test_generated_farms_are_reproducible_distinct_and_disjoint(self):
        with TemporaryDirectory() as directory:
            path = Path(directory) / "banano.csv"
            synthetic.write_csv(path, "banano")
            rows = synthetic.read_farms(path)
            self.assertEqual(16, len(rows["train"]))
            self.assertEqual(4, len(rows["test"]))
            self.assertTrue(rows["train"].keys().isdisjoint(rows["test"]))
            self.assertEqual(list(synthetic.simulate("banano", "SIM-B17")), rows["test"]["SIM-B17"])
            self.assertNotEqual(rows["test"]["SIM-B17"], rows["test"]["SIM-B18"])
            self.assertNotEqual(list(synthetic.simulate("platano", "SIM-B17")), rows["test"]["SIM-B17"])

    def test_rejects_mislabeled_or_modified_data(self):
        with TemporaryDirectory() as directory:
            path = Path(directory) / "banano.csv"
            synthetic.write_csv(path, "banano")
            original = path.read_text()
            first_kg = original.splitlines()[1].split(",")[2]
            for field, invalid in [("banano", "platano"), ("synthetic", "field"), ("train", "test"),
                                   ("SIM-B01", "SIM-P01"), (first_kg, "0")]:
                with self.subTest(field=field), self.assertRaises(ValueError):
                    path.write_text(original.replace(field, invalid, 1))
                    synthetic.read_farms(path)

    def test_features_use_four_lags_moving_means_and_target_minus_52(self):
        for horizon in range(1, 8):
            row, scale = synthetic.features(list(range(1, 53)), horizon)
            self.assertEqual(46, scale)
            self.assertEqual([horizon, 52/46, 51/46, 50/46, 49/46, 50.5/46, 48.5/46, horizon/46], row)
            doubled, scale = synthetic.features(list(range(2, 105, 2)), horizon)
            self.assertEqual(row, doubled)
            self.assertEqual(92, scale)

    def test_checks_history_horizon_and_zero_scale(self):
        self.assertEqual(([1] + [0] * 7, 1), synthetic.features([0] * 52, 1))
        for size, horizon in [(51, 1), (52, 0), (52, 8)]:
            with self.assertRaises(ValueError):
                synthetic.features([1] * size, horizon)

    def test_future_measurements_never_enter_inputs_scale_or_baseline(self):
        known = list(range(1, 53))
        for horizon in range(1, 8):
            target = 51 + horizon
            values = known + [999] * (horizon - 1) + [888]
            row, = synthetic.examples({"farm": values}, horizon, target, target + 1)
            self.assertEqual((*synthetic.features(known, horizon), 888, 50.5), row)

    def test_seasonal_reference_is_centered_on_target_minus_52_at_all_horizons(self):
        values = list(range(synthetic.WEEKS))
        model = Mock()
        model.predict.return_value = [1.0] * 52
        scores = synthetic.evaluate(model, {"farm": values})
        for row in scores:
            self.assertEqual(52, row["seasonal_5w"]["mae"])
            self.assertEqual(row["horizon"] + 1.5, row["mean_4w"]["mae"])

    @unittest.skipUnless(find_spec("catboost"), "requires ml/harvest/requirements.txt")
    def test_trains_two_numeric_models_without_using_purged_targets(self):
        from catboost import CatBoostRegressor

        with TemporaryDirectory() as directory:
            output = Path(directory)
            synthetic.generate(output)
            report = json.loads((output / "metrics.json").read_text())
            self.assertLess(report["last_training_target"], report["first_test_origin"])
            self.assertEqual("synthetic", report["source"])
            cases = json.loads((output / "parity.json").read_text())
            self.assertEqual(368, len(cases))
            for crop in ("banano", "platano"):
                details = report["crops"][crop]
                self.assertEqual(10528, details["train_examples"])
                self.assertEqual(list(range(1, 8)), [row["horizon"] for row in details["horizons"]])
                for row in details["horizons"]:
                    self.assertEqual(208, row["count"])
                    for name in ("mean_4w", "seasonal_5w", "catboost"):
                        self.assertGreaterEqual(row[name]["mae"], 0)
                        self.assertGreaterEqual(row[name]["wape_percent"], 0)
                native = CatBoostRegressor()
                native.load_model(str(output / f"{crop}.cbm"))
                model = json.loads((output / f"{crop}.json").read_text())
                self.assertEqual("synthetic", model["model_info"]["source"])
                self.assertEqual(8, len(model["features_info"]["float_features"]))
                self.assertEqual(80, len(model["oblivious_trees"]))
                for tree in model["oblivious_trees"]:
                    self.assertLessEqual(len(tree["splits"]), 5)
                    self.assertTrue(all(s["split_type"] == "FloatFeature" for s in tree["splits"]))

                farms = synthetic.read_farms(output / f"{crop}.csv")
                expected = [case for case in cases if case["crop"] == crop]
                self.assertEqual(expected, list(synthetic.parity_cases(crop, native, farms["test"])))
                for values in farms["train"].values():
                    values[synthetic.TRAIN_END:] = [999999] * (len(values) - synthetic.TRAIN_END)
                retrained, _ = synthetic.train(crop, farms["train"])
                self.assertEqual(expected, list(synthetic.parity_cases(crop, retrained, farms["test"])))
