import { useEffect, useRef } from 'react';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import type { LineStringGeometry, PolygonGeometry } from '../lib/types';
import type { FocusGeometry, FocusVertex } from '../lib/inspection-focus';

const toLatLng = ([longitude, latitude]: number[]): L.LatLngTuple => [latitude, longitude];

// Snap clicks on the row stroke to its stored WGS84 segments. Typed coordinates are kept verbatim.
function nearestRowPoint([x, y]: FocusVertex, line: number[][]): FocusVertex {
  let distance = Infinity;
  let nearest: FocusVertex = [x, y];
  const scale = Math.cos(y * Math.PI / 180);
  for (let i = 1; i < line.length; i++) {
    const [a, b] = line[i - 1];
    const dx = (line[i][0] - a) * scale;
    const dy = line[i][1] - b;
    const length = dx * dx + dy * dy;
    const fraction = length ? Math.max(0, Math.min(1, ((x - a) * scale * dx + (y - b) * dy) / length)) : 0;
    const point: FocusVertex = [a + fraction * (line[i][0] - a), b + fraction * dy];
    const d = Math.hypot((x - point[0]) * scale, y - point[1]);
    if (d < distance) { distance = d; nearest = point; }
  }
  return nearest;
}

export default function InspectionFocusMap({ block, row, geometry, vertices, pointOnRow, onAdd }: {
  block?: PolygonGeometry; row?: LineStringGeometry; geometry?: FocusGeometry;
  vertices?: FocusVertex[]; pointOnRow?: boolean; onAdd?: (point: FocusVertex) => void;
}) {
  const canvas = useRef<HTMLDivElement>(null);
  const map = useRef<L.Map | null>(null);
  const shapes = useRef<L.LayerGroup | null>(null);
  useEffect(() => {
    if (!canvas.current) return;
    const instance = L.map(canvas.current, { attributionControl: false, scrollWheelZoom: false, doubleClickZoom: false, maxZoom: 22 }).setView([0, 0], 1);
    map.current = instance;
    if (block?.coordinates[0]?.length) {
      const outline = L.polygon(block.coordinates.map(ring => ring.map(toLatLng)), {
        color: '#4e7561', fillOpacity: .1, weight: 2, interactive: false,
      }).addTo(instance);
      instance.fitBounds(outline.getBounds(), { padding: [18, 18], maxZoom: 20 });
    }
    shapes.current = L.layerGroup().addTo(instance);
    return () => { instance.remove(); map.current = null; shapes.current = null; };
  }, [block]);

  useEffect(() => {
    const instance = map.current;
    const group = shapes.current;
    if (!instance || !group) return;
    group.clearLayers();
    const add = (event: L.LeafletMouseEvent) => onAdd?.([event.latlng.wrap().lng, event.latlng.lat]);
    if (row?.coordinates.length) {
      const positions = row.coordinates.map(toLatLng);
      L.polyline(positions, {
        color: '#315c9b', weight: 3, interactive: false,
      }).addTo(group);
      if (pointOnRow && onAdd) {
        // A wider invisible stroke lets a thumb select the surveyed row without moving the saved point off it.
        L.polyline(positions, { opacity: 0, weight: 32, bubblingMouseEvents: false }).addTo(group)
          .on('click', (event: L.LeafletMouseEvent) => onAdd(nearestRowPoint([event.latlng.lng, event.latlng.lat], row.coordinates)));
      }
    }
    const style = { color: '#af341e', fillColor: '#e66239', fillOpacity: .48, weight: 3, interactive: false };
    if (geometry) {
      const shape = L.geoJSON(geometry, { style, pointToLayer: (_, pos) => L.circleMarker(pos, { ...style, radius: 7 }) }).addTo(group);
      if (!block?.coordinates[0]?.length) instance.fitBounds(shape.getBounds(), { maxZoom: 18 });
    }
    if (vertices && vertices.length > 1 && !geometry) L.polyline(vertices.map(toLatLng), style).addTo(group);
    vertices?.forEach(point => L.circleMarker(toLatLng(point), { ...style, radius: 4 }).addTo(group));
    if (onAdd && !pointOnRow) instance.on('click', add);
    return () => { instance.off('click', add); };
  }, [block, row, geometry, vertices, onAdd, pointOnRow]);

  return <div ref={canvas} className="inspection-focus-map" role="region" aria-label="Mapa del foco fitosanitario" />;
}
