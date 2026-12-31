import json
import math
import unittest
from pathlib import Path

from export_varela import DESTINATION, compact_tree, feature_ranges, read_public_pairs
from moisture import metrics


def split(threshold, missing_type, default_left):
    return {
        "split_feature": 2, "decision_type": "<=", "threshold": threshold,
        "missing_type": missing_type, "default_left": default_left,
        "left_child": {"leaf_value": 0.25}, "right_child": {"leaf_value": -0.125},
    }


def predict_from_trees(trees, features):
    change = 0.0
    for tree in trees:
        node = tree[0]
        while len(node) > 1:
            feature, threshold, left, right, missing = node
            value = features[feature]
            child = missing if value is None else (left if value <= threshold else right)
            node = tree[child]
        change += node[0]
    return features[0] + change


class VarelaExportTest(unittest.TestCase):
    def test_rejects_other_files_before_parsing_or_training(self):
        with self.assertRaisesRegex(ValueError, "SHA-256"):
            read_public_pairs(Path(__file__))

    def test_numeric_splits_use_absolute_indices_and_learned_missing_direction(self):
        root = split(0.5, "NaN", False)
        root["left_child"] = split(0.25, "NaN", True)
        tree = compact_tree(root)
        self.assertEqual([[2, 0.5, 1, 4, 4], [2, 0.25, 2, 3, 2], [0.25], [-0.125], [-0.125]], tree)

    def test_none_mode_compares_missing_to_zero_even_when_default_disagrees(self):
        self.assertEqual(1, compact_tree(split(0, "None", False))[0][4])
        self.assertEqual(2, compact_tree(split(-1, "None", True))[0][4])

    def test_rejects_unsupported_splits(self):
        for invalid in ({"decision_type": "=="}, {"split_feature": 6}, {"missing_type": "Zero"}):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                compact_tree({**split(1, "NaN", True), **invalid})

    def test_ranges_skip_missing_values_and_keep_zero(self):
        self.assertEqual([[12, 19], [0, 4]], feature_ranges([[19, math.nan], [12, 0], [15, 4]]))

    def test_packaged_rows_are_the_five_held_out_weeks_only(self):
        payload = json.loads((DESTINATION / "waterVarela.json").read_text(encoding="utf-8"))
        rows = payload["rows"]
        self.assertEqual(130, len(rows))
        self.assertEqual(130, len({(row["node"], row["week"]) for row in rows}))
        self.assertEqual({"2024-08-19", "2024-08-26", "2024-09-02", "2024-09-09", "2024-09-16"},
                         {row["week"] for row in rows})
        for row in rows:
            self.assertEqual({"node", "week", "features", "observed"}, set(row))
            self.assertEqual(6, len(row["features"]))
        self.assertEqual(6, len(payload["ranges"]))
        # The test maximum is higher, so including it in fit-time ranges would change this bound.
        self.assertEqual([12.5485, 23.1211], payload["ranges"][0])
        self.assertIn("CC BY 4.0", payload["source"])

    def test_published_trees_match_native_vwc_with_and_without_optional_inputs(self):
        payload = json.loads((DESTINATION / "waterVarela.json").read_text(encoding="utf-8"))
        parity = json.loads((DESTINATION / "waterParity.test.json").read_text(encoding="utf-8"))
        self.assertEqual(200, len(payload["trees"]))
        for name in ("predictions", "missingPredictions"):
            self.assertEqual(len(payload["rows"]), len(parity[name]))
            for row, expected in zip(payload["rows"], parity[name]):
                features = row["features"]
                if name == "missingPredictions":
                    features = features[:2] + [None] * 4
                self.assertAlmostEqual(expected, predict_from_trees(payload["trees"], features), delta=1e-12)
        observed = [row["observed"] for row in payload["rows"]]
        self.assertEqual({"mae_pp": 0.0866, "rmse_pp": 0.1145}, metrics(observed, parity["predictions"]))


if __name__ == "__main__":
    unittest.main()
