"""Compare one-week soil moisture forecasts on the Varela banana irrigation trial (Magdalena, 2024)."""

import argparse
import csv
import json
import math
from dataclasses import dataclass
from datetime import date, timedelta
from pathlib import Path

WEEK = timedelta(weeks=1)
PARTITIONS = ("entrenamiento", "validacion", "prueba")
WEATHER = ("ET0_mm_day", "VPD_kPa", "precipitation_mm")
HOLDOUT_FOLDS = 5


@dataclass(frozen=True)
class Pair:
    node: str
    week: date
    partition: str
    irrigation_pct: float
    moisture_pct: float
    soil_temp_c: float
    weather: tuple[float, ...]
    previous_change: float
    target_pct: float

    def features(self, with_irrigation):
        # Only what is measured by the close of week t. Node and treatment codes are left out as shortcuts;
        # the planned irrigation share is an optional management input known in advance.
        values = [self.moisture_pct, self.soil_temp_c, *self.weather, self.previous_change]
        return [*values, self.irrigation_pct] if with_irrigation else values


def number(text, line, column, required=True):
    if text == "":
        if required:
            raise ValueError(f"Missing {column} on line {line}")
        return math.nan
    value = float(text)
    if not math.isfinite(value):
        raise ValueError(f"Invalid {column} on line {line}")
    return value


def read_pairs(stream):
    rows = {}
    for line, row in enumerate(csv.DictReader(stream), 2):
        if row["particion"] not in PARTITIONS:
            raise ValueError(f"Unknown partition on line {line}")
        week = date.fromisoformat(row["week_start"])
        if date.fromisoformat(row["semana_objetivo"]) != week + WEEK:
            raise ValueError(f"Target is not one week ahead on line {line}")
        key = (row["node_id"], week)
        if key in rows:
            raise ValueError(f"Duplicate node and week on line {line}")
        rows[key] = (row, line)
    pairs = []
    for (node, week), (row, line) in rows.items():
        moisture = number(row["VWC_calibrated_pct"], line, "VWC_calibrated_pct")
        previous = rows.get((node, week - WEEK))
        previous_change = moisture - number(previous[0]["VWC_calibrated_pct"], previous[1], "VWC_calibrated_pct") \
            if previous else math.nan
        pairs.append(Pair(
            node, week, row["particion"], number(row["irrigation_pct"], line, "irrigation_pct"), moisture,
            number(row["soil_temp_C"], line, "soil_temp_C"),
            tuple(number(row[column], line, column, required=False) for column in WEATHER),
            previous_change, number(row["objetivo"], line, "objetivo"),
        ))
    return sorted(pairs, key=lambda pair: (pair.week, pair.node))


def metrics(actual, predictions):
    if not actual or len(predictions) != len(actual):
        raise ValueError("Require one prediction per observation")
    errors = [y - p for y, p in zip(actual, predictions)]
    return {
        "mae_pp": round(math.fsum(abs(error) for error in errors) / len(errors), 4),
        "rmse_pp": round(math.sqrt(math.fsum(error * error for error in errors) / len(errors)), 4),
    }


def holdout_folds(nodes, folds=HOLDOUT_FOLDS):
    ordered = sorted(set(nodes), key=lambda node: (len(node), node))
    return [set(ordered[index::folds]) for index in range(folds)]


def build_models():
    from lightgbm import LGBMRegressor
    from sklearn.ensemble import RandomForestRegressor
    from sklearn.impute import SimpleImputer
    from sklearn.linear_model import Ridge
    from sklearn.pipeline import make_pipeline
    from sklearn.preprocessing import StandardScaler
    from xgboost import XGBRegressor

    # Fixed before evaluating. Small trees and strong regularization for a few hundred rows.
    return {
        "ridge": make_pipeline(SimpleImputer(strategy="median"), StandardScaler(), Ridge(alpha=1.0)),
        "lightgbm": LGBMRegressor(n_estimators=200, learning_rate=0.03, num_leaves=7, min_child_samples=20,
                                  random_state=42, n_jobs=1, verbose=-1),
        "xgboost": XGBRegressor(n_estimators=200, max_depth=3, learning_rate=0.03, random_state=42, n_jobs=1),
        "random_forest": RandomForestRegressor(n_estimators=300, min_samples_leaf=10, random_state=42, n_jobs=1),
    }


def compare(train, test, with_irrigation):
    # Models learn the weekly change and add it to the current reading, which keeps persistence as their floor.
    actual = [pair.target_pct for pair in test]
    mean_change = math.fsum(pair.target_pct - pair.moisture_pct for pair in train) / len(train)
    results = {
        "persistence": metrics(actual, [pair.moisture_pct for pair in test]),
        # Catches a seasonal drift without any weather input.
        "persistence_plus_mean_change": metrics(actual, [pair.moisture_pct + mean_change for pair in test]),
    }
    x_train = [pair.features(with_irrigation) for pair in train]
    y_train = [pair.target_pct - pair.moisture_pct for pair in train]
    x_test = [pair.features(with_irrigation) for pair in test]
    for name, model in build_models().items():
        model.fit(x_train, y_train)
        changes = model.predict(x_test)
        results[name] = metrics(actual, [pair.moisture_pct + change for pair, change in zip(test, changes)])
    return results


def evaluate(pairs, with_irrigation):
    by_partition = {name: [pair for pair in pairs if pair.partition == name] for name in PARTITIONS}
    train, validation, test = (by_partition[name] for name in PARTITIONS)
    if not train or not validation or not test:
        raise ValueError("Training, validation and test pairs are required")
    report = {
        "validation": compare(train, validation, with_irrigation),
        "test": compare(train + validation, test, with_irrigation),
    }
    # New nodes: fit on earlier weeks of the other nodes and score the held-out nodes in the test weeks.
    held_out_actual, held_out_predictions = [], {}
    for nodes in holdout_folds(pair.node for pair in pairs):
        fold_test = [pair for pair in test if pair.node in nodes]
        fold_train = [pair for pair in train + validation if pair.node not in nodes]
        fold = compare(fold_train, fold_test, with_irrigation)
        held_out_actual.extend(pair.target_pct for pair in fold_test)
        for name, fold_metrics in fold.items():
            held_out_predictions.setdefault(name, []).append((len(fold_test), fold_metrics))
    report["held_out_nodes"] = {
        name: {"mae_pp": round(sum(size * item["mae_pp"] for size, item in folds) / len(held_out_actual), 4)}
        for name, folds in held_out_predictions.items()
    }
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("pairs", type=Path, help="pares_agua_1_semana.csv")
    args = parser.parse_args()
    try:
        with args.pairs.open(encoding="utf-8", newline="") as stream:
            pairs = read_pairs(stream)
    except (OSError, ValueError, KeyError) as error:
        parser.error(str(error))
    print(json.dumps({
        "source": "Varela, Magdalena banana irrigation trial, 2024",
        "unit": "volumetric water content, percentage points",
        "horizon_days": 7,
        "pairs": {name: sum(pair.partition == name for pair in pairs) for name in PARTITIONS},
        "weather_only": evaluate(pairs, with_irrigation=False),
        "with_planned_irrigation": evaluate(pairs, with_irrigation=True),
    }, indent=2, allow_nan=False))


if __name__ == "__main__":
    main()
