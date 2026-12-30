import unittest
from datetime import date
from io import StringIO
from unittest.mock import Mock

from benchmark import (
    HORIZON, TEST_START, WEEK, load_sample, make_examples, metrics,
    read_observations, seasonal_average, split_examples,
)


class BenchmarkTest(unittest.TestCase):
    def test_seasonal_average_centers_on_target_minus_52_weeks(self):
        observations = {("A", TEST_START - i * WEEK): i for i in range(55)}
        target = next(row for row in make_examples(observations) if row.target == TEST_START)
        self.assertEqual(52, seasonal_average(observations, target))

    def test_reads_iso_week_53_across_calendar_year(self):
        rows = read_observations(StringIO(
            "Farm,Year,Week,Prod_real_Ha\nA,2015,53,12\nA,2016,1,0\n"
        ))
        self.assertEqual(12, rows["A", date(2015, 12, 28)])
        self.assertEqual(0, rows["A", date(2016, 1, 4)])

    def test_rejects_duplicate_and_invalid_observations(self):
        for row in ["A,2015,1,42", "A,2016,53,0", "D,2017,2,nan", "A,2016,4,-1",
                    "B,2016,10,inf", "Z,2015,4,1"]:
            with self.subTest(row=row), self.assertRaises(ValueError):
                read_observations(StringIO("Farm,Year,Week,Prod_real_Ha\nA,2015,1,0\n" + row))

    def test_rejects_an_unrecognized_archive_before_opening_it(self):
        path = Mock()
        path.read_bytes.return_value = b"different sample"
        with self.assertRaisesRegex(ValueError, "original"):
            load_sample(path)

    def test_uses_only_same_farm_history_available_at_origin(self):
        origin = TEST_START - HORIZON
        observations = {("A", origin + i * WEEK): i + 3 for i in range(-3, 8)}
        observations["B", origin] = 999
        row, = make_examples(observations)
        self.assertEqual((3, 2, 1, 0), row.history)
        self.assertEqual(10, row.actual)
        self.assertEqual(TEST_START, row.target)
        observations["A", origin + WEEK] = 123
        observations["A", row.target] = 456
        self.assertEqual(row.features(), make_examples(observations)[0].features())

    def test_never_compresses_gaps_or_borrows_another_farms_target(self):
        baseline = {("A", TEST_START + i * WEEK): 0 for i in range(-3, 9)}
        for missing in [-1, 7]:
            observations = baseline.copy()
            monday = TEST_START + missing * WEEK
            observations["B", monday] = observations.pop(("A", monday))
            self.assertFalse(any(row.origin == TEST_START for row in make_examples(observations)))

    def test_purges_training_labels_at_or_after_first_test_origin(self):
        observations = {("A", TEST_START + i * WEEK): 1 for i in range(-20, 5)}
        examples = make_examples(observations)
        train, test = split_examples(examples)
        self.assertEqual(TEST_START, min(row.target for row in test))
        self.assertLess(max(row.target for row in train), min(row.origin for row in test))
        self.assertEqual(7, len(examples) - len(train) - len(test))
        with self.assertRaises(ValueError):
            split_examples(test)

    def test_scores_use_aggregate_weight_and_distinguish_zero_denominator(self):
        self.assertEqual({"mae": 2, "wape_percent": 40}, metrics([0, 10], [3, 9]))
        self.assertIsNone(metrics([0], [1])["wape_percent"])
        with self.assertRaises(ValueError):
            metrics([1, 2], [1])


if __name__ == "__main__":
    unittest.main()
