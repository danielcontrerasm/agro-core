"""Generate simulated weekly harvests and train two demo-only CatBoost models."""

import csv
import json
import math
import random
from datetime import date, timedelta
from pathlib import Path

from benchmark import metrics

OUTPUT = Path(__file__).resolve().parents[2] / "build/harvest-synthetic"
SEED = 42
START = date.fromisocalendar(2022, 1, 1)
WEEKS = 208
TEST_START = WEEKS - 52
HISTORY = 52
HORIZONS = range(1, 8)
TRAIN_END = TEST_START - max(HORIZONS)  # Exclusive, before the first test origin.
TRAIN_FARMS = 16
TEST_FARMS = 4


def monday(index):
    return (START + timedelta(weeks=index)).isoformat()


def simulate(crop, farm_id):
    # These arbitrary curves exercise scale, seasonality and shocks in the demo.
    # They encode no measured crop parameters.
    rng = random.Random(f"{SEED}:{crop}:{farm_id}")
    level = rng.uniform(400, 4200)
    amplitude = rng.uniform(0.12, 0.25) if crop == "banano" else rng.uniform(0.25, 0.42)
    phase = rng.uniform(-math.pi, math.pi)
    secondary_phase = rng.uniform(-math.pi, math.pi)
    trend = rng.uniform(-0.15, 0.15)
    noise = 0.045 if crop == "banano" else 0.07
    shock = 0
    for week in range(WEEKS):
        angle = math.tau * week / 52
        seasonal = amplitude * math.sin(angle + phase) + 0.09 * math.sin(2 * angle + secondary_phase)
        shock = 0.7 * shock + rng.gauss(0, noise)
        if rng.random() < 0.025:
            shock -= rng.uniform(0.1, 0.3)
        factor = 1 + seasonal + trend * week / WEEKS + shock
        yield round(max(0, level * factor), 2)


def farm_splits(crop):
    if crop not in ("banano", "platano"):
        raise ValueError("Unknown synthetic crop")
    return {
        f"SIM-{crop[0].upper()}{number:02}": "train" if number <= TRAIN_FARMS else "test"
        for number in range(1, TRAIN_FARMS + TEST_FARMS + 1)
    }


def write_csv(path, crop):
    with path.open("w", encoding="utf-8", newline="") as stream:
        writer = csv.writer(stream)
        writer.writerow(["farm_id", "week_start", "harvested_kg", "split", "source", "crop"])
        for farm_id, split in farm_splits(crop).items():
            for index, kg in enumerate(simulate(crop, farm_id)):
                writer.writerow([farm_id, monday(index), kg, split, "synthetic", crop])


def read_farms(path):
    expected = farm_splits(path.stem)
    farms = {"train": {}, "test": {}}
    with path.open(encoding="utf-8", newline="") as stream:
        for row in csv.DictReader(stream):
            if row.get("crop") != path.stem or row.get("source") != "synthetic":
                raise ValueError("Expected the matching synthetic crop")
            if row.get("farm_id") not in expected or row.get("split") != expected[row["farm_id"]]:
                raise ValueError("Unexpected synthetic farm or partition")
            values = farms[row["split"]].setdefault(row["farm_id"], [])
            kg = float(row["harvested_kg"])
            if row["week_start"] != monday(len(values)):
                raise ValueError("Expected consecutive synthetic weeks")
            if not math.isfinite(kg) or kg < 0:
                raise ValueError("Expected non-negative finite kilograms")
            values.append(kg)
    # The public demo must never bundle a private series mislabeled as synthetic.
    for farm_id, split in expected.items():
        if farms[split].get(farm_id) != list(simulate(path.stem, farm_id)):
            raise ValueError("Incomplete or modified synthetic series")
    return farms


def features(history, horizon):
    if len(history) < HISTORY or horizon not in HORIZONS:
        raise ValueError("Expected 52 observed weeks and horizon 1–7")
    scale = max(sum(history[-13:]) / 13, 1.0)
    inputs = [
        float(horizon),
        *(history[-lag] / scale for lag in range(1, 5)),
        sum(history[-4:]) / 4 / scale,
        sum(history[-8:]) / 8 / scale,
        history[horizon - HISTORY - 1] / scale,  # Same target week 52 weeks earlier.
    ]
    return inputs, scale


def examples(farms, horizon, start, end):
    for values in farms.values():
        for target in range(start, end):
            stop = target - horizon + 1
            history = values[stop - HISTORY:stop]
            inputs, scale = features(history, horizon)
            yield inputs, scale, values[target], sum(history[-4:]) / 4


def predict(model, inputs, scales):
    predictions = model.predict(inputs, thread_count=1)
    return [max(0.0, float(value)) * scale for value, scale in zip(predictions, scales)]


def train(crop, farms):
    from catboost import CatBoostRegressor

    inputs, labels = [], []
    for horizon in HORIZONS:
        start = HISTORY - 1 + horizon
        for row, scale, actual, _ in examples(farms, horizon, start, TRAIN_END):
            inputs.append(row)
            labels.append(actual / scale)
    model = CatBoostRegressor(
        iterations=80, depth=5, learning_rate=0.09, grow_policy="SymmetricTree",
        thread_count=1, random_seed=SEED, verbose=False, allow_writing_files=False,
        metadata={"source": "synthetic", "crop": crop, "unit": "kg"},
    )
    model.fit(inputs, labels)
    return model, len(labels)


def evaluate(model, farms):
    # All horizons share the same targets. Even the latest seasonal value
    # (target - 50 weeks) predates the earliest origin (target - 7 weeks).
    seasonal = [
        math.fsum(values[target - 54:target - 49]) / 5
        for values in farms.values() for target in range(TEST_START, WEEKS)
    ]
    scores = []
    for horizon in HORIZONS:
        rows = examples(farms, horizon, TEST_START, WEEKS)
        inputs, scales, actual, baseline = zip(*rows)
        predictions = predict(model, list(inputs), scales)
        scores.append({
            "horizon": horizon, "count": len(actual),
            "catboost": metrics(actual, predictions),
            "mean_4w": metrics(actual, baseline),
            "seasonal_5w": metrics(actual, seasonal),
        })
    return scores


def parity_cases(crop, model, farms):
    # Every origin with all seven target weeks inside the test period.
    for farm_id, values in farms.items():
        for origin in range(TEST_START - 1, WEEKS - max(HORIZONS)):
            history = values[:origin + 1]
            inputs, scales = zip(*(features(history, h) for h in HORIZONS))
            yield {
                "crop": crop, "farm_id": farm_id, "origin": monday(origin),
                "quantities": predict(model, list(inputs), scales),
            }


def generate(output):
    output.mkdir(parents=True, exist_ok=True)
    report = {
        "source": "synthetic", "unit": "kg", "seed": SEED,
        "weeks_per_farm": WEEKS, "train_farms_per_crop": TRAIN_FARMS,
        "test_farms_per_crop": TEST_FARMS, "last_training_target": monday(TRAIN_END - 1),
        "first_test_origin": monday(TEST_START - max(HORIZONS)),
        "first_test_target": monday(TEST_START), "last_test_target": monday(WEEKS - 1),
        "crops": {},
    }
    parity = []
    for crop in ("banano", "platano"):
        path = output / f"{crop}.csv"
        write_csv(path, crop)
        farms = read_farms(path)
        model, count = train(crop, farms["train"])
        for extension in ("cbm", "json"):
            model.save_model(str(path.with_suffix(f".{extension}")), format=extension)
        report["crops"][crop] = {
            "train_examples": count, "horizons": evaluate(model, farms["test"]),
        }
        parity.extend(parity_cases(crop, model, farms["test"]))
    for name, content in (("metrics", report), ("parity", parity)):
        text = json.dumps(content, indent=2, allow_nan=False)
        (output / f"{name}.json").write_text(text + "\n", encoding="utf-8")


if __name__ == "__main__":
    generate(OUTPUT)
