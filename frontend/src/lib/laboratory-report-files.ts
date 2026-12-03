import type { LaboratoryReport } from './laboratory-results';

const databaseName = 'agrovision-demo-laboratory-reports';
const maxReportBytes = 10 * 1024 * 1024;
type StoredReport = { file: Blob; metadata: LaboratoryReport; digest: string };
// Java String.strip() preserves non-breaking spaces and strips these Unicode whitespace characters.
const fileNameSpace = /[\t-\r\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]/;

function reportName(path: string) {
  const fileName = path.slice(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
  let start = 0;
  let end = fileName.length;
  while (start < end && fileNameSpace.test(fileName[start])) start++;
  while (end > start && fileNameSpace.test(fileName[end - 1])) end--;
  return fileName.slice(start, end);
}

export class DemoReportConflict extends Error {
  readonly originalReport: LaboratoryReport;

  constructor(originalReport: LaboratoryReport) {
    super('El resultado ya tiene un informe adjunto.');
    this.originalReport = originalReport;
  }
}

// Decode exactly one character per byte so startxref addresses the original byte offset.
function hasPdfStructure(bytes: ArrayBuffer) {
  const document = new TextDecoder('iso-8859-1').decode(bytes);
  if (!/^%PDF-(?:1\.[0-7]|2\.0)[\r\n]/.test(document)) return false;
  const startxref = document.lastIndexOf('startxref');
  if (startxref < 0) return false;
  const end = /^startxref[ \t-\r]+([0-9]{1,10})[ \t-\r]+%%EOF[ \t-\r]*$/.exec(document.slice(startxref));
  if (!end) return false;
  const offset = Number(end[1]);
  if (offset < 9 || offset >= startxref) return false;
  const crossReference = document.slice(offset, startxref);
  if (/^xref[ \t-\r]+\d+[ \t-\r]+\d+[ \t-\r]/.test(crossReference)) return crossReference.includes('trailer');
  const stream = crossReference.indexOf('stream');
  if (stream < 1) return false;
  const dictionary = crossReference.slice(0, stream);
  return /^\d+[ \t-\r]+\d+[ \t-\r]+obj[ \t-\r]*<</.test(dictionary)
    && /\/Type[ \t-\r]*\/XRef(?=[ \t-\r/<>()\[\]%])/.test(dictionary);
}

export async function validateReport(file: File) {
  if (file.size === 0) throw new Error('Selecciona un informe PDF con contenido.');
  if (file.size > maxReportBytes) throw new Error('El informe debe pesar como máximo 10 MiB.');
  if (file.type.toLowerCase() !== 'application/pdf') throw new Error('Selecciona un informe PDF válido.');
  const name = reportName(file.name);
  if (!name.toLowerCase().endsWith('.pdf') || name.length > 250 || /[\u0000-\u001f\u007f-\u009f]/.test(name)) {
    throw new Error('El nombre del informe debe terminar en .pdf y tener hasta 250 caracteres de texto.');
  }
  const bytes = await file.arrayBuffer();
  if (!hasPdfStructure(bytes)) throw new Error('Selecciona un informe PDF válido.');
  return { name, bytes };
}

async function withReports<T>(mode: IDBTransactionMode, operation: (store: IDBObjectStore) => IDBRequest<T>): Promise<T> {
  const database = await new Promise<IDBDatabase>((resolve, reject) => {
    const open = indexedDB.open(databaseName, 1);
    open.onupgradeneeded = () => open.result.createObjectStore('reports');
    open.onsuccess = () => resolve(open.result);
    open.onerror = () => reject(new Error('No se pudo abrir el archivo de informes de demostración.'));
  });
  try {
    return await new Promise<T>((resolve, reject) => {
      const transaction = database.transaction('reports', mode);
      const request = operation(transaction.objectStore('reports'));
      transaction.oncomplete = () => resolve(request.result);
      transaction.onabort = () => reject(transaction.error ?? new Error('No se pudo acceder a los informes del navegador.'));
    });
  } finally { database.close(); }
}

export const readDemoReport = (key: number[]): Promise<StoredReport | undefined> =>
  withReports('readonly', store => store.get(key));

export async function saveDemoReport(key: number[], file: File, user: { id: number; name: string }) {
  const { name, bytes } = await validateReport(file);
  const hash = await crypto.subtle.digest('SHA-256', bytes);
  const digest = Array.from(new Uint8Array(hash), b => b.toString(16).padStart(2, '0')).join('');
  const metadata = { originalName: name, uploadedAt: new Date().toISOString(), uploadedByName: user.name,
    uploadedByUserId: user.id, sizeBytes: file.size };
  try {
    await withReports('readwrite', store => store.add({ file, digest, metadata }, key));
    return metadata;
  } catch (reason) {
    const previous = await readDemoReport(key);
    if (!previous) throw reason;
    if (previous.digest === digest) return previous.metadata;
    throw new DemoReportConflict(previous.metadata);
  }
}

export const clearDemoReports = () => withReports('readwrite', store => store.clear());
