"""Export the one-week LightGBM model and only the public Varela test weeks."""

import argparse
import hashlib
import io
import json
import math
from pathlib import Path

from moisture import PARTITIONS, build_models, metrics, read_pairs

DESTINATION = Path(__file__).resolve().parents[2] / "frontend/src/lib"
PAIRS_SHA256 = "d9bef6bc12ae3d704dc5b9f7d846f7de6dd15fafba57b87c7dcfd3c7903d620c"
SOURCE = ("Yesica Beltran (2026), Mendeley Data, https://doi.org/10.17632/wmb385343f.1 · "
          "CC BY 4.0 · Pares semanales adaptados por AgroCore.")
FEATURE_COUNT = 6


def read_public_pairs(path):
    # Assets are bundled with the frontend. Never publish a farm's CSV, even if its header matches.
    content = path.read_bytes()
    if hashlib.sha256(content).hexdigest() != PAIRS_SHA256:
        raise ValueError("Expected the original public Varela pares_agua_1_semana.csv (SHA-256 mismatch)")
    return read_pairs(io.StringIO(content.decode("utf-8"), newline=""))


def compact_tree(root):
    nodes = []

    def append(node):
        index = len(nodes)
        if "leaf_value" in node:
            nodes.append([node["leaf_value"]])
            return index

        if node["decision_type"] != "<=" or node["split_feature"] not in range(FEATURE_COUNT):
            raise ValueError("Expected numeric splits on the six water features")
        if node["missing_type"] not in ("NaN", "None"):
            raise ValueError("Unsupported LightGBM missing value mode")

        threshold = node["threshold"]
        # With missing_type=None, LightGBM compares NaN as zero instead of using default_left.
        missing_left = node["default_left"] if node["missing_type"] == "NaN" else 0 <= threshold
        nodes.append(None)
        left = append(node["left_child"])
        right = append(node["right_child"])
        nodes[index] = [node["split_feature"], threshold, left, right, left if missing_left else right]
        return index

    append(root)
    return nodes


def feature_ranges(training):
    ranges = []
    for column in zip(*training):
        finite = [value for value in column if math.isfinite(value)]
        ranges.append([min(finite), max(finite)])
    return ranges


def predict_vwc(model, features):
    changes = model.predict(features)
    return [row[0] + float(change) for row, change in zip(features, changes)]


def export(path, destination):
    pairs = read_public_pairs(path)
    train, validation, test = ([pair for pair in pairs if pair.partition == part] for part in PARTITIONS)
    if (len(train), len(validation), len(test)) != (386, 130, 130) or validation[-1].week >= test[0].week:
        raise ValueError("Unexpected Varela training, validation or test weeks")

    fit_pairs = train + validation
    training = [pair.features(with_irrigation=False) for pair in fit_pairs]
    model = build_models()["lightgbm"]
    model.fit(training, [pair.target_pct - pair.moisture_pct for pair in fit_pairs])
    dump = model.booster_.dump_model()
    if dump["objective"] != "regression" or dump["average_output"] or len(dump["tree_info"]) != 200:
        raise ValueError("Expected the 200 additive LightGBM regression trees")

    features = [pair.features(with_irrigation=False) for pair in test]
    rows = [{
        "node": pair.node,
        "week": pair.week.isoformat(),
        "features": [None if math.isnan(value) else value for value in values],
        "observed": pair.target_pct,
    } for pair, values in zip(test, features)]
    payload = {
        "trees": [compact_tree(tree["tree_structure"]) for tree in dump["tree_info"]],
        "rows": rows,
        "ranges": feature_ranges(training),
        "source": SOURCE,
    }
    parity = {
        "predictions": predict_vwc(model, features),
        "missingPredictions": predict_vwc(model, [row[:2] + [math.nan] * 4 for row in features]),
    }
    destination.mkdir(parents=True, exist_ok=True)
    for name, data in (("waterVarela.json", payload), ("waterParity.test.json", parity)):
        text = json.dumps(data, ensure_ascii=False, allow_nan=False, separators=(",", ":"))
        (destination / name).write_text(text.replace("]],[[", "]],\n[[").replace("},{", "},\n{") + "\n",
                                        encoding="utf-8")
    observed = [pair.target_pct for pair in test]
    return {
        "lightgbm": metrics(observed, parity["predictions"]),
        "persistence": metrics(observed, [pair.moisture_pct for pair in test]),
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("pairs", type=Path, help="AgroCore-Datos-CO/water/pares_agua_1_semana.csv")
    parser.add_argument("--destination", type=Path, default=DESTINATION)
    args = parser.parse_args()
    try:
        print(json.dumps(export(args.pairs, args.destination), allow_nan=False))
    except (OSError, ValueError) as error:
        parser.error(str(error))
