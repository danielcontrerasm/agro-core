import { useEffect, useRef, useState } from 'react';
import type { ChangeEvent } from 'react';
import { number } from '../lib/domain';
import summary from '../lib/leafDisease.json';
import { readSuggestion } from '../lib/leafPhoto';
import type { Suggestion } from '../lib/leafPhoto';
import { preparePhoto } from '../lib/photos';
import { Modal } from './ui';
import './leaf-photo.css';

const names: Record<string, string> = { healthy: 'Hoja sana', cordana: 'Cordana', sigatoka: 'Sigatoka' };
const methods: { key: keyof typeof summary.methods; name: string }[] = [
  { key: 'majority', name: 'Responder siempre lo más común' },
  { key: 'color', name: 'Solo colores' },
  { key: 'border', name: 'Red grande, solo el borde de la foto' },
  { key: 'small', name: 'MobileNetV3 pequeña' },
  { key: 'large', name: 'MobileNetV3 grande (la que usa esta ventana)' },
];
const percent = (value: number) => `${number(value * 100, 0)}\u00a0%`;
class PhotoError extends Error {}
type Review = { url: string; name: string; suggestion?: Suggestion; error?: string };

export default function LeafPhotoDialog({ onClose }: { onClose: () => void }) {
  const [review, setReview] = useState<Review | null>(null);
  const latest = useRef(0);
  const url = review?.url;
  useEffect(() => () => { if (url) URL.revokeObjectURL(url); }, [url]);
  useEffect(() => () => { latest.current = -1; }, []);

  async function choose(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;
    const turn = ++latest.current;
    const next: Review = { url: URL.createObjectURL(file), name: file.name };
    setReview(next);
    let result: Partial<Review>;
    try {
      const photo = await preparePhoto(file).catch(failure => { throw new PhotoError(failure.message); });
      const { classifyLeaf } = await import('../lib/leafDisease');
      result = { suggestion: readSuggestion(await classifyLeaf(photo), summary.minimum) };
    } catch (failure) {
      result = { error: failure instanceof PhotoError ? failure.message : 'No se pudo revisar la foto. Comprueba la conexión y vuelve a elegirla.' };
    }
    if (latest.current === turn) setReview({ ...next, ...result });
  }

  return <Modal wide className="leaf-photo" title="Sanidad AI · Foto de hoja" onClose={onClose}>
    <p>Prototipo entrenado con fotos de Bangladesh y Perú, sin fotos de Colombia. Sugiere a qué se parecen los síntomas y no diagnostica. La foto se revisa en este dispositivo y no se guarda ni se envía.</p>
    <label className="leaf-photo-input">Foto de una hoja de banano o plátano
      <input type="file" accept="image/jpeg,image/png" onChange={choose} />
    </label>
    <p>Acércate hasta que la hoja llene la foto, con buena luz y enfocada.</p>
    {review && <div className="leaf-photo-review">
      <img src={review.url} alt={`Foto elegida: ${review.name}`} />
      <div aria-live="polite">
        {review.error ? <p className="leaf-photo-error" role="alert">{review.error}</p>
          : review.suggestion ? <Result suggestion={review.suggestion} /> : <p role="status">Revisando la foto…</p>}
      </div>
    </div>}
    <Validation />
  </Modal>;
}

function Result({ suggestion }: { suggestion: Suggestion }) {
  const best = names[summary.classes[suggestion.ranking[0].index]];
  return <>
    <h3>{suggestion.clear ? best === names.healthy ? 'Sin síntomas parecidos a Cordana o Sigatoka' : `Síntomas parecidos a ${best}` : 'Sin sugerencia clara'}</h3>
    {!suggestion.clear && <p>El modelo no alcanza la seguridad mínima de {percent(summary.minimum)}. Toma otra foto o pide la revisión del agrónomo.</p>}
    <ul className="leaf-photo-scores" aria-label="Parecido con cada categoría">
      {suggestion.ranking.map(({ index, probability }) => <li key={index}>
        <span>{names[summary.classes[index]]}</span><i aria-hidden="true"><b style={{ width: `${probability * 100}%` }} /></i><strong>{probability > 0.99 ? '>\u00a099\u00a0%' : percent(probability)}</strong>
      </li>)}
    </ul>
    <p>Estos porcentajes comparan solo tres categorías y no son la probabilidad de tener la enfermedad. Otra enfermedad, una plaga o una foto que no sea de una hoja también pueden recibir uno de estos nombres.</p>
    <p>Para dejar constancia, registra una inspección, adjunta la foto y espera la confirmación del agrónomo.</p>
  </>;
}

function Validation() {
  const { toPeru, toBangladesh } = summary.confident;
  return <details className="leaf-photo-validation">
    <summary tabIndex={0}>¿Cuánto acierta en otro país?</summary>
    <p>La prueba más parecida a usarlo en Colombia es entrenar con un país y revisar fotos del otro. La columna «Fotos mezcladas» es más fácil, porque el modelo ya conoce fotos tomadas en los mismos lugares.</p>
    <div className="table-wrap" tabIndex={0} role="region" aria-label="Aciertos por método">
      <table aria-label="Comparación de métodos">
        <thead><tr><th scope="col">Método</th><th scope="col">Fotos mezcladas</th><th scope="col">De Bangladesh a Perú</th><th scope="col">De Perú a Bangladesh</th></tr></thead>
        <tbody>{methods.map(({ key, name }) => <tr key={key}>
          <th scope="row">{name}</th><td>{percent(summary.methods[key].mixed)}</td><td>{percent(summary.methods[key].toPeru)}</td><td>{percent(summary.methods[key].toBangladesh)}</td>
        </tr>)}</tbody>
      </table>
    </div>
    <p>En el otro país reconoció {percent(summary.sigatokaRecall.toPeru)} de las hojas con Sigatoka en Perú y {percent(summary.sigatokaRecall.toBangladesh)} en Bangladesh. La mayoría de las demás las confundió con Cordana.</p>
    <p>Con la seguridad mínima de {percent(summary.minimum)} respondió en {percent(toPeru.answered)} y {percent(toBangladesh.answered)} de las fotos, y acertó {percent(toPeru.accuracy)} y {percent(toBangladesh.accuracy)} de esas veces.</p>
    <p>De {number(summary.unknown.photos)} hojas con Pestalotiopsis, una enfermedad que no conoce, dio un nombre equivocado con seguridad en {percent(summary.unknown.confident)}.</p>
  </details>;
}
