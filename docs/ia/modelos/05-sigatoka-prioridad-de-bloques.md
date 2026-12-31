# Modelo 5 · Prioridad de bloques por Sigatoka negra

| Ficha | |
| --- | --- |
| Módulo | Plagas y enfermedades → Monitoreo → **Probar Sanidad AI** |
| Predice | Incidencia (% de plantas afectadas) que mostrará cada bloque en la próxima visita |
| Tipo | Regresión con CatBoost, seguida de una regla de orden |
| Datos | **Sintéticos.** 20 fincas por cultivo, 5 bloques y 156 semanas |
| Estado | Simulador. No diagnostica ni cambia la agenda |
| Código | [sigatoka.py](../../../ml/sanidad/sigatoka.py), [experiment.py](../../../ml/sanidad/experiment.py), [sigatokaSimulation.ts](../../../frontend/src/lib/sigatokaSimulation.ts) |

## Para qué sirve

Si el equipo solo puede adelantar dos visitas esta semana, sugiere qué bloques revisar
primero.

## Cómo funciona

1. Estima la incidencia de la semana siguiente en cada bloque.
2. Resta el umbral del bloque. Ese margen define el orden, de mayor a menor.
3. Clasifica el resultado:

| Estado | Condición |
| --- | --- |
| Alcanza el umbral | El margen es positivo y supera el error medio de la prueba |
| Cerca del umbral | El margen es menor que el error medio, unos 3,7 a 3,8 pp |
| Por debajo | El margen es negativo y supera el error medio |
| Sin estimación | Faltan cuatro visitas en seis semanas o la última tiene más de dos semanas |

**Ejemplo.** Con una estimación de 22 % y un umbral de 15 %, el margen es +7 pp y el bloque
aparece como «Alcanza el umbral».

| Versión | Entradas |
| --- | --- |
| V1 (11) | Cuatro últimas incidencias, plantas inspeccionadas en cada una, cambio reciente, semanas desde la última visita y semanas cubiertas |
| V2 (17) | Las de V1, más lluvia, temperatura y humedad de los últimos 7 y 28 días |

Si falta clima, usa V1 y lo indica. La ventana añade el **intervalo de Wilson del 95 %** de
la muestra: 6 plantas afectadas de 50 son un 12 % observado, pero la incidencia real podría
estar entre el 6 % y el 24 %.

## Cómo se entrenó

- Fincas 01–16 para entrenar y 17–20 para probar. Entrena hasta la semana del 23 de
  diciembre de 2024 y prueba en las 52 siguientes.
- 80 árboles, profundidad 4 y tasa 0,07, fijados antes de ver resultados.
- 10 semillas (2026 a 2035) para que la conclusión no dependa de un sorteo favorable.
- Un escenario de control en el que el clima **no** influye. Si V2 ganara también ahí, su
  ventaja sería falsa.

## Métricas

MAE en puntos porcentuales, media de 10 semillas:

| Método | Banano, clima influye | Plátano, clima influye | Banano, control | Plátano, control |
| --- | ---: | ---: | ---: | ---: |
| Repetir la última visita | 4,45 | 4,53 | 4,46 | 4,49 |
| Promedio de cuatro visitas | 4,00 | 4,07 | 3,83 | 3,89 |
| **Regresión lineal con clima** | **3,74** | **3,82** | 3,69 | 3,75 |
| CatBoost V1 | 3,84 | 3,90 | 3,69 | 3,75 |
| CatBoost V2 | 3,75 | 3,82 | 3,69 | 3,76 |

Cruces del umbral encontrados con dos visitas por semana, cuando el clima influye:

| Orden de visita | Banano, de 695 posibles | Plátano, de 707 posibles |
| --- | ---: | ---: |
| Agenda por fecha | 311 (45 %) | 313 (44 %) |
| Repetir la última visita | 437 (63 %) | 444 (63 %) |
| Regresión lineal con clima | 452 (65 %) | 457 (65 %) |
| CatBoost V2 | 465 (67 %) | 464 (66 %) |

- **CatBoost no mejora el error de una regresión lineal.** La opción simple basta aquí.
- El salto viene de ordenar por margen. Hasta repetir la última visita encuentra muchos
  más cruces que la agenda.
- El clima reduce el error menos de 0,1 pp, y nada en el control, como debía ocurrir.

## Qué aporta a la aplicación

- Un mapa y una lista de prioridades sobre fincas ficticias.
- **No crea alertas ni recomendaciones.** Las alertas sanitarias reales comparan la
  incidencia ya observada con el umbral del plan.

## Límites y siguiente paso

Las curvas de la enfermedad son supuestos sin validación agronómica. Antes de un piloto, un
agrónomo debe confirmar que la incidencia distingue bloques, y hacen falta visitas
semanales con propósito del muestreo y versión del protocolo. Lo más barato de llevar a
producción es ordenar los bloques por **última incidencia menos umbral**, sin entrenar.

Detalle técnico: [ml/sanidad](../../../ml/sanidad/README.md) ·
[Diseño del piloto](../sanidad-ai-sigatoka-negra.md) · [Informe general](../informe-modelos-ia.md)
