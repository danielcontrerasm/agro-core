import { useEffect, useState } from 'react';
import { useApp } from '../context';
import { api } from '../lib/api';
import { assessmentLabels, demoReviewHistory } from '../lib/inspections';
import type { Inspection, InspectionReviewEntry } from '../lib/inspections';

export default function InspectionReviewHistory({ inspection }: { inspection: Inspection }) {
  const { mode } = useApp();
  const [history, setHistory] = useState<InspectionReviewEntry[]>();
  const [error, setError] = useState('');
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    if (mode !== 'live') return;
    let active = true;
    setError('');
    setHistory(undefined);
    api.inspectionReviews(inspection.id).then(reviews => {
      if (active) setHistory(reviews);
    }).catch(() => {
      if (active) setError('No se pudo cargar el historial de dictámenes.');
    });
    return () => { active = false; };
  }, [mode, inspection.id, inspection.version, retry]);

  const reviews = mode === 'demo' ? demoReviewHistory(inspection) : history;
  return <section className="inspection-detail-section" aria-label="Historial de dictámenes">
    <h3>Historial de dictámenes</h3>
    {error ? <div><p className="form-error" role="alert">{error}</p>
      <button type="button" className="text-button" onClick={() => setRetry(value => value + 1)}>Reintentar</button></div>
      : !reviews ? <p role="status">Cargando dictámenes…</p>
      : reviews.length === 0 ? <p className="inspection-empty-copy">Sin dictámenes registrados.</p>
      : <ol>{reviews.map(review => <li key={review.version}>
        <strong>{assessmentLabels[review.assessmentStatus]}{review.resolved && ' · Resuelta'}</strong>
        {review.reviewNotes && <p>{review.reviewNotes}</p>}
        <small>{review.reviewerName ?? (review.reviewedByUserId ? `Usuario #${review.reviewedByUserId}` : 'Autor sin registrar')}
          {review.reviewedAt && <> · <time dateTime={review.reviewedAt}>{new Date(review.reviewedAt).toLocaleString('es-CO')}</time></>}
        </small>
      </li>)}</ol>}
  </section>;
}
