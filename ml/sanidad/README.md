# Sanidad AI · Simulador de Sigatoka negra

En **Plagas y enfermedades → Monitoreo → Probar Sanidad AI** se ordenan cinco
bloques ficticios según su incidencia estimada para la semana siguiente. Todo
es sintético. Las curvas de la enfermedad son supuestos del generador, sin
validación agronómica, y las cifras no predicen el resultado en una finca real.

## Resultado

**CatBoost no supera a una regresión lineal en este escenario.** El error
medio de ambos coincide hasta la centésima o casi. Añadir clima reduce el error
menos de 0,1 puntos porcentuales (pp) cuando el generador hace que el clima
influya, y nada cuando no influye.

Error absoluto medio en pp, media de 10 semillas:

| Método | Banano, clima influye | Plátano, clima influye | Banano, clima no influye | Plátano, clima no influye |
| --- | ---: | ---: | ---: | ---: |
| Repetir la última visita | 4,45 | 4,53 | 4,46 | 4,49 |
| Promedio de cuatro visitas | 4,00 | 4,07 | 3,83 | 3,89 |
| Regresión lineal, historial | 3,83 | 3,90 | 3,69 | 3,75 |
| Regresión lineal, historial y clima | 3,74 | 3,82 | 3,69 | 3,75 |
| CatBoost V1, historial | 3,84 | 3,90 | 3,69 | 3,75 |
| CatBoost V2, historial y clima | 3,75 | 3,82 | 3,69 | 3,76 |
| Semillas en las que V2 mejora a V1 | 10 de 10 | 10 de 10 | 6 de 10 | 4 de 10 |

Bloques que alcanzaron el umbral y quedaron entre las dos primeras visitas de
la semana, sumando las 10 semillas:

| Orden | Banano, clima influye | Plátano, clima influye | Banano, clima no influye | Plátano, clima no influye |
| --- | ---: | ---: | ---: | ---: |
| Agenda por fecha | 311 | 313 | 252 | 267 |
| Repetir la última visita | 437 | 444 | 390 | 412 |
| Promedio de cuatro visitas | 455 | 456 | 410 | 428 |
| Regresión lineal, historial y clima | 452 | 457 | 397 | 419 |
| CatBoost V2 | 465 | 464 | 404 | 430 |
| Máximo posible con dos cupos | 695 | 707 | 628 | 645 |

Ordenar por margen encuentra más cruces que la agenda con cualquiera de los
métodos. La mayor parte de esa mejora ya se obtiene con el promedio de cuatro
visitas. En la agenda simulada casi todos los bloques vencen a la vez y decide
el código del bloque, así que representa una referencia débil.

## Cómo se generan los datos

- Por cultivo hay 20 fincas con cinco bloques y 156 semanas, de 2023 a 2025.
  Las fincas 01 a 16 ajustan los modelos y las 17 a 20 se reservan.
- La incidencia real de cada bloque vuelve poco a poco a su nivel habitual, con
  ruido, brotes ocasionales y una reducción después de alcanzar el umbral.
  Cada visita cuenta plantas afectadas en una muestra de 30, 40, 50 o 60.
- Falta el 8 % de las visitas y el 3 % de las semanas de clima. El umbral de
  cada bloque puede cambiar una vez.
- En **El clima influye**, la lluvia y la humedad de tres a cinco semanas antes
  modifican la incidencia. En **El clima no influye** se usan los mismos sorteos
  sin ese efecto. Este segundo escenario comprueba que V2 no gana por azar.

## Cómo se comparan los modelos

- Los modelos se ajustan con visitas hasta el 23 de diciembre de 2024 (semana
  que empieza ese lunes) y se evalúan con las 52 semanas siguientes en las
  fincas reservadas. Cada estimación solo usa lo conocido el domingo anterior.
- V1 y V2 usan las mismas filas, 80 árboles, profundidad 4 y tasa 0,07. Esos
  valores se fijaron antes de ver los resultados y no se ajustaron después.
- La semilla de la demostración, 2026, también se fijó antes. Las tablas
  promedian las semillas 2026 a 2035.
- Los cruces se cuentan solo en semanas con los cinco bloques visitados y
  estimados.

## Diferencias con el diseño

| Diseño | Simulador | Motivo |
| --- | --- | --- |
| Cuatro semanas consecutivas | Cuatro visitas en las últimas seis semanas, la última de dos semanas como máximo | Una visita perdida no deja al bloque sin estimación. |
| Compara agenda y última incidencia | Añade promedio de cuatro visitas y regresión lineal | Permite saber si CatBoost hace falta. |
| Un escenario | Escenario de control sin efecto del clima y 10 semillas | Evita que V2 gane por construcción o por una semilla favorable. |
| Muestra el tamaño de la muestra | Añade el intervalo de Wilson del 95 % y el estado «Cerca del umbral» | Una muestra de 50 plantas deja varios puntos de duda. |
| Un valor fuera de 0 a 100 requiere revisión | El valor se limita a 0 o 100 | En la demostración no hay quien lo revise. |

El navegador recibe las estimaciones ya calculadas para las fincas reservadas.
No ejecuta los árboles, porque el usuario no puede cambiar las entradas.

«Cerca del umbral» usa el error medio de la prueba, que en una finca real
tendría que salir de un periodo anterior.

## Antes de usarlo en una finca

Un agrónomo debe confirmar si la incidencia distingue bloques en banano
comercial. Si casi todas las plantas tienen algún síntoma, la severidad o el
estado de evolución pueden servir más. También faltan visitas reales con
propósito del muestreo y versión del protocolo.

## Reproducción

Con las versiones de `ml/sanidad/requirements.txt` instaladas en un entorno
virtual, desde la raíz del proyecto:

```sh
python -B ml/sanidad/experiment.py
python -B -m unittest discover -s ml/sanidad -v
cd frontend
npm test
npm run test:e2e -- tests/sigatoka-simulation.spec.ts
```

El primer comando escribe `build/sanidad-synthetic/metrics.json`, con el
resultado de cada semilla, y `frontend/src/lib/sigatokaSynthetic.json`. Nunca
uses este proceso con datos privados de fincas, porque el archivo se publica
con la aplicación.
