import json
import unittest
from importlib.util import find_spec
from pathlib import Path
from tempfile import TemporaryDirectory

import synthetic
import synthetic_v2
from compare_versions import compare
from export_comparison import export, load_model


@unittest.skipUnless(find_spec("catboost"), "requires ml/harvest/requirements.txt")
class ComparisonTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        tmp = TemporaryDirectory()
        cls.addClassCleanup(tmp.cleanup)
        cls.root = Path(tmp.name)
        cls.original = cls.root / "original"
        cls.scenario = cls.root / "paired"
        synthetic.generate(cls.original)
        synthetic_v2.generate(cls.scenario)

    def test_comparison_has_matching_targets_and_signed_improvements(self):
        rows = compare(self.original, self.scenario)
        self.assertEqual(14, len(rows))
        for row in rows:
            self.assertEqual(208, row["count"])
            self.assertAlmostEqual(row["refit_v1_wape_percent"] - row["v2_wape_percent"],
                                   row["wape_reduction_pp"])
            for model in ("original_v1", "refit_v1", "v2"):
                self.assertGreaterEqual(row[f"{model}_mae_kg"], 0)

    def test_export_contains_only_test_farms_and_conditions_in_week_order(self):
        export(self.scenario, self.root)
        data = json.loads((self.root / "harvestComparison.json").read_text(encoding="utf-8"))
        validation = json.loads((self.root / "harvestValidation.json").read_text(encoding="utf-8"))
        for crop, label in (("banano", "Banano"), ("platano", "Plátano")):
            series = synthetic_v2.read_farms(self.scenario / f"{crop}.csv")["test"]
            self.assertEqual(list(series), [farm["id"] for farm in data[label]["farms"]])
            for farm in data[label]["farms"]:
                weeks = series[farm["id"]][-104:]
                self.assertEqual([w.harvested_kg for w in weeks], farm["kg"])
                self.assertEqual([list(w[1:]) for w in weeks], farm["conditions"])
            self.assertEqual(list(synthetic.HORIZONS), [row["horizon"] for row in validation[label]])

    def test_rejects_model_mislabelling_or_reordered_inputs(self):
        source = json.loads((self.scenario / "banano_v2.json").read_text())
        path = self.root / "banano_v2.json"
        source["model_info"]["version"] = "v1"
        path.write_text(json.dumps(source))
        with self.assertRaisesRegex(ValueError, "version"):
            load_model(self.root, "banano", "v2")
        source["model_info"]["version"] = "v2"
        source["features_info"]["float_features"][9]["feature_id"] = "irrigation_mm"
        path.write_text(json.dumps(source))
        with self.assertRaisesRegex(ValueError, "feature order"):
            load_model(self.root, "banano", "v2")

    def test_rejects_incomplete_or_stale_validation_before_writing_assets(self):
        path = self.scenario / "metrics.json"
        original = path.read_text()
        self.addCleanup(path.write_text, original)
        report = json.loads(original)
        horizons = report["crops"]["banano"]["horizons"]
        horizons[0]["v2"]["mae"] += 10
        path.write_text(json.dumps(report))
        with self.assertRaisesRegex(ValueError, "Stale"):
            export(self.scenario, self.root)
        horizons.pop()
        path.write_text(json.dumps(report))
        with self.assertRaisesRegex(ValueError, "seven consecutive"):
            export(self.scenario, self.root)
