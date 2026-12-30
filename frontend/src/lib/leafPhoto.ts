export const photoSize = 224;

export type Suggestion = { ranking: { index: number; probability: number }[]; clear: boolean };

/** Orders the classes and withholds the suggestion when the model is unsure. */
export function readSuggestion(probabilities: number[], minimum: number): Suggestion {
  const ranking = probabilities.map((probability, index) => ({ index, probability }))
    .sort((left, right) => right.probability - left.probability);
  return { ranking, clear: ranking[0].probability >= minimum };
}

/** RGB values from 0 to 255. The photo is squeezed to a square, like the training photos. */
export async function photoTensor(photo: Blob): Promise<Float32Array> {
  const bitmap = await createImageBitmap(photo);
  try {
    let source: ImageBitmap | HTMLCanvasElement = bitmap;
    let { width, height } = bitmap;
    // Halving first avoids the jagged result of one large reduction.
    do {
      width = Math.max(photoSize, Math.ceil(width / 2));
      height = Math.max(photoSize, Math.ceil(height / 2));
      const canvas: HTMLCanvasElement = document.createElement('canvas');
      canvas.width = width; canvas.height = height;
      const context = canvas.getContext('2d');
      if (!context) throw new Error('No se pudo preparar la foto.');
      context.imageSmoothingQuality = 'high';
      context.drawImage(source, 0, 0, width, height);
      source = canvas;
    } while (width > photoSize || height > photoSize);
    const pixels = source.getContext('2d')!.getImageData(0, 0, photoSize, photoSize).data;
    const values = new Float32Array(photoSize * photoSize * 3);
    for (let pixel = 0; pixel < photoSize * photoSize; pixel++) {
      for (let channel = 0; channel < 3; channel++) values[pixel * 3 + channel] = pixels[pixel * 4 + channel];
    }
    return values;
  } finally { bitmap.close(); }
}
