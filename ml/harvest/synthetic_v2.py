"""Paired synthetic experiment. The simulated effects are not agronomic prescriptions."""

import csv
import json
import math
import random
from typing import NamedTuple

import synthetic as base
from benchmark import metrics

OUTPUT = base.OUTPUT.with_name("harvest-synthetic-v2")


class Week(NamedTuple):
    harvested_kg: float
    temperature_c: float
    rainfall_mm: float
    soil_moisture_pct: float
    irrigation_mm: float
    nitrogen_kg_ha: float
    bunch_age_weeks: float
    disease_pct: float


COVARIATES = Week._fields[1:]
CSV_COLUMNS = ("farm_id", "week_start", "harvested_kg", "split", "source", "crop", *COVARIATES)
FEATURE_NAMES = (
    "horizon", "kg_t_scaled", "kg_t1_scaled", "kg_t2_scaled", "kg_t3_scaled",
    "mean_4w_scaled", "mean_8w_scaled", "target_minus_52w_scaled",
    *COVARIATES, *(f"{name}_mean_4w" for name in COVARIATES),
)


def harvest_factor(past):
    """Toy lagged effects. The first six weeks retain the underlying potential."""
    if len(past) < 6:
        return 1.0
    # For harvest in week t, none of these measurements are newer than t-1.
    nitrogen = sum(w.nitrogen_kg_ha for w in past[-6:-3]) / 3
    water = sum(w.rainfall_mm + w.irrigation_mm for w in past[-4:-1]) / 3
    moisture = sum(w.soil_moisture_pct for w in past[-4:-1]) / 3
    heat = sum(max(0, w.temperature_c - 28) for w in past[-4:-1]) / 3
    disease = sum(w.disease_pct for w in past[-3:]) / 3
    age = sum(w.bunch_age_weeks for w in past[-2:]) / 2
    return max(0, 1 + 0.055 * (age - 7) + 0.009 * (nitrogen - 4)
               - 0.003 * max(0, 35 - water) - 0.005 * abs(moisture - 34)
               - 0.018 * heat - 0.005 * disease)


def simulate(crop, farm_id):
    # This separate stream makes measurements independent of future potential.
    rng = random.Random(f"{base.SEED}:v2:{crop}:{farm_id}")
    phase = rng.uniform(0, math.tau)
    cohort = rng.uniform(0, math.tau)
    cohort_period = rng.uniform(12, 20)
    nitrogen_offset = rng.randrange(3)
    moisture, disease = 34.0, 5.0
    past = []
    for index, potential in enumerate(base.simulate(crop, farm_id)):
        kg = round(potential * harvest_factor(past), 2)
        cycle = math.sin(math.tau * index / 52 + phase)
        temperature = 27 + 2.2 * cycle + rng.gauss(0, 1.4)
        rain = max(0, 35 - 19 * cycle + rng.gauss(0, 16))
        irrigation = max(0, 28 - 0.7 * rain + (30 - moisture) + rng.gauss(0, 5))
        moisture = min(100, max(0, 0.65 * moisture + 0.35 * 34 + 0.20 * (rain + irrigation - 43)
                                - 0.6 * (temperature - 27) + rng.gauss(0, 2.3)))
        nitrogen = rng.uniform(6, 18) if index % 3 == nitrogen_offset else 0.0
        age = max(0, 7 + 2.3 * math.sin(math.tau * index / cohort_period + cohort) + rng.gauss(0, 0.5))
        outbreak = rng.uniform(8, 25) if rng.random() < 0.04 else 0
        disease = min(100, max(0, 0.82 * disease + 0.15 * max(0, moisture - 30)
                               + outbreak + rng.gauss(0, 1.5)))
        values = (temperature, rain, moisture, irrigation, nitrogen, age, disease)
        week = Week(kg, *(round(value, 2) for value in values))
        past.append(week)
        yield week


def write_csv(path, crop):
    with path.open("w", encoding="utf-8", newline="") as stream:
        writer = csv.writer(stream)
        writer.writerow(CSV_COLUMNS)
        for farm_id, split in base.farm_splits(crop).items():
            for index, week in enumerate(simulate(crop, farm_id)):
                writer.writerow([farm_id, base.monday(index), week.harvested_kg,
                                 split, "synthetic", crop, *week[1:]])


def read_farms(path):
    """Return split -> simulated farm ID -> chronological list of Week tuples."""
    expected = base.farm_splits(path.stem)
    farms = {"train": {}, "test": {}}
    with path.open(encoding="utf-8", newline="") as stream:
        rows = csv.DictReader(stream)
        if rows.fieldnames != list(CSV_COLUMNS):
            raise ValueError("Expected the synthetic V2 CSV columns")
        for row in rows:
            farm_id = row["farm_id"]
            if row["crop"] != path.stem or row["source"] != "synthetic":
                raise ValueError("Expected the matching synthetic crop")
            if farm_id not in expected or row["split"] != expected[farm_id]:
                raise ValueError("Unexpected synthetic farm or partition")
            weeks = farms[row["split"]].setdefault(farm_id, [])
            if None in row or None in row.values() or row["week_start"] != base.monday(len(weeks)):
                raise ValueError("Expected complete, consecutive synthetic weeks")
            weeks.append(Week(*(float(row[name]) for name in Week._fields)))
    for farm_id, split in expected.items():
        if farms[split].get(farm_id) != list(simulate(path.stem, farm_id)):
            raise ValueError("Incomplete or modified synthetic observations")
    return farms


def features(history, horizon):
    inputs, scale = base.features([week.harvested_kg for week in history], horizon)
    latest = history[-1][1:]
    means = [sum(week[i] for week in history[-4:]) / 4 for i in range(1, len(Week._fields))]
    return [*inputs, *latest, *means], scale


def examples(farms, horizon, start, end):
    for weeks in farms.values():
        for target in range(start, end):
            stop = target - horizon + 1
            inputs, scale = features(weeks[stop - base.HISTORY:stop], horizon)
            yield inputs, scale, weeks[target].harvested_kg


def harvests(farms):
    return {farm: [week.harvested_kg for week in weeks] for farm, weeks in farms.items()}


def train(crop, farms):
    from catboost import CatBoostRegressor

    v1, count = base.train(crop, harvests(farms))
    v1.get_metadata()["version"] = "v1"
    v1.set_feature_names(list(FEATURE_NAMES[:8]))
    params = v1.get_params()
    params["metadata"] = {**params["metadata"], "version": "v2"}
    v2 = CatBoostRegressor(**params)
    inputs, labels = [], []
    for horizon in base.HORIZONS:
        start = base.HISTORY - 1 + horizon
        for row, scale, actual in examples(farms, horizon, start, base.TRAIN_END):
            inputs.append(row)
            labels.append(actual / scale)
    if len(inputs) != count:
        raise ValueError("Unpaired training samples")
    v2.fit(inputs, labels)
    v2.set_feature_names(list(FEATURE_NAMES))
    return v1, v2, count


def evaluate(v1, v2, farms):
    scores = base.evaluate(v1, harvests(farms))
    for score in scores:
        score["v1"] = score.pop("catboost")
        rows = examples(farms, score["horizon"], base.TEST_START, base.WEEKS)
        inputs, scales, actual = zip(*rows)
        score["v2"] = metrics(actual, base.predict(v2, list(inputs), scales))
    return scores


def validated_scores(source, crop, test_farms):
    """Reject stale reports if a run stopped between saving trees and scoring them."""
    from catboost import CatBoostRegressor

    report = json.loads((source / "metrics.json").read_text())
    if report["source"] != "synthetic" or report["unit"] != "kg":
        raise ValueError("Unexpected comparison source or unit")
    scores = report["crops"][crop]["horizons"]
    if [s["horizon"] for s in scores] != list(base.HORIZONS):
        raise ValueError("Expected seven consecutive forecast horizons")
    models = []
    for version in ("v1", "v2"):
        model = CatBoostRegressor()
        model.load_model(str(source / f"{crop}_{version}.json"), format="json")
        models.append(model)
    for saved, calculated in zip(scores, evaluate(*models, test_farms)):
        if saved["count"] != calculated["count"]:
            raise ValueError("Unexpected number of evaluation targets")
        for method in ("v1", "v2", "seasonal_5w", "mean_4w"):
            for key in ("mae", "wape_percent"):
                if not math.isclose(saved[method][key], calculated[method][key], rel_tol=1e-10, abs_tol=1e-10):
                    raise ValueError(f"Stale {crop} {method} metrics for horizon {saved['horizon']}")
    return scores


def parity_cases(crop, v1, v2, farms):
    for farm_id, weeks in farms.items():
        for origin in range(base.TEST_START - 1, base.WEEKS - max(base.HORIZONS)):
            history = weeks[origin + 1 - base.HISTORY:origin + 1]
            inputs, scales = zip(*(features(history, h) for h in base.HORIZONS))
            yield {
                "crop": crop, "farm_id": farm_id, "origin": base.monday(origin),
                "quantities": base.predict(v1, [row[:8] for row in inputs], scales),
                "quantitiesV2": base.predict(v2, list(inputs), scales),
            }


def generate(output):
    output.mkdir(parents=True, exist_ok=True)
    report = {
        "source": "synthetic", "unit": "kg", "seed": base.SEED,
        "weeks_per_farm": base.WEEKS, "train_farms_per_crop": base.TRAIN_FARMS,
        "test_farms_per_crop": base.TEST_FARMS, "last_training_target": base.monday(base.TRAIN_END - 1),
        "first_test_origin": base.monday(base.TEST_START - max(base.HORIZONS)),
        "first_test_target": base.monday(base.TEST_START), "last_test_target": base.monday(base.WEEKS - 1),
        "crops": {},
    }
    parity = []
    for crop in ("banano", "platano"):
        path = output / f"{crop}.csv"
        write_csv(path, crop)
        farms = read_farms(path)
        v1, v2, count = train(crop, farms["train"])
        for version, model in (("v1", v1), ("v2", v2)):
            for extension in ("cbm", "json"):
                model.save_model(str(output / f"{crop}_{version}.{extension}"), format=extension)
        report["crops"][crop] = {
            "train_examples": count, "horizons": evaluate(v1, v2, farms["test"]),
        }
        parity.extend(parity_cases(crop, v1, v2, farms["test"]))
    for name, content in (("metrics", report), ("parity", parity)):
        text = json.dumps(content, indent=2, allow_nan=False)
        (output / f"{name}.json").write_text(text + "\n", encoding="utf-8")


if __name__ == "__main__":
    generate(OUTPUT)
