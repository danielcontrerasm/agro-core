import json
import unittest
from importlib.util import find_spec
from pathlib import Path
from tempfile import TemporaryDirectory

import synthetic
from export_simulation import compact_model, export


class ExportSimulationTest(unittest.TestCase):
    def test_rejects_unlabeled_models_wrong_crop_and_unsupported_splits(self):
        tree = {"splits": [{"split_type": "FloatFeature", "float_feature_index": 0, "border": 1.5}],
                "leaf_values": [1, 2]}
        model = {
            "model_info": {"source": "synthetic", "crop": "banano", "unit": "kg"},
            "features_info": {"float_features": [{"flat_feature_index": i} for i in range(8)]},
            "scale_and_bias": [1, [0]],
            "oblivious_trees": [tree],
        }
        self.assertEqual([1, 2], compact_model(model, "banano")["trees"][0]["leaves"])
        with self.assertRaises(ValueError):
            compact_model(model, "platano")
        with self.assertRaises(ValueError):
            compact_model({**model, "model_info": {}}, "banano")
        tree["splits"][0]["split_type"] = "OnlineCtr"
        with self.assertRaises(ValueError):
            compact_model(model, "banano")

    @unittest.skipUnless(find_spec("catboost"), "requires ml/harvest/requirements.txt")
    def test_export_contains_only_held_out_series_and_native_reference_predictions(self):
        with TemporaryDirectory() as directory:
            source = Path(directory)
            synthetic.generate(source)
            export(source, source)
            data = json.loads((source / "harvestSynthetic.json").read_text(encoding="utf-8"))
            for crop, label in (("banano", "Banano"), ("platano", "Plátano")):
                held_out = synthetic.read_farms(source / f"{crop}.csv")["test"]
                self.assertEqual({farm["id"]: farm["kg"] for farm in data[label]["farms"]},
                                 {farm_id: kg[-104:] for farm_id, kg in held_out.items()})
                self.assertEqual(80, len(data[label]["model"]["trees"]))
            native = json.loads((source / "parity.json").read_text())
            fixtures = json.loads((source / "harvestParity.test.json").read_text())
            self.assertEqual(16, len(fixtures))
            for case in fixtures:
                self.assertIn(case, native)
