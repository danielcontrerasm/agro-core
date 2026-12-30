import * as ort from 'onnxruntime-web/wasm';
import wasmUrl from 'onnxruntime-web/ort-wasm-simd-threaded.wasm?url';
import { photoTensor, photoSize } from './leafPhoto';

let session: Promise<ort.InferenceSession> | null = null;

function loadModel() {
  ort.env.wasm.wasmPaths = { wasm: wasmUrl };
  ort.env.wasm.numThreads = 1;
  session ??= fetch(`${import.meta.env.BASE_URL}models/leaf-disease.onnx`).then(async response => {
    if (!response.ok) throw new Error('No se pudo descargar el modelo.');
    return ort.InferenceSession.create(await response.arrayBuffer());
  }).catch(failure => { session = null; throw failure; });
  return session;
}

/** Runs in the browser. The photo is never uploaded. */
export async function classifyLeaf(photo: Blob): Promise<number[]> {
  const [model, values] = await Promise.all([loadModel(), photoTensor(photo)]);
  const output = await model.run({ [model.inputNames[0]]: new ort.Tensor('float32', values, [1, photoSize, photoSize, 3]) });
  return Array.from(output[model.outputNames[0]].data as Float32Array);
}
