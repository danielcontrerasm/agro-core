"""Score the original V1 weights as a second baseline on the multivariate scenario."""

import argparse
import csv
from pathlib import Path

import synthetic
import synthetic_v2


def compare(original, scenario):
    from catboost import CatBoostRegressor

    rows = []
    for crop in ("banano", "platano"):
        series = synthetic_v2.read_farms(scenario / f"{crop}.csv")["test"]
        original_model = CatBoostRegressor()
        original_model.load_model(str(original / f"{crop}.cbm"))
        metadata = original_model.get_metadata()
        if (metadata.get("source"), metadata.get("crop"), metadata.get("unit"), metadata.get("version")) != (
                "synthetic", crop, "kg", None):
            raise ValueError("Expected the original synthetic V1 model")
        frozen = synthetic.evaluate(original_model, synthetic_v2.harvests(series))
        for result in synthetic_v2.validated_scores(scenario, crop, series):
            horizon = result["horizon"]
            baseline = frozen[horizon - 1]
            row = {"source": "synthetic", "crop": crop, "horizon_weeks": horizon, "count": result["count"]}
            models = {"original_v1": baseline["catboost"], "refit_v1": result["v1"], "v2": result["v2"],
                      "mean_4w": result["mean_4w"], "seasonal_5w": result["seasonal_5w"]}
            for name, scores in models.items():
                row[name + "_mae_kg"] = scores["mae"]
                row[name + "_wape_percent"] = scores["wape_percent"]
            first = result["v1"]["wape_percent"]
            second = result["v2"]["wape_percent"]
            row["wape_reduction_pp"] = first - second if first is not None and second is not None else None
            rows.append(row)
    with (scenario / "comparison.csv").open("w", newline="", encoding="utf-8") as stream:
        writer = csv.DictWriter(stream, fieldnames=rows[0].keys())
        writer.writeheader()
        writer.writerows(rows)
    return rows


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--original", type=Path, default=synthetic.OUTPUT)
    parser.add_argument("--scenario", type=Path, default=synthetic_v2.OUTPUT)
    args = parser.parse_args()
    compare(args.original, args.scenario)
