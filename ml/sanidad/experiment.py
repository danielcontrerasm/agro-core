"""Compare CatBoost V1 and V2 with simple references, over several seeds and a no-weather control."""

import argparse
import json
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import numpy as np

from sigatoka import (
    BLOCKS, CROPS, DEMO_SEED, SCENARIOS, TEST_FARMS, TEST_START, TRAIN_FARMS, V1_FEATURES, V2_FEATURES,
    WEEKS, climate_features, farm_ids, history_features, monday, recent_visits, simulate,
)

ROOT = Path(__file__).resolve().parents[2]
SEEDS = tuple(range(DEMO_SEED, DEMO_SEED + 10))
SLOTS = 2
METHODS = ("last", "mean_4", "linear_v1", "linear_v2", "v1", "v2")
FIRST_CUTOFF = TEST_START + 6  # Leaves seven past evaluations to show at the first close.
HISTORY_SHOWN = 14


def examples(farms, start, end):
    """One row per block and week. Everything but `observed` is known at the previous Sunday's close."""
    for farm_id, farm in farms.items():
        for target in range(start, end):
            climate = climate_features(farm.climate, target)
            for block in BLOCKS:
                found = recent_visits(farm.visits[block], target)
                visit = farm.visits[block][target]
                yield {
                    "farm": farm_id, "block": block, "target": target,
                    "history": found and history_features(found), "climate": climate,
                    "mean_4": found and 100 * sum(v.affected for _, v in found) / sum(v.inspected for _, v in found),
                    "threshold": farm.thresholds[block][target - 1],
                    "observed": visit and visit.incidence,
                }


class Linear:
    """Least squares on standardized inputs, with a small fixed ridge penalty."""

    def fit(self, inputs, labels):
        x, y = np.asarray(inputs, float), np.asarray(labels, float)
        self.center, self.scale, self.bias = x.mean(axis=0), x.std(axis=0), y.mean()
        self.scale[self.scale == 0] = 1
        z = (x - self.center) / self.scale
        self.weights = np.linalg.solve(z.T @ z + np.eye(z.shape[1]), z.T @ (y - self.bias))
        return self

    def predict(self, inputs):
        return (np.asarray(inputs, float) - self.center) / self.scale @ self.weights + self.bias


def catboost(seed):
    from catboost import CatBoostRegressor

    return CatBoostRegressor(iterations=80, depth=4, learning_rate=0.07, thread_count=1,
                             random_seed=seed, verbose=False, allow_writing_files=False)


def fit_models(farms, seed):
    # Every model learns from the same rows, so V1 and V2 differ only in their inputs.
    rows = [r for r in examples(farms, 1, TEST_START)
            if r["history"] and r["climate"] and r["observed"] is not None]
    labels = [r["observed"] for r in rows]
    v1 = [r["history"] for r in rows]
    v2 = [r["history"] + r["climate"] for r in rows]
    if len(v2[0]) != len(V2_FEATURES) or len(v1[0]) != len(V1_FEATURES):
        raise ValueError("Unexpected feature count")
    return {"linear_v1": Linear().fit(v1, labels), "linear_v2": Linear().fit(v2, labels),
            "v1": catboost(seed).fit(v1, labels), "v2": catboost(seed).fit(v2, labels)}, len(rows)


def predict(models, rows):
    """Add an estimate per method. Missing history or weather leaves None instead of a guess."""
    for row in rows:
        row["last"] = row["history"] and row["history"][0]
    for name, model in models.items():
        needs_climate = name.endswith("v2")
        usable = [r for r in rows if r["history"] and (r["climate"] or not needs_climate)]
        for row in rows:
            row[name] = None
        inputs = [r["history"] + (r["climate"] if needs_climate else []) for r in usable]
        for row, value in zip(usable, model.predict(inputs)):
            row[name] = min(100.0, max(0.0, float(value)))
    return rows


def evaluate(rows):
    scored = [r for r in rows if r["observed"] is not None and r["history"] and r["climate"]]
    errors = {m: float(np.mean([abs(r[m] - r["observed"]) for r in scored])) for m in METHODS}
    weeks = {}
    for row in scored:
        weeks.setdefault((row["farm"], row["target"]), []).append(row)
    # Hits are only comparable when all five blocks were estimated and visited.
    complete = [blocks for blocks in weeks.values() if len(blocks) == len(BLOCKS)]
    crossed = lambda r: r["observed"] >= r["threshold"]
    orders = {m: (lambda r, m=m: (r["threshold"] - r[m], -r["history"][9], r["block"])) for m in METHODS}
    orders["agenda"] = lambda r: (-r["history"][9], r["block"])
    hits = {m: sum(crossed(r) for blocks in complete for r in sorted(blocks, key=key)[:SLOTS])
            for m, key in orders.items()}
    return {
        "count": len(scored), "mae": errors, "complete_weeks": len(complete), "hits": hits,
        "possible_hits": sum(min(SLOTS, sum(map(crossed, blocks))) for blocks in complete),
    }


def run(task):
    scenario, crop, seed = task
    train = {f: simulate(crop, f, scenario, seed) for f in farm_ids(crop, "train")}
    test = {f: simulate(crop, f, scenario, seed) for f in farm_ids(crop, "test")}
    models, count = fit_models(train, seed)
    rows = predict(models, list(examples(test, TEST_START, WEEKS)))
    return {"scenario": scenario, "crop": crop, "seed": seed, "train_examples": count, **evaluate(rows)}, \
        rows if seed == DEMO_SEED else None


def summarize(results):
    """Published figures average every seed. The demo seed is just one of them."""
    gains = [r["mae"]["v1"] - r["mae"]["v2"] for r in results]
    return {
        "seeds": len(results), "count": sum(r["count"] for r in results),
        "mae": {m: float(np.mean([r["mae"][m] for r in results])) for m in METHODS},
        "v2Gain": {"mean": float(np.mean(gains)), "min": min(gains), "max": max(gains),
                   "wins": sum(g > 0 for g in gains)},
        "hits": {m: sum(r["hits"][m] for r in results) for m in (*METHODS, "agenda")},
        "possibleHits": sum(r["possible_hits"] for r in results),
        "completeWeeks": sum(r["complete_weeks"] for r in results),
    }


def demo_farms(scenario, crop, rows):
    """Only held-out synthetic farms reach the browser, with estimates computed offline."""
    first = FIRST_CUTOFF + 1 - HISTORY_SHOWN
    estimates = {(r["farm"], r["block"], r["target"]): r for r in rows}
    rounded = lambda value: None if value is None else round(value, 4)
    farms = []
    for farm_id in farm_ids(crop, "test"):
        farm = simulate(crop, farm_id, scenario)
        blocks = []
        for block in BLOCKS:
            weekly = [estimates.get((farm_id, block, w)) for w in range(first, WEEKS)]
            blocks.append({
                "code": block, "visits": farm.visits[block][first:], "thresholds": farm.thresholds[block][first:],
                "v1": [r and rounded(r["v1"]) for r in weekly], "v2": [r and rounded(r["v2"]) for r in weekly],
            })
        farms.append({"id": farm_id, "climate": farm.climate[first:], "blocks": blocks})
    return farms


def generate(report_path, destination, seeds=SEEDS):
    tasks = [(s, c, seed) for s in SCENARIOS for c in CROPS for seed in seeds]
    with ProcessPoolExecutor() as pool:
        results = list(pool.map(run, tasks))
    payload = {"firstMonday": monday(FIRST_CUTOFF + 1 - HISTORY_SHOWN), "historyWeeks": HISTORY_SHOWN,
               "slots": SLOTS, "scenarios": {}}
    for scenario in SCENARIOS:
        payload["scenarios"][scenario] = {}
        for crop in CROPS:
            group = [(r, rows) for r, rows in results if (r["scenario"], r["crop"]) == (scenario, crop)]
            demo = next(rows for r, rows in group if r["seed"] == DEMO_SEED)
            payload["scenarios"][scenario][crop] = {
                "summary": summarize([r for r, _ in group]), "farms": demo_farms(scenario, crop, demo)}
    report = {
        "source": "synthetic", "unit": "percentage points", "demo_seed": DEMO_SEED,
        "train_farms_per_crop": TRAIN_FARMS, "test_farms_per_crop": TEST_FARMS,
        "last_training_target": monday(TEST_START - 1), "first_test_target": monday(TEST_START),
        "last_test_target": monday(WEEKS - 1), "runs": [r for r, _ in results],
    }
    report_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.write_text(json.dumps(report, indent=2, allow_nan=False) + "\n", encoding="utf-8")
    text = json.dumps(payload, allow_nan=False, separators=(",", ":"))
    destination.write_text(text.replace("},{", "},\n{") + "\n", encoding="utf-8")
    return payload


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--report", type=Path, default=ROOT / "build/sanidad-synthetic/metrics.json")
    parser.add_argument("--destination", type=Path, default=ROOT / "frontend/src/lib/sigatokaSynthetic.json")
    args = parser.parse_args()
    for name, crops in generate(args.report, args.destination)["scenarios"].items():
        for crop_name, data in crops.items():
            print(name, crop_name, json.dumps(data["summary"], indent=1))
