import json
import unittest
from importlib.util import find_spec
from pathlib import Path
from tempfile import TemporaryDirectory

import sigatoka as sim


class SigatokaSimulationTest(unittest.TestCase):
    def test_simulation_is_deterministic_and_samples_are_valid(self):
        for scenario in sim.SCENARIOS:
            farm = sim.simulate("banano", "SIM-SB17", scenario)
            self.assertEqual(farm, sim.simulate("banano", "SIM-SB17", scenario))
            self.assertEqual(sim.WEEKS, len(farm.climate))
            for block in sim.BLOCKS:
                self.assertEqual(sim.WEEKS, len(farm.visits[block]))
                for visit in filter(None, farm.visits[block]):
                    self.assertTrue(0 <= visit.affected <= visit.inspected)

    def test_scenarios_share_weather_and_missed_visits_but_not_incidence(self):
        first, control = (sim.simulate("platano", "SIM-SP18", s) for s in sim.SCENARIOS)
        self.assertEqual(first.climate, control.climate)
        self.assertEqual(first.thresholds, control.thresholds)
        for block in sim.BLOCKS:
            self.assertEqual([v is None for v in first.visits[block]], [v is None for v in control.visits[block]])
        self.assertNotEqual(first.visits, control.visits)

    def test_weather_never_changes_the_control_scenario(self):
        original = sim.simulate_weather
        expected = sim.simulate("banano", "SIM-SB01", "no_weather").visits
        reference = sim.simulate("banano", "SIM-SB01", "weather").visits
        sim.simulate_weather = lambda rng: iter([sim.Climate(200, 20, 100)] * sim.WEEKS)
        self.addCleanup(setattr, sim, "simulate_weather", original)
        self.assertEqual(expected, sim.simulate("banano", "SIM-SB01", "no_weather").visits)
        self.assertNotEqual(reference, sim.simulate("banano", "SIM-SB01", "weather").visits)

    def test_short_gaps_are_allowed_and_long_ones_are_not(self):
        visit = sim.Visit(50, 5)
        self.assertEqual([1, 3, 4, 6], [age for age, _ in sim.recent_visits(
            [visit, None, visit, visit, None, visit], 6)])
        self.assertIsNone(sim.recent_visits([visit, visit, None, None, None, visit, visit, visit], 8))  # Three in the window.
        self.assertIsNone(sim.recent_visits([visit] * 4 + [None, None], 6))  # The newest is three weeks old.

    def test_features_ignore_the_target_week_and_later(self):
        farm = sim.simulate("banano", "SIM-SB02", "weather")
        for target in range(10, sim.WEEKS):
            visits = farm.visits["B1"]
            self.assertEqual(sim.recent_visits(visits, target), sim.recent_visits(visits[:target], target))
            self.assertEqual(sim.climate_features(farm.climate, target),
                             sim.climate_features(farm.climate[:target], target))

    def test_missing_weather_leaves_no_climate_features(self):
        row = sim.Climate(10, 27, 80)
        self.assertEqual([10, 27, 80, 40, 27, 80], sim.climate_features([row] * 4, 4))
        self.assertIsNone(sim.climate_features([row, None, row, row], 4))


@unittest.skipUnless(find_spec("catboost"), "requires ml/sanidad/requirements.txt")
class ExperimentTest(unittest.TestCase):
    def test_training_never_reads_the_test_period(self):
        import experiment

        def estimates(cut):
            farms = {f: sim.simulate("banano", f, "weather") for f in sim.farm_ids("banano", "train")[:4]}
            if cut:
                farms = {f: sim.Farm(x.climate[:sim.TEST_START], {b: v[:sim.TEST_START] for b, v in x.visits.items()},
                                     x.thresholds) for f, x in farms.items()}
            models, _ = experiment.fit_models(farms, 1)
            test = {"SIM-SB17": sim.simulate("banano", "SIM-SB17", "weather")}
            return experiment.predict(models, list(experiment.examples(test, sim.TEST_START, sim.WEEKS)))

        self.assertEqual(estimates(False), estimates(True))

    def test_published_file_matches_a_new_run_and_only_has_held_out_farms(self):
        import experiment

        with TemporaryDirectory() as directory:
            output = Path(directory) / "data.json"
            experiment.generate(Path(directory) / "metrics.json", output)
            published = experiment.ROOT / "frontend/src/lib/sigatokaSynthetic.json"
            new, old = (json.loads(path.read_text(encoding="utf-8")) for path in (output, published))
        for scenario, crops in new["scenarios"].items():
            for crop, data in crops.items():
                saved = old["scenarios"][scenario][crop]
                self.assertEqual(sim.farm_ids(crop, "test"), [farm["id"] for farm in saved["farms"]])
                self.assert_close(saved["farms"], data["farms"])
                self.assert_close(saved["summary"]["mae"], data["summary"]["mae"])

    def assert_close(self, expected, actual):
        """Processors may differ in the last decimals of a fitted model."""
        if isinstance(expected, dict):
            self.assertEqual(expected.keys(), actual.keys())
            expected, actual = list(expected.values()), list(actual.values())
        if isinstance(expected, list):
            self.assertEqual(len(expected), len(actual))
            for pair in zip(expected, actual):
                self.assert_close(*pair)
        elif isinstance(expected, float) and actual is not None:
            self.assertAlmostEqual(expected, actual, delta=0.01)
        else:
            self.assertEqual(expected, actual)


if __name__ == "__main__":
    unittest.main()
