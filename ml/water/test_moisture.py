import math
import unittest
from datetime import date
from io import StringIO

from moisture import holdout_folds, metrics, read_pairs

HEADER = ("treatment_code,irrigation_pct,node_id,week_start,VWC_calibrated_pct,soil_temp_C,pH,N_mg_kg,P_mg_kg,"
          "K_mg_kg,ET0_mm_day,VPD_kPa,precipitation_mm,irrigation_applied_mm,semana_objetivo,objetivo,particion\n")


def row(node, week, moisture, target, partition="entrenamiento", et0="4", target_week=None):
    target_week = target_week or date.fromisoformat(week).fromordinal(date.fromisoformat(week).toordinal() + 7).isoformat()
    return f"T1,30,{node},{week},{moisture},29,7,25,13,135,{et0},0.9,15,0,{target_week},{target},{partition}"


def pairs(*lines):
    return read_pairs(StringIO(HEADER + "\n".join(lines)))


class MoistureTest(unittest.TestCase):
    def test_previous_change_comes_from_the_same_node_one_week_earlier(self):
        result = pairs(row(1, "2024-04-01", 19, 19.5), row(1, "2024-04-08", 19.5, 20), row(2, "2024-04-08", 15, 15))
        by_key = {(pair.node, pair.week): pair for pair in result}
        self.assertTrue(math.isnan(by_key["1", date(2024, 4, 1)].previous_change))
        self.assertEqual(0.5, by_key["1", date(2024, 4, 8)].previous_change)
        self.assertTrue(math.isnan(by_key["2", date(2024, 4, 8)].previous_change))

    def test_features_exclude_node_and_keep_missing_weather_as_nan(self):
        pair = pairs(row(7, "2024-04-01", 19, 19.5, et0=""))[0]
        features = pair.features(with_irrigation=False)
        self.assertEqual(19, features[0])
        self.assertTrue(math.isnan(features[2]))
        self.assertEqual(6, len(features))
        self.assertEqual(30, pair.features(with_irrigation=True)[-1])

    def test_rejects_duplicates_wrong_horizon_and_unknown_partitions(self):
        valid = row(1, "2024-04-01", 19, 19.5)
        for line in [valid, row(1, "2024-04-08", 19, 19.5, target_week="2024-04-22"),
                     row(1, "2024-04-08", 19, 19.5, partition="reserva"), row(1, "2024-04-08", "", 19.5)]:
            with self.subTest(line=line), self.assertRaises(ValueError):
                pairs(valid, line)

    def test_holdout_folds_cover_every_node_once(self):
        folds = holdout_folds([str(node) for node in range(1, 27)])
        self.assertEqual(5, len(folds))
        self.assertEqual({str(node) for node in range(1, 27)}, set().union(*folds))
        self.assertEqual(26, sum(len(fold) for fold in folds))

    def test_metrics_report_mae_and_rmse_in_points(self):
        self.assertEqual({"mae_pp": 0.5, "rmse_pp": 0.5}, metrics([20, 20], [19.5, 20.5]))


if __name__ == "__main__":
    unittest.main()
