import { demoFarmReport, type FarmReport, type ReportFilters } from '../../src/lib/farm-report';
import type { Inspection } from '../../src/lib/inspections';
import type { PreventiveAssignment } from '../../src/lib/preventive';
import type { ProductionRecord } from '../../src/lib/production';
import type { Block, Task } from '../../src/lib/types';

const work = { scheduled: 0, completed: 0, started: 0, pending: 0, blocked: 0, completedPercent: null };
/** The sections without records that every mocked report needs. */
export const emptyWork = { current: work, previous: work, blocks: [] };
export const emptyHealth = { inspections: 0, discarded: 0, confirmed: 0, inspectedPlants: 0, affectedPlants: 0, incidencePercent: null, averageSeverityPercent: null };

export const reportFarm = { id: 1, name: 'Finca QA' };
export const reportFields = [{ id: 1, name: 'Norte', farm: reportFarm }, { id: 2, name: 'Sur', farm: reportFarm }];
export const reportBlocks: Block[] = Array.from({ length: 6 }, (_, index) => ({
  id: index + 1, code: `${index < 3 ? 'A' : 'B'}${index % 3 + 1}`, field: reportFields[index < 3 ? 0 : 1], crop: 'Banano', areaHa: 4 + index,
}));
const problems = [
  { code: 'SIGATOKA', name: 'Sigatoka negra', category: 'DISEASE' as const, active: true }, { code: 'MOKO', name: 'Moko', category: 'DISEASE' as const, active: true },
  { code: 'FUSARIUM', name: 'Marchitez por Fusarium', category: 'DISEASE' as const, active: true }, { code: 'WEEVILS', name: 'Picudos', category: 'PEST' as const, active: true },
  { code: 'NEMATODES', name: 'Nematodos', category: 'PEST' as const, active: true },
];

/** Thirteen months of synthetic records on 15 December 2026. Sigatoka rises, weevils fall and one plant has Moko. */
export function yearOfReports(filters: ReportFilters): FarmReport {
  const harvests: ProductionRecord[] = [];
  const inspections: Inspection[] = [];
  const tasks: Task[] = [];
  const prevention: PreventiveAssignment[] = [];
  for (let month = 0; month < 13; month++) {
    const day = (value: number) => new Date(Date.UTC(2025, 11 + month, value)).toISOString().slice(0, 10);
    for (const block of reportBlocks) {
      const wave = Math.sin(month / 2 + block.id);
      const harvested = Math.round(9000 + month * 260 + block.id * 700 + wave * 1400);
      harvests.push({ id: harvests.length + 1, recordType: 'HARVEST', recordedAt: `${day(6)}T15:00:00Z`, actualHarvestDate: day(6), blockId: block.id,
        harvestedQuantity: harvested, estimatedYield: 12500 + block.id * 500, rejectedQuantity: Math.round(harvested * (.06 - month * .002)), yieldUnit: 'kg', qualityGrade: 'A' } as ProductionRecord);
      problems.forEach((problem, index) => {
        // The last block has no inspections, and nematodes are not inspected every month.
        if (block.id === 6 || (problem.code === 'NEMATODES' && month % 3 === 1)) return;
        const affected = { SIGATOKA: 6 + month + block.id, MOKO: month === 12 && block.id === 2 ? 1 : 0, FUSARIUM: 0, WEEVILS: Math.max(1, 14 - month), NEMATODES: 4 + month % 4 }[problem.code]!;
        inspections.push({ id: inspections.length + 1, farmId: 1, blockId: block.id, problemCode: problem.code, problemName: problem.name, inspectedAt: `${day(8)}T15:00:00Z`,
          inspectedPlants: 200, affectedPlants: affected, severityPercent: 8 + index, assessmentStatus: affected > 12 ? 'CONFIRMED' : index === 4 && month % 2 === 0 ? 'DISCARDED' : 'SUSPECTED',
          resolved: false, nextVisit: month === 12 && index === 0 && block.id < 3 ? '2026-12-12' : '2027-03-01', version: 0 } as Inspection);
      });
      const status = (['completed', 'completed', 'completed', 'progress', 'pending', 'blocked'] as const)[(month * 2 + block.id) % (month > 9 ? 4 : 6)];
      tasks.push({ id: `${tasks.length + 1}`, blockId: block.id, date: day(9), status } as Task, { id: `b${tasks.length}`, blockId: block.id, date: day(10), status: 'completed' } as Task);
      prevention.push({ blockId: block.id, scheduledFor: day(7), status: (month + block.id) % 3 ? 'COMPLETED' : 'PLANNED' } as PreventiveAssignment);
    }
  }
  return demoFarmReport({
    data: { farms: [reportFarm], fields: reportFields, blocks: reportBlocks, rows: [], events: [] }, harvests, inspections, problems, tasks, prevention,
    irrigation: { sectors: [], measurements: [], plans: [], executions: [] },
  }, filters, '2026-12-15');
}
