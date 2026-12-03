import { useEffect, useId, useRef, useState } from 'react';
import type { KeyboardEvent } from 'react';
import { MapPin } from 'lucide-react';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import type { Block, PolygonGeometry } from '../lib/types';
import './fertilization-application-coverage.css';

type Vertex = [longitude: number, latitude: number];

const toLatLng = ([longitude, latitude]: number[]): L.LatLngTuple => [latitude, longitude];
const noVertices: Vertex[] = [];
const maximumVertices = 1000;

function CoverageDrawingMap({ blockGeometry, vertices = noVertices, geometry, onAddVertex, label }: {
  blockGeometry?: PolygonGeometry;
  vertices?: Vertex[];
  geometry?: PolygonGeometry;
  onAddVertex?: (vertex: Vertex) => void;
  label: string;
}) {
  const container = useRef<HTMLDivElement>(null);
  const map = useRef<L.Map | null>(null);
  const drawing = useRef<L.LayerGroup | null>(null);

  useEffect(() => {
    if (!container.current) return;
    const instance = L.map(container.current, {
      attributionControl: false, doubleClickZoom: false, scrollWheelZoom: false, maxZoom: 21,
    }).setView([0, 0], 2);
    map.current = instance;
    if (blockGeometry?.coordinates[0]?.length) {
      const outline = L.polygon(blockGeometry.coordinates.map(ring => ring.map(toLatLng)), {
        color: '#48685a', weight: 2, dashArray: '6 4', fillColor: '#a7c5aa', fillOpacity: .24, interactive: false,
      }).addTo(instance);
      instance.fitBounds(outline.getBounds(), { padding: [24, 24], maxZoom: 20, animate: false });
    }
    drawing.current = L.layerGroup().addTo(instance);
    return () => { instance.remove(); map.current = null; drawing.current = null; };
  }, [blockGeometry]);

  useEffect(() => {
    const layer = drawing.current;
    if (!layer) return;
    layer.clearLayers();
    if (geometry) {
      const perimeter = L.polygon(geometry.coordinates.map(ring => ring.map(toLatLng)), {
        color: '#116548', fillColor: '#30a36f', fillOpacity: .47, weight: 2.5, interactive: false,
      }).addTo(layer);
      if (!blockGeometry?.coordinates[0]?.length) {
        map.current?.fitBounds(perimeter.getBounds(), { padding: [24, 24], maxZoom: 20, animate: false });
      }
      return;
    }
    const points = vertices.map(toLatLng);
    if (points.length > 1) L.polyline(points, { color: '#116548', dashArray: '5 3', interactive: false }).addTo(layer);
    points.forEach(point => L.circleMarker(point, {
      radius: 5, color: 'white', fillColor: '#116548', weight: 2, fillOpacity: 1, interactive: false,
    }).addTo(layer));
  }, [blockGeometry, geometry, vertices]);

  useEffect(() => {
    const instance = map.current;
    if (!instance || !onAddVertex) return;
    const addVertex = ({ latlng }: L.LeafletMouseEvent) => onAddVertex([
      Number(latlng.wrap().lng.toFixed(7)), Number(latlng.lat.toFixed(7)),
    ]);
    instance.on('click', addVertex);
    return () => { instance.off('click', addVertex); };
  }, [blockGeometry, onAddVertex]);

  return <div ref={container} className={`fertilization-application-map${onAddVertex ? ' is-drawing' : ''}`} role="region"
    aria-label={label} />;
}

export function FertilizationApplicationCoverageMap({ block, geometry }: { block?: Block; geometry: PolygonGeometry }) {
  return <CoverageDrawingMap blockGeometry={block?.geom} geometry={geometry} label="Mapa de la zona aplicada" />;
}

export default function FertilizationApplicationCoverage({ block, value, disabled, onChange }: {
  block?: Block;
  value?: PolygonGeometry | null;
  disabled?: boolean;
  onChange: (geometry?: PolygonGeometry | null) => void;
}) {
  const [vertices, setVertices] = useState<Vertex[]>([]);
  const [latitude, setLatitude] = useState('');
  const [longitude, setLongitude] = useState('');
  const [error, setError] = useState('');
  const titleId = useId();

  function resetVertices() {
    setVertices([]);
    setLatitude('');
    setLongitude('');
    setError('');
  }

  function addVertex(vertex: Vertex) {
    const [lng, lat] = vertex;
    if (!Number.isFinite(lat) || !Number.isFinite(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) {
      setError('Ingresa una latitud entre −90 y 90 y una longitud entre −180 y 180.');
      return;
    }
    if (vertices.some(([currentLng, currentLat]) => currentLng === lng && currentLat === lat)) {
      setError('Ya agregaste ese vértice. Usa «Cerrar perímetro» para unir el último punto con el primero.');
      return;
    }
    if (vertices.length >= maximumVertices) {
      setError(`El perímetro admite hasta ${maximumVertices} vértices.`);
      return;
    }
    setVertices([...vertices, vertex]);
    setLatitude('');
    setLongitude('');
    setError('');
  }

  function addCoordinates() {
    if (!latitude || !longitude) {
      setError('Ingresa la latitud y la longitud del vértice.');
      return;
    }
    addVertex([Number(longitude), Number(latitude)]);
  }

  function enterCoordinates(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key !== 'Enter') return;
    event.preventDefault();
    addCoordinates();
  }

  function closePerimeter() {
    if (vertices.length < 3) return;
    const [originX, originY] = vertices[0];
    const ring = [...vertices, vertices[0]];
    const area = vertices.reduce((sum, [x, y], index) => {
      const [nextX, nextY] = ring[index + 1];
      return sum + (x - originX) * (nextY - originY) - (nextX - originX) * (y - originY);
    }, 0);
    if (area === 0) {
      setError('Dibuja un perímetro con superficie y revisa que sus lados no se crucen.');
      return;
    }
    setError('');
    onChange({ type: 'Polygon', coordinates: [ring] });
  }

  return <section className="full-span fertilization-application-coverage" aria-labelledby={titleId}>
    <h4 id={titleId}>Zona aplicada en el mapa</h4>
    {!block?.geom?.coordinates[0]?.length ? <p className="muted">El bloque necesita un perímetro para registrar la zona aplicada.</p>
      : value === undefined ? <button className="button secondary small" type="button" onClick={() => onChange(null)}>
        <MapPin size={16} />Dibujar zona aplicada
      </button>
      : <>
        {value === null && <p className="muted">Marca los vértices del contorno recorrido en orden, dentro del bloque. Cierra el perímetro antes de guardar la aplicación.</p>}
        <CoverageDrawingMap blockGeometry={block.geom} vertices={vertices} geometry={value ?? undefined} label="Mapa para dibujar la zona aplicada"
          onAddVertex={value === null && !disabled ? addVertex : undefined} />
        <p role="status">{value ? 'Perímetro listo para guardar.' : `${vertices.length} ${vertices.length === 1 ? 'vértice' : 'vértices'}. Se necesitan al menos tres.`}</p>
        {value === null && <>
          <div className="fertilization-coverage-coordinates">
            <label>Latitud del vértice<input type="number" min={-90} max={90} step="any" value={latitude}
              onChange={event => setLatitude(event.target.value)} onKeyDown={enterCoordinates} /></label>
            <label>Longitud del vértice<input type="number" min={-180} max={180} step="any" value={longitude}
              onChange={event => setLongitude(event.target.value)} onKeyDown={enterCoordinates} /></label>
            <button type="button" className="button secondary small" onClick={addCoordinates}>Añadir vértice</button>
          </div>
          <div className="fertilization-coverage-actions">
            <button type="button" className="button secondary small" disabled={!vertices.length} onClick={() => {
              setVertices(vertices.slice(0, -1)); setError('');
            }}>Deshacer último punto</button>
            <button type="button" className="text-button" disabled={!vertices.length} onClick={resetVertices}>Reiniciar dibujo</button>
            <button type="button" className="button small" disabled={vertices.length < 3} onClick={closePerimeter}>Cerrar perímetro</button>
          </div>
        </>}
        <div className="fertilization-coverage-actions">
          {value && <button type="button" className="button secondary small" onClick={() => onChange(null)}>Editar puntos</button>}
          <button type="button" className="text-button" onClick={() => { resetVertices(); onChange(undefined); }}>
            {value ? 'Quitar zona aplicada' : 'Cancelar dibujo'}
          </button>
        </div>
        {error && <p className="form-error" role="alert">{error}</p>}
      </>}
  </section>;
}
