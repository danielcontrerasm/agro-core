"""Tres ejercicios de aprendizaje automático con datos ficticios y Python 3.9+."""

import csv
from datetime import datetime, timedelta
from decimal import Decimal, InvalidOperation
from math import isfinite
from pathlib import Path
from statistics import mean
from typing import NamedTuple, Optional


def leer(nombre):
    ruta = Path(__file__).with_name(nombre)
    with ruta.open(encoding="utf-8", newline="") as archivo:
        return list(csv.DictReader(archivo))


class Pronostico(NamedTuple):
    semana: int
    media: float
    recta: float
    observado: float


def extrapolar_recta(kg):
    """Ajusta y = b + m·x por mínimos cuadrados y evalúa la semana siguiente."""
    semanas = range(1, len(kg) + 1)
    centro_x = mean(semanas)
    centro_y = mean(kg)
    numerador = sum((x - centro_x) * (y - centro_y) for x, y in zip(semanas, kg))
    denominador = sum((x - centro_x) ** 2 for x in semanas)
    pendiente = numerador / denominador
    intercepto = centro_y - pendiente * centro_x
    return intercepto + pendiente * (len(kg) + 1)


def evaluar_cosecha(filas):
    if len(filas) < 5:
        raise ValueError("Hacen falta cuatro semanas de historia y una de evaluación.")
    serie = []
    for numero, fila in enumerate(filas, start=1):
        if int(fila["semana"]) != numero:
            raise ValueError("Se esperan semanas consecutivas desde 1, sin duplicados.")
        kg = float(fila["kg"])
        if not isfinite(kg) or kg < 0:
            raise ValueError("Cada semana requiere kg finitos y no negativos.")
        serie.append(kg)

    resultados = []
    for objetivo in range(4, len(serie)):
        historia = serie[objetivo - 4:objetivo]
        resultados.append(Pronostico(
            objetivo + 1, mean(historia), extrapolar_recta(historia), serie[objetivo]
        ))
    return resultados


def dividir(numerador, denominador):
    return numerador / denominador if denominador else None


def errores(observados, predichos):
    if not observados or len(observados) != len(predichos):
        raise ValueError("Se requiere un pronóstico por cada observación.")
    absolutos = [abs(y - estimado) for y, estimado in zip(observados, predichos)]
    return mean(absolutos), dividir(sum(absolutos), sum(observados))


def incidencia(visita):
    total = int(visita["inspeccionadas"])
    afectadas = int(visita["afectadas"])
    if total < 1 or not 0 <= afectadas <= total:
        raise ValueError("Revisa los conteos de la visita " + visita["id"])
    return 100 * afectadas / total


def orden_visita(visita):
    return datetime.fromisoformat(visita["visita_utc"]), int(visita["id"])


# Piloto de regresión. Se simula una única finca, cultivo y problema.
def observar_semana(fila, muestreos):
    lunes = datetime.fromisoformat(fila["lunes"])
    siguiente = lunes + timedelta(days=7)
    elegibles = (
        v for v in muestreos
        if v["bloque"] == fila["bloque"] and v["tipo"] == "rutina"
        and v["metodo"] == "M1" and v["anulada"] == "0"
        and lunes <= datetime.fromisoformat(v["visita_utc"]) < siguiente
    )
    primera = min(elegibles, key=orden_visita, default=None)
    return incidencia(primera) if primera is not None else None


def margen(fila, metodo):
    # Dos márgenes idénticos deben llegar al desempate por vencimiento y bloque.
    try:
        estimacion = Decimal(str(fila[metodo]))
        umbral = Decimal(str(fila["umbral_pct"]))
    except InvalidOperation as error:
        raise ValueError("La estimación y el umbral deben ser valores decimales.") from error
    if not all(v.is_finite() and 0 <= v <= 100 for v in (estimacion, umbral)):
        raise ValueError("Revisa estimación y umbral. Ambos se expresan entre 0 y 100.")
    return estimacion - umbral


def ordenar_bloques(filas, metodo):
    """Usa exclusivamente valores disponibles al cierre de una misma semana."""
    if len({f["lunes"] for f in filas}) != 1 or len({f["bloque"] for f in filas}) != len(filas):
        raise ValueError("Elige una semana con un registro por bloque.")
    if any(not f["umbral_pct"] for f in filas):
        raise ValueError("Sin umbral no se compara esta semana. Conserva la agenda.")

    def prioridad(fila):
        diferencia = 0 if metodo == "agenda" else margen(fila, metodo)
        return -diferencia, fila["vencimiento"], fila["bloque"]

    return sorted(filas, key=prioridad)


def evaluar_prioridad(orden, muestreos, k):
    if type(k) is not int or not 1 <= k < len(orden):
        raise ValueError("K debe ser un entero positivo menor que el número de bloques.")
    cruces = []
    for fila in orden:
        observado = observar_semana(fila, muestreos)
        if observado is None:
            return None  # No atribuir un acierto o fallo a una semana incompleta.
        cruces.append(observado >= float(fila["umbral_pct"]))
    return sum(cruces[:k]), sum(cruces[k:])


def mostrar_piloto():
    print("\nSanidad AI · piloto propuesto · datos sintéticos · SIM-S01 · banano")
    estimaciones = leer("estimaciones.csv")
    semana = [f for f in estimaciones if f["lunes"] == "2026-12-07"]
    metodos = {"Agenda": "agenda", "Última": "ultima_pct", "V1": "v1_pct", "V2": "v2_pct"}
    ordenes = {nombre: ordenar_bloques(semana, campo) for nombre, campo in metodos.items()}
    print("7–13 dic 2026 UTC · V2 · K = 2")
    for fila in ordenes["V2"]:
        print(f"{fila['bloque']}   estimación {fila['v2_pct']}%   umbral {fila['umbral_pct']}%"
              f"   margen {margen(fila, 'v2_pct'):+g} pp")

    # Se revelan las visitas después de ordenar los bloques para las cuatro alternativas.
    muestreos = leer("muestreos.csv")
    observados = [observar_semana(f, muestreos) for f in semana]
    print("Incidencia observada en la primera visita rutinaria")
    for fila, valor in zip(semana, observados):
        print(fila["bloque"], "Sin observación" if valor is None else f"{valor:g}%")
    for nombre, orden in ordenes.items():
        resultado = evaluar_prioridad(orden, muestreos, 2)
        if resultado is None:
            print(nombre, "semana incompleta, sin comparación")
            continue
        aciertos, omitidos = resultado
        mae = ""
        if nombre != "Agenda":
            predichos = [float(f[metodos[nombre]]) for f in semana]
            mae = f"   MAE {errores(observados, predichos)[0]:.2f} pp"
        puestos = " ".join(f["bloque"] for f in orden[:2])
        print(f"{nombre}   {puestos}   aciertos {aciertos}/2   cruces omitidos {omitidos}{mae}")

    print("B2 · siete semanas · incidencia en %")
    serie = [f for f in estimaciones if f["bloque"] == "B2"]
    reales = [observar_semana(f, muestreos) for f in serie]
    for fila, valor in zip(serie, reales):
        print(fila["lunes"], " V1", fila["v1_pct"], " V2", fila["v2_pct"],
              " observada", "Sin observación" if valor is None else valor)
    pares = [(f, y) for f, y in zip(serie, reales) if y is not None]
    print(f"Cobertura de B2   {len(pares)}/{len(serie)} semanas observadas")
    if not pares:
        print("Sin observaciones para calcular el error.")
        return
    for nombre in ("V1", "V2"):
        mae = mean(abs(y - float(f[metodos[nombre]])) for f, y in pares)
        print(f"{nombre}   MAE de B2 {mae:.2f} pp")


# Alternativa didáctica de clasificación, independiente del piloto.
def etiqueta(corte, visitas) -> Optional[int]:
    """Usa la primera visita válida del mismo grupo en (t, t + 7 días]."""
    inicio = datetime.fromisoformat(corte["corte_utc"])
    fin = inicio + timedelta(days=7)
    umbral = float(corte["umbral_pct"])
    if not 0 <= umbral <= 100:
        raise ValueError("El umbral de incidencia debe estar entre 0 y 100.")

    candidatas = []
    for visita in visitas:
        if any(visita[k] != corte[k] for k in ("finca", "bloque", "problema")):
            continue
        if visita["anulada"] not in ("0", "1"):
            raise ValueError("Se espera 0 o 1 en la columna anulada.")
        fecha = datetime.fromisoformat(visita["visita_utc"])
        if visita["anulada"] == "0" and inicio < fecha <= fin:
            candidatas.append(visita)
    if not candidatas:
        return None

    primera = min(candidatas, key=orden_visita)
    return int(incidencia(primera) >= umbral)


class Matriz(NamedTuple):
    vp: int
    fp: int
    vn: int
    fn: int

    def metricas(self):
        return {
            "precisión": dividir(self.vp, self.vp + self.fp),
            "sensibilidad": dividir(self.vp, self.vp + self.fn),
            "exactitud": dividir(self.vp + self.vn, sum(self)),
            "F1": dividir(2 * self.vp, 2 * self.vp + self.fp + self.fn),
        }


def clasificar(pares, limite):
    if not 0 <= limite <= 1:
        raise ValueError("El corte de puntuación debe estar entre 0 y 1.")
    vp = fp = vn = fn = 0
    for p, y in pares:
        if not 0 <= p <= 1 or y not in (0, 1, None):
            raise ValueError("Se requiere p entre 0 y 1 e y binaria o desconocida.")
        if y is None:
            continue
        if p >= limite:
            if y == 1:
                vp += 1
            else:
                fp += 1
        elif y == 1:
            fn += 1
        else:
            vn += 1
    return Matriz(vp, fp, vn, fn)


def porcentaje(valor):
    return "indefinido" if valor is None else f"{valor:.2%}"


def main():
    print("Cosecha ficticia · h = 1 semana · kg")
    resultados = evaluar_cosecha(leer("cosecha.csv"))
    print("Semana   Media   Recta   Observado")
    for r in resultados:
        print(f"{r.semana:6} {r.media:7.2f} {r.recta:7.2f} {r.observado:11.2f}")
    observados = [r.observado for r in resultados]
    for nombre, predichos in (("Media", [r.media for r in resultados]),
                              ("Recta", [r.recta for r in resultados])):
        mae, wape = errores(observados, predichos)
        print(f"{nombre}   MAE {mae:.2f} kg   WAPE {porcentaje(wape)}")

    mostrar_piloto()
    print("\nClasificación alternativa fuera del piloto · puntuaciones inventadas · sin clasificador entrenado")
    visitas = leer("visitas.csv")
    pares = []
    for corte in leer("cortes.csv"):
        p = float(corte["p"])
        y = etiqueta(corte, visitas)
        pares.append((p, y))
        print(f"Caso {corte['caso']}   p = {p:.2f}   y = {y if y is not None else 'desconocida'}")
    conocidos = sum(y is not None for _, y in pares)
    print(f"Etiquetas disponibles   {conocidos}/{len(pares)}")
    for limite in (0.60, 0.40):
        m = clasificar(pares, limite)
        print(f"p ≥ {limite:.2f}   VP {m.vp}   FP {m.fp}   VN {m.vn}   FN {m.fn}")
        print("   ".join(f"{k} {porcentaje(v)}" for k, v in m.metricas().items()))


if __name__ == "__main__":
    main()
