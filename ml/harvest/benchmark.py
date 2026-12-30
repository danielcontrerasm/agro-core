"""Compare seven-week forecasts on the public, desensitized banana sample S1."""

import argparse
import csv
import hashlib
import json
import math
import os
import subprocess
import time
from dataclasses import dataclass
from datetime import date, timedelta
from io import BytesIO, TextIOWrapper
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

SAMPLE_SHA256 = "223cfe5abd614fca5a08701f4df7a850c5bf7435040d78fa0a80ed12d0b96091"
FARMS = tuple("ABCDEFGHI")
WEEK = timedelta(weeks=1)
HORIZON = 7 * WEEK
TEST_START = date.fromisocalendar(2018, 1, 1)


@dataclass(frozen=True)
class Example:
    farm: str
    origin: date
    history: tuple[float, ...]
    actual: float

    @property
    def target(self):
        return self.origin + HORIZON

    def features(self):
        # The calendar of the target is known when issuing the forecast.
        angle = math.tau * (self.target.isocalendar().week - 1) / 52.18
        return [*self.history, math.sin(angle), math.cos(angle),
                *(int(self.farm == farm) for farm in FARMS)]


def read_observations(stream):
    observations = {}
    for line, row in enumerate(csv.DictReader(stream), 2):
        farm = row["Farm"]
        monday = date.fromisocalendar(int(row["Year"]), int(row["Week"]), 1)
        value = float(row["Prod_real_Ha"])
        if farm not in FARMS or not math.isfinite(value) or value < 0:
            raise ValueError(f"Invalid farm or yield on line {line}")
        if (farm, monday) in observations:
            raise ValueError(f"Duplicate farm and week on line {line}")
        observations[farm, monday] = value
    return observations


def load_sample(path):
    archive = path.read_bytes()
    if hashlib.sha256(archive).hexdigest() != SAMPLE_SHA256:
        raise ValueError("Expected the original, unmodified S1 ZIP. See README.md.")
    with ZipFile(BytesIO(archive)) as sample:
        with sample.open("banana_sample_desensitized.csv") as source:
            return read_observations(TextIOWrapper(source, encoding="utf-8-sig"))


def make_examples(observations):
    examples = []
    for farm, origin in sorted(observations):
        history = tuple(observations.get((farm, origin - i * WEEK)) for i in range(4))
        actual = observations.get((farm, origin + HORIZON))
        if None not in history and actual is not None:
            examples.append(Example(farm, origin, history, actual))
    return examples


def split_examples(examples):
    # Even the last training label must precede the earliest evaluation origin.
    train = [row for row in examples if row.target < TEST_START - HORIZON]
    test = [row for row in examples if row.target >= TEST_START]
    if not train or not test:
        raise ValueError("Both training and test examples are required")
    return train, test


def metrics(actual, predictions):
    if not actual or len(predictions) != len(actual):
        raise ValueError("Require one prediction per observation")
    absolute_error = math.fsum(abs(y - p) for y, p in zip(actual, predictions))
    total = math.fsum(abs(y) for y in actual)
    return {
        "mae": absolute_error / len(actual),
        "wape_percent": 100 * absolute_error / total if total else None,
    }


def compare(train, test):
    from catboost import CatBoostRegressor
    from sklearn.ensemble import RandomForestRegressor
    from xgboost import XGBRegressor

    x_train = [row.features() for row in train]
    y_train = [row.actual for row in train]
    x_test = [row.features() for row in test]
    actual = [row.actual for row in test]
    models = {
        "catboost": CatBoostRegressor(iterations=150, depth=5, learning_rate=0.05,
                                      random_seed=42, thread_count=1, verbose=False,
                                      allow_writing_files=False),
        "xgboost": XGBRegressor(n_estimators=150, max_depth=5, learning_rate=0.05,
                                random_state=42, n_jobs=1),
        "random_forest": RandomForestRegressor(n_estimators=150, min_samples_leaf=5,
                                               random_state=42, n_jobs=1),
    }
    results = {"mean_4w": metrics(actual, [sum(row.history) / 4 for row in test])}
    for name, model in models.items():
        start = time.perf_counter()
        model.fit(x_train, y_train)
        predictions = model.predict(x_test)
        results[name] = metrics(actual, predictions)
        results[name]["fit_predict_seconds"] = round(time.perf_counter() - start, 4)
    return results


def evaluate_backend(observations, test):
    # No target labels are sent to Java. Each row ends at the forecast origin.
    lines = []
    for row in test:
        values = [str(observations[row.farm, row.origin - i * WEEK]) for i in range(104)]
        lines.append(",".join([row.origin.isoformat(), *values]))
    source = Path(__file__).with_name("HarvestBacktest.java")
    classes = source.resolve().parents[2] / "build/classes/java/main"
    with TemporaryDirectory() as output:
        subprocess.run(["javac", "-cp", classes, "-d", output, source], check=True)
        runner = "com.yourco.agro.monitoring.HarvestBacktest"
        process = subprocess.run(["java", "-cp", os.pathsep.join([output, str(classes)]), runner],
                                 input="\n".join(lines), text=True, stdout=subprocess.PIPE, check=True)
    return metrics([row.actual for row in test], [float(p) for p in process.stdout.splitlines()])


def seasonal_average(observations, row):
    return math.fsum(observations[row.farm, row.target - lag * WEEK] for lag in range(50, 55)) / 5


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("sample", type=Path, help="Original ZIP of Dataset S1")
    parser.add_argument("--backend", action="store_true", help="Also run the compiled AgroCore forecaster")
    args = parser.parse_args()
    try:
        observations = load_sample(args.sample)
        examples = make_examples(observations)
        train, test = split_examples(examples)
    except (OSError, ValueError) as error:
        parser.error(str(error))
    results = compare(train, test)
    results["seasonal_5w"] = metrics([row.actual for row in test],
                                     [seasonal_average(observations, row) for row in test])
    if args.backend:
        results["agrocore"] = evaluate_backend(observations, test)
    print(json.dumps({
        "sample": "10.3390/agriengineering8070289 S1",
        "unit": "desensitized boxes/ha",
        "horizon_weeks": HORIZON // WEEK,
        "observations": len(observations),
        "train": len(train),
        "purged": len(examples) - len(train) - len(test),
        "test": len(test),
        "last_training_target": max(row.target for row in train).isoformat(),
        "first_test_origin": min(row.origin for row in test).isoformat(),
        "results": results,
    }, indent=2, allow_nan=False))


if __name__ == "__main__":
    main()
