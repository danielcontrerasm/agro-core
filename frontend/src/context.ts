import { createContext, useContext } from 'react';
import type { Dispatch, SetStateAction } from 'react';
import type { FarmData, Mode, Page, Profile, Role, Task } from './lib/types';
import type { TaskPlan } from './lib/task-changes';

export interface AppState {
  mode: Mode; profile: Profile; data: FarmData; allData: FarmData; farmId: number; role: Role;
  tasks: Task[]; date: string; search: string; loading: boolean; fieldContextId: number;
  mapFieldId: number; mapBlockId: number; setMapBlockId: (id: number) => void;
  setDate: (date: string) => void; setFarmId: (id: number) => void; setFieldContextId: (id: number) => void;
  navigate: (page: Page, section?: 'calendar' | 'history') => void; notify: (message: string, error?: boolean) => void;
  openInspection: (inspectionId: number) => void; inspectionTarget: number | null; clearInspectionTarget: () => void;
  visitWorkRevision: number; refreshVisitWork: () => void;
  setTasks: Dispatch<SetStateAction<Task[]>>;
  createTask: (payload: Record<string, unknown>) => Promise<void>;
  updateTask: (task: Task, status: Task['status'], notes: string) => Promise<Task>;
  canceledTasks: Task[];
  replanTask: (task: Task, plan: TaskPlan, reason: string, location: string) => Promise<void>;
  cancelTask: (task: Task, reason: string, location: string) => Promise<void>;
  create: (resource: string, payload: Record<string, unknown>) => Promise<number>;
  replaceEvent: (event: FarmData['events'][number]) => void;
  remove: (resource: string, id: number) => Promise<void>;
  refresh: (quiet?: boolean) => Promise<void>; connect: () => void; setDemoRole: (role: Role) => void; resetDemo: () => void;
}

export const AppContext = createContext<AppState | null>(null);
export function useApp() {
  const context = useContext(AppContext);
  if (!context) throw new Error('AppContext is required');
  return context;
}
