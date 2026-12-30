"""Package numeric CatBoost regressors and held-out synthetic series for Harvest AI."""

import argparse
import json
from pathlib import Path

from synthetic import HISTORY, HORIZONS, OUTPUT, TEST_START, WEEKS, monday, read_farms

ROOT = Path(__file__).resolve().parents[2]
CROPS = {"banano": "Banano", "platano": "Plátano"}


def compact_model(model, crop, *, feature_count=8, version=None):
    metadata = model["model_info"]
    if (metadata.get("source"), metadata.get("crop"), metadata.get("unit")) != ("synthetic", crop, "kg"):
        raise ValueError("Expected a synthetic model in kg for the selected crop")
    if metadata.get("version") != version:
        raise ValueError("Unexpected model version")
    float_features = model["features_info"]["float_features"]
    if [f["flat_feature_index"] for f in float_features] != list(range(feature_count)):
        raise ValueError(f"Expected {feature_count} numeric features in their original order")
    scale, biases = model["scale_and_bias"]
    if len(biases) != 1 or not model.get("oblivious_trees"):
        raise ValueError("Expected a single-output symmetric tree model")
    trees = []
    for tree in model["oblivious_trees"]:
        splits = tree["splits"] or []
        leaves = tree["leaf_values"]
        if len(splits) > 5 or len(leaves) != 2 ** len(splits):
            raise ValueError("Unsupported tree depth or leaf count")
        features, borders = [], []
        for split in splits:
            if split["split_type"] != "FloatFeature" or split["float_feature_index"] not in range(feature_count):
                raise ValueError("Unsupported split type or feature index")
            features.append(split["float_feature_index"])
            borders.append(split["border"])
        trees.append({"features": features, "borders": borders, "leaves": leaves})
    return {"scale": scale, "bias": biases[0], "trees": trees}


def export(source, destination):
    fixtures = []
    parity = json.loads((source / "parity.json").read_text())
    payload = {}
    first = TEST_START - HISTORY
    for crop, label in CROPS.items():
        model = compact_model(json.loads((source / f"{crop}.json").read_text()), crop)
        series = read_farms(source / f"{crop}.csv")["test"]
        farms = [{"id": key, "kg": values[first:]} for key, values in sorted(series.items())]
        payload[label] = {"firstMonday": monday(first), "farms": farms, "model": model}
        fixtures.extend(reference_windows(parity, crop, series))
    write_assets(destination, {"harvestSynthetic.json": payload, "harvestParity.test.json": fixtures})


def reference_windows(parity, crop, series):
    # Keep only the first and last forecast per farm for the offline regression suite.
    for farm_id in sorted(series):
        for origin in (monday(TEST_START - 1), monday(WEEKS - max(HORIZONS) - 1)):
            match, = [p for p in parity if p["crop"] == crop and p["farm_id"] == farm_id
                      and p["origin"] == origin]
            yield match


def write_assets(destination, assets):
    destination.mkdir(parents=True, exist_ok=True)
    for filename, data in assets.items():
        text = json.dumps(data, ensure_ascii=False, allow_nan=False, separators=(",", ":"))
        (destination / filename).write_text(text.replace("},{", "},\n{") + "\n", encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=OUTPUT)
    parser.add_argument("--destination", type=Path, default=ROOT / "frontend/src/lib")
    args = parser.parse_args()
    export(args.source, args.destination)
