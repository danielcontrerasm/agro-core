import unittest
from contextlib import redirect_stdout
from decimal import Decimal
from io import StringIO
from unittest.mock import patch

import laboratorio as lab


class CosechaTest(unittest.TestCase):
    def setUp(self):
        self.filas = lab.leer("cosecha.csv")

    def test_mismas_cuatro_semanas_para_ambos_pronosticos(self):
        resultados = lab.evaluar_cosecha(self.filas)
        self.assertEqual(resultados, [
            (5, 100, 200, 200),
            (6, 140, 240, 240),
            (7, 180, 280, 120),
            (8, 180, 160, 240),
        ])
        reales = [r.observado for r in resultados]
        self.assertEqual(lab.errores(reales, [r.media for r in resultados]), (80, 0.40))
        self.assertEqual(lab.errores(reales, [r.recta for r in resultados]), (60, 0.30))

    def test_cambiar_objetivo_o_futuro_no_cambia_el_pronostico(self):
        self.filas[4]["kg"] = "0"
        self.filas[5]["kg"] = "9999"
        primero = lab.evaluar_cosecha(self.filas)[0]
        self.assertEqual((primero.media, primero.recta), (100, 200))

    def test_cero_es_valido_y_wape_sin_denominador_es_indefinido(self):
        self.filas[4]["kg"] = "0"
        self.assertEqual(lab.evaluar_cosecha(self.filas[:5])[0].observado, 0)
        self.assertEqual(lab.errores([0], [100]), (100, None))

    def test_historia_insuficiente_hueco_o_duplicado(self):
        for filas in (self.filas[:4], self.filas[1:], self.filas[:2] + self.filas[1:]):
            with self.subTest(filas=filas), self.assertRaises(ValueError):
                lab.evaluar_cosecha(filas)

    def test_cantidades_invalidas(self):
        for kg in ("", "-1", "nan", "inf"):
            self.filas[0]["kg"] = kg
            with self.subTest(kg=kg), self.assertRaises(ValueError):
                lab.evaluar_cosecha(self.filas)


class PilotoSanidadTest(unittest.TestCase):
    def setUp(self):
        self.filas = lab.leer("estimaciones.csv")
        self.muestras = lab.leer("muestreos.csv")
        self.semana = [f for f in self.filas if f["lunes"] == "2026-12-07"]

    def test_mae_de_las_siete_semanas_de_b2(self):
        b2 = [f for f in self.filas if f["bloque"] == "B2"]
        reales = [lab.observar_semana(f, self.muestras) for f in b2]
        self.assertEqual(reales, [10, 12, 16, 14, 10, 12, 20])
        for campo, mae in (("v1_pct", 20 / 7), ("v2_pct", 1)):
            self.assertEqual(lab.errores(reales, [float(f[campo]) for f in b2])[0], mae)

    def test_orden_y_aciertos_con_dos_cupos(self):
        for metodo, primeros, resultado in (
            ("agenda", ["B1", "B3"], (0, 2)),
            ("ultima_pct", ["B3", "B2"], (1, 1)),
            ("v1_pct", ["B3", "B2"], (1, 1)),
            ("v2_pct", ["B2", "B4"], (2, 0)),
        ):
            with self.subTest(metodo=metodo):
                orden = lab.ordenar_bloques(self.semana, metodo)
                self.assertEqual([f["bloque"] for f in orden[:2]], primeros)
                self.assertEqual(lab.evaluar_prioridad(orden, self.muestras, 2), resultado)

    def test_margenes_y_mae_de_una_semana(self):
        orden = lab.ordenar_bloques(self.semana, "v2_pct")
        self.assertEqual([lab.margen(f, "v2_pct") for f in orden], [7, 4, -1, -4])
        reales = [lab.observar_semana(f, self.muestras) for f in self.semana]
        self.assertEqual(reales, [6, 20, 12, 14])
        for campo, mae in (("ultima_pct", 4.25), ("v1_pct", 3.5), ("v2_pct", 1.5)):
            self.assertEqual(lab.errores(reales, [float(f[campo]) for f in self.semana])[0], mae)

    def test_solo_la_primera_rutina_compatible_no_anulada_de_la_semana(self):
        b2 = self.semana[1]
        muestra = next(v for v in self.muestras if v["id"] == "11")
        otro_id = dict(muestra, id="120", afectadas="0")
        self.assertEqual(lab.observar_semana(b2, [otro_id, *self.muestras]), 20)
        lunes = dict(muestra, visita_utc="2026-12-07T00:00", afectadas="1")
        self.assertEqual(lab.observar_semana(b2, [*self.muestras, lunes]), 2)
        siguiente = dict(muestra, visita_utc="2026-12-14T00:00")
        self.assertIsNone(lab.observar_semana(b2, [siguiente]))

    def test_sin_visita_fuera_de_los_primeros_k_tambien_falta_seguimiento(self):
        orden = lab.ordenar_bloques(self.semana, "v2_pct")
        incompletas = [v for v in self.muestras if v["bloque"] != "B1"]
        self.assertIsNone(lab.evaluar_prioridad(orden, incompletas, 2))

    def informe_piloto(self, muestras):
        salida = StringIO()
        with patch.object(lab, "leer", side_effect=[self.filas, muestras]), redirect_stdout(salida):
            lab.mostrar_piloto()
        return salida.getvalue()

    def test_sin_ultima_visita_no_compara_orden_y_calcula_mae_de_seis_semanas(self):
        informe = self.informe_piloto([v for v in self.muestras if v["id"] != "11"])
        self.assertNotIn("aciertos", informe)
        self.assertIn("6/7 semanas observadas", informe)
        self.assertIn("V1   MAE de B2 2.33 pp", informe)
        self.assertIn("V2   MAE de B2 0.83 pp", informe)

    def test_sin_observaciones_informa_cobertura_cero_y_omite_mae(self):
        informe = self.informe_piloto([])
        self.assertIn("0/7 semanas observadas", informe)
        self.assertNotIn("MAE de B2", informe)
        self.assertNotIn("aciertos", informe)

    def test_margenes_decimales_iguales_respetan_el_vencimiento(self):
        b1 = dict(self.semana[0], v2_pct="12.1", umbral_pct="10")
        b2 = dict(self.semana[1], v2_pct="22.1", umbral_pct="20")
        for fila in (b1, b2):
            self.assertEqual(lab.margen(fila, "v2_pct"), Decimal("2.1"))
        self.assertEqual(lab.ordenar_bloques([b2, b1], "v2_pct"), [b1, b2])

    def test_igualdad_cuenta_y_desempate_por_vencimiento_y_codigo(self):
        empate = [dict(f, v2_pct=f["umbral_pct"]) for f in reversed(self.semana)]
        empate[0]["vencimiento"] = "2026-12-07"
        orden = lab.ordenar_bloques(empate, "v2_pct")
        self.assertEqual([f["bloque"] for f in orden], ["B1", "B4", "B3", "B2"])
        orden[0]["umbral_pct"] = "6"
        self.assertEqual(lab.evaluar_prioridad(orden, self.muestras, 1), (1, 2))

    def test_rechaza_semana_ambigua_y_cupos_invalidos(self):
        for filas in (self.filas, self.semana + self.semana):
            with self.assertRaises(ValueError):
                lab.ordenar_bloques(filas, "v1_pct")
        for k in (0, 4, 5, 1.5, True):
            with self.assertRaises(ValueError):
                lab.evaluar_prioridad(self.semana, self.muestras, k)

    def test_no_calcula_prioridad_sin_umbral_o_con_resultado_imposible(self):
        for cambio in ({"umbral_pct": ""}, {"v2_pct": "101"}, {"v2_pct": "-1"},
                       {"v2_pct": "NaN"}, {"umbral_pct": "Inf"}, {"v2_pct": "demasiado"}):
            with self.assertRaises(ValueError):
                lab.ordenar_bloques([{**self.semana[0], **cambio}], "v2_pct")


class ClasificacionAlternativaTest(unittest.TestCase):
    def setUp(self):
        self.cortes = lab.leer("cortes.csv")
        self.visitas = lab.leer("visitas.csv")
        self.corte = self.cortes[0]
        self.visita = self.visitas[1]

    def test_pares_y_matrices_con_igualdad_en_ambos_cortes(self):
        pares = [(float(c["p"]), lab.etiqueta(c, self.visitas)) for c in self.cortes]
        self.assertEqual(pares, [
            (0.90, 1), (0.80, 0), (0.70, 1), (0.60, 1), (0.55, 0),
            (0.40, 1), (0.30, 0), (0.10, 0), (0.95, None),
        ])
        alto = lab.clasificar(pares, 0.60)
        bajo = lab.clasificar(pares, 0.40)
        self.assertEqual(alto, (3, 1, 3, 1))
        self.assertEqual(bajo, (4, 2, 2, 0))
        self.assertEqual(alto.metricas(), dict.fromkeys(["precisión", "sensibilidad", "exactitud", "F1"], 0.75))
        self.assertEqual(bajo.metricas(), {
            "precisión": 2 / 3, "sensibilidad": 1, "exactitud": 0.75, "F1": 0.8,
        })

    def test_excluye_el_corte_e_incluye_exactamente_siete_dias(self):
        for fecha, y in (("2026-03-01T12:00", None), ("2026-03-01T12:01", 1),
                         ("2026-03-08T12:00", 1), ("2026-03-08T12:01", None)):
            with self.subTest(fecha=fecha):
                visita = dict(self.visita, visita_utc=fecha)
                self.assertEqual(lab.etiqueta(self.corte, [visita]), y)

    def test_excluye_visitas_ajenas_y_anuladas(self):
        for campo, valor in (("finca", "SIM-B"), ("bloque", "B02"), ("problema", "P2"), ("anulada", "1")):
            with self.subTest(campo=campo):
                alterada = {**self.visita, campo: valor}
                self.assertIsNone(lab.etiqueta(self.corte, [alterada]))

    def test_elige_por_fecha_y_luego_por_id(self):
        empate = dict(self.visita, id="10", afectadas="0")
        self.assertEqual(lab.etiqueta(self.corte, [empate, *self.visitas]), 1)
        self.assertEqual(lab.etiqueta(dict(self.corte, umbral_pct="21"), self.visitas), 0)

    def test_conteos_imposibles(self):
        for afectadas in ("-1", "21"):
            with self.assertRaises(ValueError):
                lab.etiqueta(self.corte, [dict(self.visita, afectadas=afectadas)])
        with self.assertRaises(ValueError):
            lab.etiqueta(self.corte, [dict(self.visita, inspeccionadas="0", afectadas="0")])

    def test_sin_etiquetas_no_hay_metricas(self):
        matriz = lab.clasificar([(0.95, None)], 0.40)
        self.assertEqual(sum(matriz), 0)
        self.assertTrue(all(v is None for v in matriz.metricas().values()))

    def test_fuera_de_rango(self):
        with self.assertRaises(ValueError):
            lab.clasificar([(1.1, 1)], 0.60)
        with self.assertRaises(ValueError):
            lab.etiqueta(dict(self.corte, umbral_pct="101"), self.visitas)


if __name__ == "__main__":
    unittest.main()
