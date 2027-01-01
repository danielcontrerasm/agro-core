import type { Block, Field, LineStringGeometry, PolygonGeometry, Row } from './types';

export type LocationResource = 'fields' | 'blocks' | 'rows';
export type LocationTarget = { resource: 'fields'; place: Field } | { resource: 'blocks'; place: Block } | { resource: 'rows'; place: Row };
export type GeometryUpdate = { polygon?: { coordinates: unknown[] }; line?: { coordinates: unknown[] }; reason: string; revision: number };
export interface GeometryChange {
  id: number; previousGeom: PolygonGeometry | LineStringGeometry; geom: PolygonGeometry | LineStringGeometry;
  reason: string; changedBy: string; changedAt: string;
}

export function describeLocation({ resource, place }: LocationTarget) {
  if (resource === 'fields') return { title: 'Editar contorno del campo', name: place.name, measure: place.areaHa == null ? '' : `el área registrada (${place.areaHa} ha)` };
  if (resource === 'blocks') return { title: 'Editar contorno del bloque', name: `${place.field.name} · ${place.code}`, measure: place.areaHa == null ? '' : `el área registrada (${place.areaHa} ha)` };
  return { title: 'Editar línea del surco', name: `${place.block.code} · ${place.rowCode}`, measure: place.lengthM == null ? '' : `la longitud registrada (${place.lengthM} m)` };
}
