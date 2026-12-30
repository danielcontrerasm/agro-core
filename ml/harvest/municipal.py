"""Compare next-year banana and plantain yield forecasts per Colombian municipality (EVA 2007-2025)."""

import argparse
import csv
import json
import math
import statistics
import time
from dataclasses import dataclass
from pathlib import Path

CROPS = ("banano", "platano")
# Each evaluation year trains on every earlier target, so the test refit also learns from 2024.
VALIDATION_YEAR = 2024
TEST_YEAR = 2025
# UPRA publishes EVA from 2019 on; MinAgricultura covered 2007-2018 with another method.
UPRA_FIRST_YEAR = 2019
LAGS = 3


@dataclass(frozen=True)
class Observation:
    yield_t_ha: float
    harvested_ha: float
    planted_ha: float
    systems: int


@dataclass(frozen=True)
class Example:
    crop: str
    municipality: str
    target_year: int
    lags: tuple[float, ...]
    harvested_ha: float
    planted_ha: float
    systems: int
    department_median: float
    years_observed: int
    actual: float

    def features(self):
        # Every input is known at the end of the year before the target.
        return [
            *self.lags,
            math.log1p(self.harvested_ha),
            self.planted_ha / self.harvested_ha,
            self.systems,
            self.department_median,
            self.years_observed,
            int(self.target_year >= UPRA_FIRST_YEAR),
        ]


def read_municipal(stream):
    observations = {}
    for line, row in enumerate(csv.DictReader(stream), 2):
        crop = row["cultivo"]
        if crop not in CROPS:
            raise ValueError(f"Unknown crop on line {line}")
        key = (crop, row["cod_mun"], int(row["anio"]))
        if key in observations:
            raise ValueError(f"Duplicate crop, municipality and year on line {line}")
        harvested, planted, production = (float(row[name]) for name in ("cosechada_ha", "sembrada_ha", "produccion_t"))
        if not all(math.isfinite(value) and value >= 0 for value in (harvested, planted, production)):
            raise ValueError(f"Invalid area or production on line {line}")
        # A yield needs harvested area; the source flags these rows for review instead of imputing them.
        if harvested == 0:
            continue
        observations[key] = Observation(production / harvested, harvested, planted, int(row["sistemas"]))
    return observations


def department_medians(observations):
    yields = {}
    for (crop, municipality, year), observation in observations.items():
        yields.setdefault((crop, municipality[:2], year), []).append(observation.yield_t_ha)
    return {key: statistics.median(values) for key, values in yields.items()}


def make_examples(observations):
    medians = department_medians(observations)
    first_year = {}
    for crop, municipality, year in observations:
        first_year[crop, municipality] = min(year, first_year.get((crop, municipality), year))
    examples = []
    for (crop, municipality, year), target in observations.items():
        last = observations.get((crop, municipality, year - 1))
        if last is None:
            continue
        lags = tuple(
            observation.yield_t_ha if (observation := observations.get((crop, municipality, year - lag))) else math.nan
            for lag in range(1, LAGS + 1)
        )
        examples.append(Example(
            crop, municipality, year, lags, last.harvested_ha, last.planted_ha, last.systems,
            medians[crop, municipality[:2], year - 1], year - first_year[crop, municipality], target.yield_t_ha,
        ))
    return sorted(examples, key=lambda row: (row.crop, row.target_year, row.municipality))


def split_examples(examples, test_year):
    train = [row for row in examples if row.target_year < test_year]
    test = [row for row in examples if row.target_year == test_year]
    if not train or not test:
        raise ValueError(f"Both training and {test_year} examples are required")
    return train, test


def metrics(actual, predictions):
    if not actual or len(predictions) != len(actual):
        raise ValueError("Require one prediction per observation")
    absolute_error = math.fsum(abs(y - p) for y, p in zip(actual, predictions))
    total = math.fsum(abs(y) for y in actual)
    return {
        "mae_t_ha": round(absolute_error / len(actual), 4),
        "wape_percent": round(100 * absolute_error / total, 2) if total else None,
    }


def recent_mean(row):
    known = [value for value in row.lags if not math.isnan(value)]
    return sum(known) / len(known)


BASELINES = {
    "persistence": lambda row: row.lags[0],
    "mean_3y": recent_mean,
    "department_median": lambda row: row.department_median,
}


def build_models():
    from catboost import CatBoostRegressor
    from sklearn.ensemble import RandomForestRegressor
    from xgboost import XGBRegressor

    # Fixed before looking at 2024 or 2025, with the settings of the weekly benchmark.
    return {
        "catboost": CatBoostRegressor(iterations=300, depth=5, learning_rate=0.05, loss_function="MAE",
                                      random_seed=42, thread_count=1, verbose=False, allow_writing_files=False),
        "xgboost": XGBRegressor(n_estimators=300, max_depth=5, learning_rate=0.05, objective="reg:absoluteerror",
                                random_state=42, n_jobs=1),
        "random_forest": RandomForestRegressor(n_estimators=300, min_samples_leaf=5, random_state=42, n_jobs=1),
    }


def compare(train, test):
    actual = [row.actual for row in test]
    results = {name: metrics(actual, [predict(row) for row in test]) for name, predict in BASELINES.items()}
    for name, model in build_models().items():
        start = time.perf_counter()
        model.fit([row.features() for row in train], [row.actual for row in train])
        predictions = model.predict([row.features() for row in test])
        results[name] = metrics(actual, list(predictions))
        results[name]["fit_predict_seconds"] = round(time.perf_counter() - start, 3)
    return results


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("municipal", type=Path, help="eva_municipal_2007_2025.csv")
    args = parser.parse_args()
    try:
        with args.municipal.open(encoding="utf-8", newline="") as stream:
            observations = read_municipal(stream)
        examples = make_examples(observations)
    except (OSError, ValueError, KeyError) as error:
        parser.error(str(error))
    report = {"source": "EVA MinAgricultura 2007-2018 and UPRA 2019-2025", "unit": "t/ha per year", "crops": {}}
    for crop in CROPS:
        rows = [row for row in examples if row.crop == crop and row.target_year <= TEST_YEAR]
        crop_report = {}
        for label, year in (("validation", VALIDATION_YEAR), ("test", TEST_YEAR)):
            train, test = split_examples(rows, year)
            crop_report[label] = {"target_year": year, "train": len(train), "test": len(test), "results": compare(train, test)}
        report["crops"][crop] = crop_report
    print(json.dumps(report, indent=2, allow_nan=False))


if __name__ == "__main__":
    main()
