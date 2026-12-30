"""Synthetic weekly black Sigatoka samples. The curves are demo assumptions, not agronomic parameters."""

import math
import random
from datetime import date, timedelta
from typing import NamedTuple, Optional

DEMO_SEED = 2026  # Fixed before looking at any result. Never pick it by its score.
START = date.fromisocalendar(2023, 1, 1)
WEEKS = 156
TEST_START = WEEKS - 52
TRAIN_FARMS = 16
TEST_FARMS = 4
BLOCKS = ("B1", "B2", "B3", "B4", "B5")
CROPS = ("banano", "platano")
# The second scenario is the control: weather is recorded but never touches the disease.
SCENARIOS = {"weather": 0.15, "no_weather": 0.0}

VISITS_NEEDED = 4
VISIT_WINDOW = 6  # The four visits must fall in the last six weeks, so short gaps are allowed.
MAX_VISIT_AGE = 2
CLIMATE_WEEKS = 4
V1_FEATURES = (
    *(f"incidence_{i}" for i in range(1, 5)), *(f"inspected_{i}" for i in range(1, 5)),
    "recent_change", "weeks_since_visit", "weeks_covered",
)
V2_FEATURES = (*V1_FEATURES, "rain_7d", "temperature_7d", "humidity_7d",
               "rain_28d", "temperature_28d", "humidity_28d")


class Climate(NamedTuple):
    rainfall_mm: float
    temperature_c: float
    humidity_pct: float


class Visit(NamedTuple):
    inspected: int
    affected: int

    @property
    def incidence(self):
        return 100 * self.affected / self.inspected


class Farm(NamedTuple):
    climate: list  # Climate or None (station without data), one per week.
    visits: dict  # block -> [Visit or None]
    thresholds: dict  # block -> [threshold known at the start of each week]


def monday(index):
    return (START + timedelta(weeks=index)).isoformat()


def farm_ids(crop, split):
    numbers = range(1, TRAIN_FARMS + 1) if split == "train" else range(TRAIN_FARMS + 1, TRAIN_FARMS + TEST_FARMS + 1)
    return [f"SIM-S{crop[0].upper()}{number:02}" for number in numbers]


def simulate_weather(rng):
    phase = rng.uniform(-0.5, 0.5)
    wet = 0.0
    for week in range(WEEKS):
        season = 0.7 * math.sin(math.tau * week / 52 - 1.8 + phase) + 0.4 * math.sin(2 * math.tau * week / 52 + phase)
        wet = 0.6 * wet + rng.gauss(0, 0.6)
        yield Climate(round(max(0, 45 + 25 * (season + wet) + rng.gauss(0, 8)), 1),
                      round(27.5 - 0.7 * season + rng.gauss(0, 0.7), 1),
                      round(min(100, max(50, 83 + 4 * (season + wet) + rng.gauss(0, 1.5))), 1))


def wetness(weeks):
    return sum((w.rainfall_mm - 45) / 50 + (w.humidity_pct - 83) / 8 for w in weeks) / len(weeks)


def simulate(crop, farm_id, scenario, seed=DEMO_SEED):
    """Both scenarios share every random draw, so only the weather effect differs."""
    effect = SCENARIOS[scenario]
    rng = random.Random(f"{seed}:weather:{crop}:{farm_id}")
    weather = list(simulate_weather(rng))
    station = [None if rng.random() < 0.03 else row for row in weather]
    farm_rng = random.Random(f"{seed}:farm:{crop}:{farm_id}")
    noise = 0.12 if crop == "banano" else 0.16
    farm_shocks = [farm_rng.gauss(0, noise) for _ in range(WEEKS)]
    visits, thresholds = {}, {}
    for block in BLOCKS:
        rng = random.Random(f"{seed}:block:{crop}:{farm_id}:{block}")
        usual = rng.uniform(-3.6, -1.3)  # Logit of the usual incidence, about 3 % to 21 %.
        sample = rng.choice((30, 40, 50, 60))
        threshold = rng.choice((10, 12, 15, 20))
        change_week, new_threshold = rng.randrange(WEEKS), rng.choice((10, 12, 15, 20))
        level, control = usual, 0.0
        visits[block], thresholds[block] = [], []
        for week in range(WEEKS):
            # Symptoms answer to the weather of three to five weeks before the visit.
            push = effect * wetness(weather[week - 5:week - 2]) if week >= 5 else 0
            outbreak = rng.uniform(0.4, 1.2) if rng.random() < 0.02 else 0
            level = usual + 0.85 * (level - usual) + push + farm_shocks[week] + rng.gauss(0, 0.15) + outbreak - control
            control *= 0.5
            current = new_threshold if week >= change_week else threshold
            prevalence = 1 / (1 + math.exp(-level))
            affected = sum(rng.random() < prevalence for _ in range(sample))
            missed = rng.random() < 0.08
            visit = None if missed else Visit(sample, affected)
            if visit and visit.incidence >= current:
                control += 0.25  # The simulated team reacts to what it saw.
            visits[block].append(visit)
            thresholds[block].append(current)
    return Farm(station, visits, thresholds)


def recent_visits(visits, target):
    """Newest first, as (weeks before target, visit), or None without enough history at Sunday's close."""
    found = [(age, visits[target - age]) for age in range(1, VISIT_WINDOW + 1)
             if target - age >= 0 and visits[target - age] is not None][:VISITS_NEEDED]
    if len(found) < VISITS_NEEDED or found[0][0] > MAX_VISIT_AGE:
        return None
    return found


def climate_features(climate, target) -> Optional[list]:
    weeks = climate[max(0, target - CLIMATE_WEEKS):target]
    if len(weeks) < CLIMATE_WEEKS or None in weeks:
        return None
    return [*weeks[-1], sum(w.rainfall_mm for w in weeks),
            sum(w.temperature_c for w in weeks) / CLIMATE_WEEKS, sum(w.humidity_pct for w in weeks) / CLIMATE_WEEKS]


def history_features(found):
    incidences = [visit.incidence for _, visit in found]
    return [*incidences, *(visit.inspected for _, visit in found),
            incidences[0] - sum(incidences[1:]) / 3, found[0][0], found[-1][0]]
