import { useEffect, useState } from 'react';
import { useApp } from './context';
import { api } from './lib/api';
import { readDemo } from './lib/demo';
import { prioritizeSigatoka, type BlockPriority, type MoistureEstimate } from './lib/farmModels';
import { monitoringApi, readDemoMonitoringPlans } from './lib/inspection-monitoring';
import { demoInspections, inspectionDemoKey, type Inspection } from './lib/inspections';
import { readIrrigationDemo, type IrrigationSector } from './lib/irrigation';
import { findHarvestSeries, type HarvestForecast } from './lib/production';

/** `null` while it loads and 'error' when its source failed, so one model never hides the others. */
export type ModelData<T> = T | 'error' | null;
export interface FarmModels {
  harvest: ModelData<HarvestForecast[]>;
  sigatoka: ModelData<BlockPriority[]>;
  moisture: ModelData<MoistureEstimate[]>;
  sectors: IrrigationSector[];
}

const pending: FarmModels = { harvest: null, sigatoka: null, moisture: null, sectors: [] };
const weekMs = 7 * 86_400_000;

async function loadHarvest(farmId: number) {
  const series = findHarvestSeries(await api.productionRecords(farmId));
  return Promise.all(series.map(({ crop, yieldUnit }) => api.harvestForecast(farmId, crop, yieldUnit)));
}

async function loadSigatoka(farmId: number, demo: boolean) {
  if (demo) {
    return prioritizeSigatoka(readDemoMonitoringPlans(farmId),
      readDemo<Inspection[]>(inspectionDemoKey, demoInspections()).filter(record => record.farmId === farmId));
  }
  const [plans, inspections] = await Promise.all([monitoringApi.plans(farmId), api.inspections(farmId)]);
  return prioritizeSigatoka(plans, inspections);
}

async function estimateMoisture(sectors: IrrigationSector[]): Promise<MoistureEstimate[]> {
  const measured = sectors.filter(sector => sector.sensorDeviceId != null && sector.unit === 'VWC_PERCENT' && sector.latest);
  if (!measured.length) return [];
  const { predictMoisture, readingIssue, trainingRanges } = await import('./lib/waterSimulation');
  const since = new Date(Date.now() - weekMs).toISOString();
  const inRange = (value: number, [low, high]: number[]) => value >= low && value <= high;
  const estimates = await Promise.all(measured.filter(sector => !readingIssue(sector)).map(async sector => {
    const temperatures = (await api.sensorReadings(sector.sensorDeviceId!, since))
      .flatMap(reading => reading.soilTemperature == null ? [] : [reading.soilTemperature]);
    if (!temperatures.length) return null;
    const moisture = sector.latest!.value;
    const soilTemp = temperatures.reduce((sum, value) => sum + value, 0) / temperatures.length;
    // Outside the conditions of the trial the model has no evidence behind it.
    if (!inRange(moisture, trainingRanges[0]) || !inRange(soilTemp, trainingRanges[1])) return null;
    return { sector, moisture, soilTemp,
      predicted: predictMoisture({ moisture, soilTemp, et0: null, vpd: null, rain: null, previousChange: null }) };
  }));
  return estimates.filter(estimate => estimate != null);
}

export function useFarmModels(version: number): FarmModels {
  const { farmId, mode } = useApp();
  const [models, setModels] = useState(pending);
  useEffect(() => {
    let active = true;
    const demo = mode === 'demo';
    setModels(pending);
    function resolve<Key extends keyof FarmModels>(key: Key, source: Promise<FarmModels[Key]>) {
      source.catch(() => 'error' as FarmModels[Key]).then(value => {
        if (active) setModels(current => ({ ...current, [key]: value }));
      });
    }
    resolve('harvest', demo ? Promise.resolve([]) : loadHarvest(farmId));
    resolve('sigatoka', loadSigatoka(farmId, demo));
    const loadedSectors = demo ? Promise.resolve(readIrrigationDemo().sectors)
      : api.irrigationAlertSources(farmId).then(result => result.sectors ?? []);
    resolve('sectors', loadedSectors.catch(() => []));
    resolve('moisture', demo ? Promise.resolve([]) : loadedSectors.then(estimateMoisture));
    return () => { active = false; };
  }, [farmId, mode, version]);
  return models;
}
