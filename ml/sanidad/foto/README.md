# Sanidad AI · Enfermedad por foto

En **Plagas y enfermedades → Monitoreo → Revisar foto de hoja** se elige una
foto y el navegador indica si se parece a una hoja sana, a Cordana o a
Sigatoka. Es un prototipo. No hay fotos de Colombia en el entrenamiento, así
que su acierto en fincas colombianas es desconocido.

## Resultado

**El modelo acierta el 96 % con fotos de los mismos lugares y entre el 69 % y
el 75 % con fotos de otro país.** La segunda cifra se parece más a lo que
pasaría al llevarlo a una finca nueva.

| Método | Fotos mezcladas | Entrena Bangladesh, prueba Perú | Entrena Perú, prueba Bangladesh |
| --- | ---: | ---: | ---: |
| Responder siempre lo más común | 48 % | 42 % | 65 % |
| Solo colores | 69 % | 35 % | 72 % |
| Red grande, solo el borde de la foto | 79 % | 53 % | 46 % |
| MobileNetV3 pequeña | 94 % | 71 % | 64 % |
| **MobileNetV3 grande, la publicada** | **96 %** | **75 %** | **69 %** |

La columna «Fotos mezcladas» promedia 10 semillas con validación cruzada de
cinco partes. Las otras dos son una sola prueba con todas las fotos.

En Bangladesh dos de cada tres fotos son de Sigatoka, y por eso las referencias
simples salen altas en la última columna. Si cada categoría pesa igual, la red
grande acierta el 77 % en Perú y el 80 % en Bangladesh, y la de colores el 35 % y
el 60 %.

- **Sigatoka es lo que más falla.** En el otro país reconoció el 69 % (Perú) y el
  56 % (Bangladesh). La mayoría de las demás hojas las llamó Cordana.
- **El fondo ayuda más de lo debido.** Con el centro tapado aún acierta el 79 %
  de las fotos mezcladas. En el borde también hay hoja, pero parte de la ventaja
  viene de la cámara y el lugar.
- **Una respuesta segura también falla.** La ventana solo sugiere un nombre
  desde el 90 % de seguridad. Con ese mínimo respondió en el 32 % y el 61 % de
  las fotos del otro país, y acertó el 93 % y el 81 %.
- **No reconoce lo que no conoce.** Ante 172 hojas con Pestalotiopsis dio con
  seguridad un nombre equivocado en el 37 %. Tampoco comprueba que la foto sea
  de una hoja: a una vista aérea de una finca la llamó Cordana con 90 %.

## Fotos

| Colección | Archivos | Usadas | Sana | Cordana | Sigatoka | Licencia |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| [BananaLSD](https://data.mendeley.com/datasets/9tb7k297ff/1), Bangladesh, 2021 | 937 | 725 | 90 | 162 | 473 | CC BY 4.0 |
| [Banana Leaf Image Dataset](https://data.mendeley.com/datasets/hzttvh774g/3), San Martín, Perú | 2.354 | 2.354 | 544 | 815 | 995 | CC BY 4.0 |

- BananaLSD tiene 39 grupos de archivos idénticos, uno con dos etiquetas. Sin
  ellos quedan 897 fotos: las 725 de la tabla y 172 de Pestalotiopsis. Esta
  clase no existe en la colección de Perú, así que solo sirve como prueba de
  enfermedad desconocida.
- **La carpeta «original» de BananaLSD contiene copias giradas, volteadas y
  desplazadas.** Las 162 fotos de Cordana vienen de unas 32 hojas. Las fotos
  parecidas se agrupan y nunca se reparten entre entrenamiento y prueba. En una
  primera versión solo con Bangladesh y cuatro categorías, el acierto pasó del
  96 % al 94 % al agruparlas.
- Ninguna colección dice si la Sigatoka es negra o amarilla. Por eso la ventana
  dice «Sigatoka». Las etiquetas no se revisaron con un agrónomo.

La foto de `frontend/tests/fixtures` es de BananaLSD (CC BY 4.0). Se le quitaron los
metadatos de la cámara y la ubicación.

## Cómo funciona

Una MobileNetV3 ya entrenada con ImageNet resume cada foto en 960 números y una
regresión logística elige la categoría. Ambas van en un archivo ONNX de 12 MB.
También se reajustó la red pequeña completa con una semilla: acertó el 73 % en
Perú y el 44 % en Bangladesh, sin mejora clara, así que se dejó fuera.

La red grande se eligió por sus resultados entre países y el mínimo de 90 % se
fijó mirando esas mismas pruebas. Las cifras pueden ser algo optimistas.

El navegador descarga el modelo y su motor (15 MB, unos 4 MB comprimidos) la
primera vez que se elige una foto. La foto no sale del dispositivo. En 53 fotos,
el navegador y Python eligieron siempre la misma categoría.

## Antes de usarlo en una finca

1. Reunir fotos de fincas colombianas, de banano y de plátano, con el nombre
   confirmado por un agrónomo y la finca de origen.
2. Incluir lo que se confunde en campo: Sigatoka amarilla y negra, Cordana,
   daño por insectos, falta de nutrientes y quemadura de sol.
3. Reservar fincas completas para la prueba y repetir esta tabla.

Las inspecciones de AgroCore ya guardan la foto, el problema y la revisión.
[`GET /api/v1/labeled-inspection-photos`](../../../docs/pest-disease-management.md#colección-de-fotos-revisadas-para-entrenamiento)
lista las fotos de visitas confirmadas o descartadas con su finca, bloque y
problema, para formar la colección y medir más adelante severidad y plagas.

## Reproducción

Con `ml/sanidad/foto/requirements.txt` en un entorno virtual y las dos
colecciones descargadas:

```sh
python -B ml/sanidad/foto/experiment.py --bananalsd RUTA/OriginalSet --peru RUTA
(cd ml/sanidad/foto && python -B -m unittest -v)
cd frontend
npm install
npm test
npm run test:e2e -- tests/leaf-photo.spec.ts
```

El primer comando escribe el modelo en `frontend/public/models`, el resumen en
`frontend/src/lib/leafDisease.json` y el detalle en `build/sanidad-foto`.
