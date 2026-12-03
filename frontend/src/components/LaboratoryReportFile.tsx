import { useEffect, useState } from 'react';
import { Download } from 'lucide-react';
import { useApp } from '../context';
import { ApiError } from '../lib/api';
import { laboratoryResultsApi, type LaboratoryResult, type LaboratoryReport } from '../lib/laboratory-results';
import { DemoReportConflict, readDemoReport, saveDemoReport } from '../lib/laboratory-report-files';

export default function LaboratoryReportFile({ result, writable, disabled, onBusyChange }: {
  result: LaboratoryResult; writable: boolean; disabled: boolean; onBusyChange: (busy: boolean) => void;
}) {
  const { mode, farmId, profile } = useApp();
  const live = mode === 'live';
  const [report, setReport] = useState<LaboratoryReport | null>(result.report ?? null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [file, setFile] = useState<File>();
  const demoKey = [farmId, result.inspectionId, result.id];

  useEffect(() => {
    let active = true;
    if (live) setReport(result.report ?? null);
    else readDemoReport([farmId, result.inspectionId, result.id])
      .then(saved => { if (active) setReport(saved?.metadata ?? null); })
      .catch(() => { if (active) setError('No se pudo consultar el informe guardado en este navegador.'); });
    return () => { active = false; };
  }, [live, farmId, result.inspectionId, result.id, result.report]);

  async function upload() {
    if (!file || busy || disabled || !writable) return;
    setBusy(true); onBusyChange(true); setError('');
    try {
      const saved = live ? (await laboratoryResultsApi.uploadReport(result, file)).report
        : await saveDemoReport(demoKey, file, profile.user);
      if (!saved) throw new Error('No se pudo confirmar la carga del informe.');
      setReport(saved); setFile(undefined);
    } catch (reason) {
      const message = reason instanceof Error ? reason.message : 'No se pudo guardar el informe.';
      setError(message);
      if (reason instanceof DemoReportConflict) {
        setReport(reason.originalReport);
        setFile(undefined);
      } else if (live && reason instanceof ApiError && reason.status === 409) {
        try {
          const saved = await laboratoryResultsApi.get(result);
          if (saved.report) { setReport(saved.report); setFile(undefined); }
        } catch {
          setError(`${message} No se pudo consultar el informe guardado. Vuelve a abrir el detalle para consultarlo.`);
        }
      }
    }
    finally { setBusy(false); onBusyChange(false); }
  }

  async function download() {
    if (!report || busy) return;
    setError(''); setBusy(true); onBusyChange(true);
    try {
      const blob = live ? await laboratoryResultsApi.downloadReport(result) : (await readDemoReport(demoKey))?.file;
      if (!blob) throw new Error('El archivo del informe no está disponible.');
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url; link.download = report.originalName;
      document.body.appendChild(link); link.click(); link.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (reason) { setError(reason instanceof Error ? reason.message : 'No se pudo descargar el informe.'); }
    finally { setBusy(false); onBusyChange(false); }
  }

  return <section className="laboratory-report-file" aria-label="Informe de laboratorio">
    {report ? <>
      <span>{report.originalName} · {new Intl.NumberFormat('es-CO').format(report.sizeBytes)} bytes</span>
      <small>Adjuntado por {report.uploadedByName} · <time dateTime={report.uploadedAt}>{new Date(report.uploadedAt).toLocaleString('es-CO')}</time></small>
      <button type="button" className="button secondary small" disabled={busy || disabled} onClick={download}><Download size={15} />Descargar informe</button>
    </> : writable ? <>
      <label>Informe de laboratorio (PDF, máximo 10 MiB)<input type="file" accept=".pdf,application/pdf" disabled={busy || disabled}
        onChange={event => { setFile(event.target.files?.[0]); setError(''); }} /></label>
      {file && <button type="button" className="button secondary small" disabled={busy || disabled} onClick={upload}>{busy ? 'Cargando…' : 'Adjuntar informe'}</button>}
    </> : <small>Sin informe adjunto.</small>}
    {error && <p className="form-error" role="alert">{error}</p>}
  </section>;
}
