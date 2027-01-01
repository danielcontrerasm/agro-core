import { nutrientNames, latestSoilAnalyses, units, type Analysis, type FertilizationData, type NutrientStatus } from './fertilization.ts';
import { inspectionHealth, type Inspection } from './inspections.ts';
import type { IrrigationData, MoistureCondition, MoistureUnit } from './irrigation.ts';
import type { PlantingData } from './planting.ts';
import type { FarmData } from './types.ts';

export interface BlockCycle {
  id: number; code: string; crop: string; variety?: string | null; status: string; currentStage: string; rowCode?: string | null;
  plannedPlantingFrom?: string | null; plannedPlantingTo?: string | null; plantedOn?: string | null;
  expectedHarvestOn?: string | null; closedOn?: string | null;
}
export interface SoilSample {
  id: number; sampledOn: string; laboratory: string; reference: string; depthCm?: number | null;
  results: { nutrient: keyof typeof nutrientNames; value: number; unit: keyof typeof units; method: string }[];
  interpretations?: { nutrient: string; status: NutrientStatus; label: string }[] | null;
}
export interface BlockSheet {
  farmId: number;
  block: {
    blockId: number; blockCode: string; fieldName: string; crop?: string | null; variety?: string | null;
    areaHa?: number | null; rows: number; plantsEstimated?: number | null;
  };
  healthStatus: ReturnType<typeof inspectionHealth>;
  irrigationSectors: { id: number; name: string; condition: MoistureCondition; latest?: { value: number; unit: MoistureUnit; recordedAt: string } | null }[];
  cycles: BlockCycle[];
  soilAnalysis?: SoilSample | null;
}

export const cycleStatusLabels: Record<string, string> = {
  DRAFT: 'Planeación', PLANNED: 'Planeación', ESTABLISHING: 'Establecimiento', ACTIVE: 'Activo', CLOSED: 'Cerrado', CANCELED: 'Cancelado',
};
export const cycleStageLabels: Record<string, string> = {
  PLANNED: 'Planificación', ESTABLISHMENT: 'Establecimiento', VEGETATIVE: 'Vegetativo', FLOWERING: 'Floración',
  FILLING: 'Llenado', HARVEST: 'Cosecha', RENEWAL: 'Renovación', CLOSED: 'Cerrado',
};

interface DemoBlockRecords {
  data: FarmData; planting: PlantingData; inspections: Inspection[]; irrigation: IrrigationData; fertilization: FertilizationData;
}

/** Local counterpart of the server sheet, for the demonstration records kept in the browser. */
export function demoBlockSheet({ data, planting, inspections, irrigation, fertilization }: DemoBlockRecords, blockId: number): BlockSheet {
  const block = data.blocks.find(item => item.id === blockId);
  if (!block) throw new Error('El bloque ya no está en la finca.');
  const rows = data.rows.filter(row => row.block.id === blockId);
  const estimates = rows.flatMap(row => row.plantsEstimated == null ? [] : [row.plantsEstimated]);
  const startOf = (cycle: BlockCycle) => cycle.plantedOn ?? cycle.plannedPlantingFrom ?? '';
  const soil: Analysis | undefined = latestSoilAnalyses(fertilization.analyses).get(blockId);
  return {
    farmId: data.farms[0]?.id ?? 0,
    block: { blockId, blockCode: block.code, fieldName: block.field.name, crop: block.crop, variety: block.variety, areaHa: block.areaHa,
      rows: rows.length, plantsEstimated: estimates.length ? estimates.reduce((total, value) => total + value, 0) : null },
    healthStatus: inspectionHealth(inspections, blockId),
    irrigationSectors: irrigation.sectors.filter(sector => sector.blockId === blockId),
    cycles: planting.cycles.filter(cycle => cycle.blockId === blockId)
      .map(cycle => ({ ...cycle, rowCode: data.rows.find(row => row.id === cycle.rowId)?.rowCode }))
      .sort((first, second) => startOf(second).localeCompare(startOf(first)) || second.id - first.id),
    soilAnalysis: soil,
  };
}
