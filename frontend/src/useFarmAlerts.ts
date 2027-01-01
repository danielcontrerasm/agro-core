import { useEffect, useState } from 'react';
import { useApp } from './context';
import { api } from './lib/api';
import { readDemo } from './lib/demo';
import { buildFarmAlerts, type FarmAlert } from './lib/farmAlerts';
import { interpretAnalysis, readFertilizationDemo } from './lib/fertilization';
import { addDemoMonitoringAlert, monitoringApi, type MonitoringAlert } from './lib/inspection-monitoring';
import { demoInspections, inspectionDemoKey, loadSanitaryProblemsDemo, type Inspection } from './lib/inspections';
import { readIrrigationDemo } from './lib/irrigation';

/** The alerts of the whole farm. `alerts` stays undefined while they load or when they failed. */
export function useFarmAlerts(version: number) {
  const { data, farmId, mode, date } = useApp();
  const [alerts, setAlerts] = useState<FarmAlert[]>();
  const [error, setError] = useState('');

  useEffect(() => {
    let active = true;
    setAlerts(undefined);
    setError('');
    const crops = new Map(data.blocks.map(block => [block.id, block.crop]));
    const load = async () => {
      const demo = mode === 'demo';
      let inspections: Inspection[];
      let monitoringAlerts: MonitoringAlert[];
      if (demo) {
        const monitored = readDemo<Inspection[]>(inspectionDemoKey, demoInspections())
          .filter(record => record.farmId === farmId).map(addDemoMonitoringAlert);
        inspections = monitored;
        monitoringAlerts = monitored.flatMap(record => record.demoMonitoringAlert
          ? [{ ...record.demoMonitoringAlert, inspectionCanceledAt: record.canceledAt }] : []);
      } else {
        [inspections, monitoringAlerts] = await Promise.all([api.inspections(farmId), monitoringApi.alerts(farmId)]);
      }
      const [problems, fertilization, irrigation] = demo
        ? [loadSanitaryProblemsDemo(), readFertilizationDemo(), readIrrigationDemo()]
        : await Promise.all([api.sanitaryProblems(farmId), api.fertilization(farmId), api.irrigationAlertSources(farmId)]);
      return buildFarmAlerts({
        blocks: data.blocks, problems, monitoringAlerts, inspections,
        analyses: fertilization.analyses,
        interpret: analysis => interpretAnalysis(analysis, crops.get(analysis.blockId), demo),
        sectors: irrigation.sectors, waterBalances: irrigation.waterBalances ?? [], today: date,
      });
    };
    load().then(result => { if (active) setAlerts(result); })
      .catch(failure => { if (active) setError(failure instanceof Error ? failure.message : 'No se pudieron cargar las alertas.'); });
    return () => { active = false; };
  }, [farmId, mode, date, data.blocks, version]);
  return { alerts, error };
}
