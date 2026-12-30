import math
import unittest
from io import StringIO

from municipal import BASELINES, make_examples, metrics, read_municipal, split_examples

HEADER = "cultivo,cod_mun,anio,municipio,departamento,sistemas,sembrada_ha,cosechada_ha,produccion_t,fuente,rendimiento_t_ha\n"


def rows(*lines):
    return read_municipal(StringIO(HEADER + "\n".join(lines)))


class MunicipalTest(unittest.TestCase):
    def test_recomputes_yield_and_skips_rows_without_harvested_area(self):
        observations = rows("platano,05002,2020,X,Y,1,12,10,85,uejq-wxrr,99", "banano,05002,2020,X,Y,1,5,0,7,uejq-wxrr,")
        self.assertEqual({("platano", "05002", 2020)}, set(observations))
        self.assertEqual(8.5, observations["platano", "05002", 2020].yield_t_ha)

    def test_rejects_duplicates_unknown_crops_and_invalid_values(self):
        valid = "banano,05002,2020,X,Y,1,5,5,40,uejq-wxrr,8"
        for line in [valid, "bananito,05002,2021,X,Y,1,5,5,40,a,8", "banano,05002,2021,X,Y,1,5,-1,40,a,8",
                     "banano,05002,2021,X,Y,1,5,5,nan,a,8"]:
            with self.subTest(line=line), self.assertRaises(ValueError):
                rows(valid, line)

    def test_examples_use_only_previous_years_and_mark_missing_lags(self):
        observations = rows(
            "banano,05002,2018,X,Y,1,10,10,60,2pnw-mmge,6",
            "banano,05002,2019,X,Y,2,12,10,80,uejq-wxrr,8",
            "banano,05045,2019,X,Y,1,10,10,120,uejq-wxrr,12",
            "banano,05002,2020,X,Y,2,12,10,100,uejq-wxrr,10",
        )
        example = next(row for row in make_examples(observations) if row.target_year == 2020)
        self.assertEqual((8, 6), example.lags[:2])
        self.assertTrue(math.isnan(example.lags[2]))
        self.assertEqual(10, example.department_median)
        self.assertEqual(2, example.years_observed)
        self.assertEqual(10, example.actual)
        self.assertEqual(7, BASELINES["mean_3y"](example))
        self.assertEqual(1, example.features()[-1])

    def test_needs_the_previous_year_to_build_an_example(self):
        observations = rows("platano,05002,2018,X,Y,1,10,10,60,a,6", "platano,05002,2020,X,Y,1,10,10,60,a,6")
        self.assertEqual([], make_examples(observations))

    def test_split_trains_on_earlier_targets_only(self):
        observations = rows(*(f"platano,05002,{year},X,Y,1,10,10,{year - 2000},a,1" for year in range(2020, 2026)))
        train, test = split_examples(make_examples(observations), 2024)
        self.assertEqual([2021, 2022, 2023], [row.target_year for row in train])
        self.assertEqual([2024], [row.target_year for row in test])

    def test_metrics_report_mae_and_wape(self):
        self.assertEqual({"mae_t_ha": 1.5, "wape_percent": 15.0}, metrics([10, 10], [8, 11]))


if __name__ == "__main__":
    unittest.main()
