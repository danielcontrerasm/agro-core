"""Export V1 and V2 on one shared, strictly synthetic set of weekly targets."""

import argparse
import json
from pathlib import Path

from export_simulation import CROPS, ROOT, compact_model, reference_windows, write_assets
from synthetic import HISTORY, TEST_START
from synthetic_v2 import COVARIATES, FEATURE_NAMES, OUTPUT, read_farms, validated_scores


def load_model(source, crop, version):
    model = json.loads((source / f"{crop}_{version}.json").read_text())
    count = 8 if version == "v1" else len(FEATURE_NAMES)
    names = [feature["feature_id"] for feature in model["features_info"]["float_features"]]
    if names != list(FEATURE_NAMES[:count]):
        raise ValueError("Unexpected feature order for the browser predictor")
    return compact_model(model, crop, feature_count=count, version=version)


def export(source, destination):
    # This order is also used for the weekly readings displayed in the simulator.
    if COVARIATES != ("temperature_c", "rainfall_mm", "soil_moisture_pct", "irrigation_mm",
                      "nitrogen_kg_ha", "bunch_age_weeks", "disease_pct"):
        raise ValueError("Incompatible simulation schema")
    fixtures = []
    parity = json.loads((source / "parity.json").read_text())
    validation = {}
    payload = {}
    for crop, label in CROPS.items():
        series = read_farms(source / f"{crop}.csv")["test"]
        farms = []
        for farm_id, values in sorted(series.items()):
            weeks = values[TEST_START - HISTORY:]
            farms.append({"id": farm_id, "kg": [row[0] for row in weeks],
                          "conditions": [row[1:] for row in weeks]})
        payload[label] = {"farms": farms, "v1": load_model(source, crop, "v1"),
                          "v2": load_model(source, crop, "v2")}
        validation[label] = [
            {key: score[key] for key in ("horizon", "count", "v1", "v2", "seasonal_5w")}
            for score in validated_scores(source, crop, series)
        ]
        fixtures.extend(reference_windows(parity, crop, series))
    write_assets(destination, {"harvestComparison.json": payload, "harvestValidation.json": validation,
                               "harvestComparisonParity.test.json": fixtures})


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=OUTPUT)
    parser.add_argument("--destination", type=Path, default=ROOT / "frontend/src/lib")
    args = parser.parse_args()
    export(args.source, args.destination)
