import { ArrowDownToLine, ArrowUpFromLine, FlaskConical, PackageMinus } from 'lucide-react';
import { number } from '../lib/domain';
import { unitName } from '../lib/harvest-totals';
import type { InventoryReport, NutritionReport } from '../lib/input-reports';
import { comparison, dateLabel } from '../lib/report-format';
import { AdminTable, ExportButton, Metrics } from './AdministrationUI';
import { Badge, Panel } from './ui';

// Fertilizer and stock keep up to six decimals. The CSV has the whole value.
const amount = (value: number, unit: string | null) => `${number(value, 3)} ${unitName(unit)}`;
const total = (values: number[]) => values.reduce((sum, value) => sum + value, 0);

export function NutritionReportPanels({ report, fileName }: { report: NutritionReport; fileName: (group: string) => string }) {
  const { products, blocks } = report;
  const units = [...new Set(products.map(row => row.unit))];
  const applications = total(products.map(row => row.current.applications));
  const previousApplications = total(products.map(row => row.previous.applications));
  const quantityOf = (unit: string | null, period: 'current' | 'previous') => total(products.filter(row => row.unit === unit).map(row => row[period].quantity));
  return <>
    <Metrics items={[
      { label: 'Aplicaciones', value: number(applications), note: comparison(applications, previousApplications), icon: FlaskConical },
      ...units.map(unit => ({ label: `Fertilizante aplicado (${unitName(unit)})`, value: amount(quantityOf(unit, 'current'), unit),
        note: comparison(quantityOf(unit, 'current'), quantityOf(unit, 'previous')), icon: PackageMinus, tone: 'gold' })),
    ]} />
    <Panel title="Fertilizante por producto" action={<ExportButton fileName={fileName('producto')} disabled={!products.length} rows={[
      ['Producto', 'Unidad', 'Aplicaciones', 'Cantidad aplicada', 'Aplicaciones del periodo anterior', 'Cantidad del periodo anterior'],
      ...products.map(row => [row.product, unitName(row.unit), row.current.applications, row.current.quantity, row.previous.applications, row.previous.quantity]),
    ]} />}>
      <p className="admin-panel-note">Suma las aplicaciones registradas en Fertilización, con sus correcciones. Periodo anterior: {dateLabel(report.previousFrom)} a {dateLabel(report.previousUntil)}.</p>
      {products.length ? <AdminTable headers={['Producto', 'Aplicaciones', 'Cantidad aplicada', 'Periodo anterior']} rows={products.map(row => ({
        key: `${row.product}-${row.unit}`, cells: [row.product || 'Sin producto', number(row.current.applications), amount(row.current.quantity, row.unit), amount(row.previous.quantity, row.unit)],
      }))} /> : <p className="admin-empty-copy">No hay aplicaciones de fertilizante en este periodo ni en el anterior.</p>}
    </Panel>
    <Panel title="Fertilizante por bloque" action={<ExportButton fileName={fileName('bloque')} disabled={!blocks.length} rows={[
      ['Campo', 'Bloque', 'Producto', 'Unidad', 'Aplicaciones', 'Cantidad aplicada'],
      ...blocks.map(row => [row.fieldName, row.blockCode, row.product, unitName(row.unit), row.use.applications, row.use.quantity]),
    ]} />}>
      {blocks.length ? <AdminTable headers={['Bloque', 'Producto', 'Aplicaciones', 'Cantidad aplicada']} rows={blocks.map(row => ({
        key: `${row.blockId}-${row.product}-${row.unit}`, cells: [<>{row.blockCode}<small>{row.fieldName}</small></>, row.product || 'Sin producto', number(row.use.applications), amount(row.use.quantity, row.unit)],
      }))} /> : <p className="admin-empty-copy">No hay aplicaciones de fertilizante en este periodo.</p>}
    </Panel>
  </>;
}

export function InventoryReportPanels({ report, fileName }: { report: InventoryReport; fileName: string }) {
  const { products } = report;
  const lowStock = products.filter(row => row.lowStock).length;
  return <>
    <Metrics items={[
      { label: 'Productos con entradas', value: number(products.filter(row => row.entries > 0).length), note: `De ${number(products.length)} productos`, icon: ArrowDownToLine },
      { label: 'Productos con salidas', value: number(products.filter(row => row.exits > 0).length), note: `De ${number(products.length)} productos`, icon: ArrowUpFromLine, tone: 'blue' },
      { label: 'Bajo el mínimo', value: number(lowStock), note: 'Con las existencias de hoy', icon: PackageMinus, tone: lowStock ? 'red' : 'green' },
    ]} />
    <Panel title="Movimientos y existencias por producto" action={<ExportButton fileName={fileName} disabled={!products.length} rows={[
      ['Código', 'Producto', 'Categoría', 'Unidad', 'Entradas', 'Salidas', 'Entradas del periodo anterior', 'Salidas del periodo anterior', 'Disponible hoy', 'Mínimo', 'Bajo el mínimo'],
      ...products.map(row => [row.code, row.name, row.category, row.unit, row.entries, row.exits, row.previousEntries, row.previousExits, row.available, row.minimum, row.lowStock ? 'Sí' : 'No']),
    ]} />}>
      <p className="admin-panel-note">Abarca toda la finca: el inventario no se divide por campo ni bloque. Corregir una aplicación suma una entrada o una salida por la diferencia el día de la corrección, así que puede no coincidir con Nutrición. Lo disponible hoy excluye los lotes vencidos.</p>
      {products.length ? <AdminTable headers={['Producto', 'Entradas', 'Salidas', 'Salidas del periodo anterior', 'Disponible hoy', 'Mínimo']} rows={products.map(row => ({
        key: row.productId, cells: [<>{row.name}<small>{row.code} · {row.category}</small></>, amount(row.entries, row.unit), amount(row.exits, row.unit), amount(row.previousExits, row.unit),
          <>{amount(row.available, row.unit)} {row.lowStock && <Badge tone="red">Bajo el mínimo</Badge>}</>, amount(row.minimum, row.unit)],
      }))} /> : <p className="admin-empty-copy">La finca no tiene productos en el inventario.</p>}
    </Panel>
  </>;
}
