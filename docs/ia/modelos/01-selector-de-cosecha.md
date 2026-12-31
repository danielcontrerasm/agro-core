# Modelo 1 · Selector de pronóstico de cosecha

| Ficha | |
| --- | --- |
| Módulo | Cosecha y producción → Harvest AI · Proyección semanal |
| Predice | Cantidad cosechada en toda la finca en cada una de las próximas siete semanas |
| Tipo | Pronóstico de series temporales con selección automática de método |
| Datos | Registros reales de la finca conectada |
| Estado | **Operativo.** Es el único pronóstico que usa y guarda datos de la finca |
| Código | [HarvestForecaster.java](../../../src/main/java/com/yourco/agro/monitoring/HarvestForecaster.java), versión `selector-1` |

## Para qué sirve

Ayuda a preparar cuadrillas, cajas y transporte con una cifra semanal por cultivo
(banano o plátano) y por unidad (kg, cajas, racimos y otras). No convierte unidades,
no incluye rechazo y no separa por bloque.

## Cómo funciona

1. Suma los cortes de cada semana, de lunes a domingo, hasta 104 semanas cerradas.
2. Toma las semanas consecutivas más recientes. Una semana sin registros corta la
   serie. Un cero registrado sí cuenta como dato.
3. Con menos de cuatro semanas consecutivas no pronostica.
4. Para cada plazo de 1 a 7 semanas prueba cuatro métodos sobre el pasado y usa el de
   menor error.

| Método | Cálculo | Requisito |
| --- | --- | --- |
| Promedio móvil | Media de las últimas cuatro semanas | 4 semanas. Es el valor por defecto |
| Última semana | Repite el último total | Historial para validar |
| Promedio estacional | Media de cinco semanas centradas 52 semanas antes del objetivo | 62 semanas |
| KNN | Busca los tres tramos de cuatro semanas más parecidos y promedia lo que vino después | 8 tramos con resultado conocido al empezar la validación |

**Ejemplo.** Con semanas de 40, 80, 120 y 160 kg, el promedio móvil da
(40 + 80 + 120 + 160) / 4 = **100 kg**. Faltan semanas para comparar métodos, así que
el panel repite 100 kg en los siete plazos y muestra «Sin validación histórica».

## Cómo se entrena

No aprende pesos ni guarda un modelo entrenado. Cada consulta repite la selección con
el historial disponible, y por eso incorpora los registros nuevos sin reentrenar.

La validación es retrospectiva (*backtesting*). Se sitúa en semanas pasadas, pronostica
solo con lo conocido entonces y compara con lo que ocurrió. Usa entre 8 y 50 semanas
comunes a todos los métodos. El primer plazo se valida desde 12 semanas de historial y
el séptimo desde 18.

## Métricas

En la finca, el panel muestra el **MAE** de cada plazo en la unidad elegida y las semanas
usadas. Ese error suele ser optimista, porque es el mismo con el que se eligió el método.

Como prueba externa se ejecutó sobre la muestra pública S1 (nueve fincas de banano del
Magdalena, 468 objetivos de 2018, a siete semanas):

| Método | MAE, escala alterada | WAPE |
| --- | ---: | ---: |
| Media de cuatro semanas | 5,8522 | 14,55 % |
| **Selector de AgroCore** | **4,1566** | **10,33 %** |
| Promedio estacional solo | 3,5883 | 8,92 % |
| CatBoost | 3,3260 | 8,27 % |

El selector reduce un 29 % el error de la media simple. El promedio estacional solo le
gana en esta muestra, pero exige más de un año de historial. El selector también opera
con cuatro semanas.

## Qué aporta a la aplicación

- Siete barras con la cantidad semanal, el método y el error histórico.
- Un registro permanente. Una [tarea programada](../../../src/main/java/com/yourco/agro/monitoring/HarvestForecastJob.java)
  guarda el pronóstico a las 02:30, de martes a domingo, en `harvest_forecast`, sin
  corregirlo después. Permitirá medir el error real.
- **No genera alertas ni recomendaciones** en el centro de IA.

## Límites y siguiente paso

- No conoce el clima, la edad de los racimos, el área ni las labores.
- Una semana con la carga incompleta cuenta como completa.
- Los pronósticos guardados todavía no se comparan con la cosecha real en ninguna
  pantalla. **Ese es el siguiente paso**, porque da el error verdadero por finca sin
  entrenar nada.

Detalle técnico: [Harvest AI](../harvest-ai.md) · [Comparación en S1](03-experimento-s1-magdalena.md) ·
[Informe general](../informe-modelos-ia.md)
