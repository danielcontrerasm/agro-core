# Modelo 6 · Enfermedad foliar por foto

| Ficha | |
| --- | --- |
| Módulo | Plagas y enfermedades → Monitoreo → **Revisar foto de hoja** |
| Predice | A cuál de tres categorías se parece la hoja: sana, Cordana o Sigatoka |
| Tipo | Clasificación de imágenes con aprendizaje por transferencia |
| Datos | **Fotos reales** de Bangladesh y Perú. Ninguna de Colombia |
| Estado | Prototipo utilizable en el navegador. No diagnostica |
| Código | [foto/experiment.py](../../../ml/sanidad/foto/experiment.py), [leafDisease.ts](../../../frontend/src/lib/leafDisease.ts) |

## Para qué sirve

Da una primera orientación sobre una mancha foliar y recuerda registrar la inspección para
que la confirme un agrónomo. La foto no sale del dispositivo.

## Cómo funciona

1. La foto se reduce a 224 × 224 píxeles.
2. **MobileNetV3 grande**, una red convolucional ya entrenada con ImageNet, la resume en 960
   números (*embedding*) que describen bordes, texturas y formas.
3. Una **regresión logística** convierte esos números en tres porcentajes que suman 100 %.
4. Si el mayor alcanza el **90 %**, sugiere ese nombre. Si no, responde «Sin sugerencia clara».

El archivo [ONNX](../../../frontend/public/models/leaf-disease.onnx) pesa 12 MB. En 53
fotos, el navegador y Python eligieron siempre la misma categoría.

## Cómo se entrenó

| Colección | Usadas | Sana | Cordana | Sigatoka |
| --- | ---: | ---: | ---: | ---: |
| BananaLSD, Bangladesh | 725 | 90 | 162 | 473 |
| Banana Leaf Image Dataset, Perú | 2.354 | 544 | 815 | 995 |
| Total | 3.079 | 634 | 977 | 1.468 |

- La red quedó congelada. Solo se entrenó la capa final: 960 × 3 pesos + 3 sesgos = 2.883
  parámetros.
- Las clases pesan de forma inversa a su cantidad, para que Sigatoka no domine.
- BananaLSD trae copias giradas de la misma hoja. Las fotos parecidas se agrupan y nunca se
  reparten entre entrenamiento y prueba. En una primera versión, hacerlo bajó el acierto del
  96 % al 94 %: esa diferencia era un acierto falso.
- Se midió con validación cruzada de cinco partes y 10 semillas, y entrenando en un país para
  probar en el otro.

## Métricas

Exactitud (porcentaje de fotos acertadas):

| Método | Fotos mezcladas | Bangladesh → Perú | Perú → Bangladesh |
| --- | ---: | ---: | ---: |
| Responder siempre lo más común | 48 % | 42 % | 65 % |
| Solo colores | 69 % | 35 % | 72 % |
| Red grande, solo el borde de la foto | 79 % | 53 % | 46 % |
| MobileNetV3 pequeña | 94 % | 71 % | 64 % |
| **MobileNetV3 grande, la publicada** | **96 %** | **75 %** | **69 %** |

| Otra medida | En Perú | En Bangladesh |
| --- | ---: | ---: |
| Exactitud si cada clase pesa igual | 77 % | 80 % |
| Sensibilidad en Sigatoka | 69 % | 56 % |
| Fotos con respuesta al exigir 90 % | 32 % | 61 % |
| Exactitud cuando respondió | 93 % | 81 % |

La cifra que más se acerca a una finca nueva es **69–75 %**, no 96 %. La versión publicada
se entrenó con los dos países, así que esas cifras describen el método y no una prueba en
Colombia, que no existe.

Tres señales de alerta:

- Acierta el 79 % viendo solo el borde de la foto. Parte de lo aprendido es la cámara y el
  lugar.
- Ante 172 hojas con Pestalotiopsis, que no conoce, dio un nombre equivocado con seguridad en
  el 37 %.
- «90 %» no significa 90 % de probabilidad de enfermedad. La calibración no se ha medido.

## Qué aporta a la aplicación

- Una sugerencia visual inmediata y privada.
- **No crea alertas, no se guarda y no llena la inspección.** El resultado desaparece al
  cerrar la ventana.

## Límites y siguiente paso

No distingue Sigatoka negra de amarilla, ni reconoce plagas, deficiencias o quemaduras.
Reentrenar con las mismas fotos no lo arregla. **Hacen falta fotos colombianas confirmadas por
un agrónomo**, con finca de origen. Las inspecciones revisadas ya se pueden listar con
[`GET /api/v1/labeled-inspection-photos`](../../pest-disease-management.md#colección-de-fotos-revisadas-para-entrenamiento).

Detalle técnico: [ml/sanidad/foto](../../../ml/sanidad/foto/README.md) · [Informe general](../informe-modelos-ia.md)
