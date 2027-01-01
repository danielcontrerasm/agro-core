export type Role = 'ADMIN' | 'SUPERVISOR' | 'AGRONOMIST' | 'WORKER';
export type Mode = 'demo' | 'live';
export type Page = 'dashboard' | 'tasks' | 'fields' | 'maps' | 'plants' | 'planting' | 'irrigation' | 'fertilization' | 'disease' | 'harvest' | 'workers' | 'inventory' | 'costs' | 'reports' | 'insights' | 'settings';
export interface User { id: number; name: string; email: string }
export interface Membership { farmId: number; farmName: string; role: Role }
export interface Profile { user: User; memberships: Membership[] }
export interface Farm { id: number; name: string; country?: string; region?: string; geom?: PolygonGeometry }
export interface PolygonGeometry { type: 'Polygon'; coordinates: number[][][] }
export interface LineStringGeometry { type: 'LineString'; coordinates: number[][] }
export interface Field { id: number; name: string; farm: Farm; areaHa?: number; geom?: PolygonGeometry; geometryRevision?: number }
export interface Block { id: number; code: string; field: Field; crop: string; cropId?: number; variety?: string; varietyId?: number; areaHa?: number; geom?: PolygonGeometry; geometryRevision?: number }
export interface Row { id: number; rowCode: string; block: Block; geom?: LineStringGeometry; geometryRevision?: number; lengthM?: number; plantSpacingM?: number; plantsEstimated?: number }
export type EventType = 'SCOUTING_OBSERVATION' | 'TREATMENT_APPLICATION' | 'FERTILIZER_APPLICATION' | 'IRRIGATION_EVENT' | 'HANDLING_EVENT' | 'SOIL_SAMPLE' | 'HARVEST_EVENT';
/** The location that an event names. The event history leaves out geometries. */
export type EventBlock = Pick<Block, 'id' | 'code'> & { field: Pick<Field, 'id' | 'name'> & { farm: Pick<Farm, 'id'> } };
export interface FieldEvent {
  id: number; eventType: EventType; occurredAt: string; notes?: string; block?: EventBlock; row?: Pick<Row, 'id' | 'rowCode'> & { block: EventBlock };
  createdByUserId: number; plantIndexStart?: number; plantIndexEnd?: number;
  observation?: { severity?: number; symptoms?: string; suspectedCatalogId?: number };
  legacyObservation?: import('./legacy-observation').LegacyObservation;
}
export interface Member { userId: number; name: string; email: string; role: Role; status?: 'ACTIVE' | 'SUSPENDED' }
export type MemberAccessAction = 'suspend' | 'restore' | 'revoke';
/** previousRole is null when the person had no access to the farm. */
export interface MemberChange { id: number; userId: number; userName: string; action: 'ASSIGN' | 'SUSPEND' | 'RESTORE' | 'REVOKE'; previousRole: Role | null; role: Role; changedByName: string; changedAt: string }
export interface DiseaseFeature { type: 'Feature'; geometry: { type: 'LineString'; coordinates: number[][] }; properties: { rowId: number; rowCode: string; maxSeverity: number | null; countObservations: number; lastObservedAt: string | null } }
export interface DiseaseLayer { type: 'FeatureCollection'; features: DiseaseFeature[] }
/** A null total means that the records use different units; harvestByUnit has each one. */
export interface HarvestTotal { unit: string | null; harvestedQuantity: number; estimatedYield?: number }
export interface AnalyticsFeature { type: 'Feature'; geometry: PolygonGeometry; properties: { blockId: number; blockCode: string; crop: string; areaHa?: number; soilMoisture?: number; airHumidity?: number; airTemperature?: number; soilTemperature?: number; nitrogen?: number; phosphorus?: number; potassium?: number; ph?: number; growthStage?: string; estimatedYield: number | null; harvestedQuantity: number | null; harvestByUnit?: HarvestTotal[]; maxHealthSeverity?: number; healthStatus?: import('./inspections').HealthStatus; conditionStatus: 'DRY' | 'OPTIMAL' | 'WET' | 'NO_DATA'; pestRisk: 'LOW' | 'MEDIUM' | 'HIGH' | 'NO_DATA' } }
export interface AnalyticsLayer { type: 'FeatureCollection'; features: (Omit<AnalyticsFeature, 'properties'> & { properties: Omit<AnalyticsFeature['properties'], 'conditionStatus'> & { conditionStatus: AnalyticsFeature['properties']['conditionStatus'] | import('./irrigation').MoistureCondition | 'MULTIPLE_SECTORS'; soilAnalysis?: import('./fertilization').Analysis | null; irrigationSectors?: import('./irrigation').IrrigationSector[] } })[] }
export interface DashboardAnalytics { blocks: number; fertilizer_quantity: number; water_volume: number; harvested_quantity: number | null; harvestByUnit?: HarvestTotal[]; health_observations: number; openAlerts: number; connectedDevices: number; }
/** events has only the demo events. The events of a connected farm are read in pages with useEventHistory. */
export interface FarmData { farms: Farm[]; fields: Field[]; blocks: Block[]; rows: Row[]; events: FieldEvent[] }
export type TaskStatus = 'pending' | 'progress' | 'review' | 'completed' | 'blocked';
export type Activity = 'fertilization' | 'irrigation' | 'scouting' | 'planting' | 'harvest';
export interface Task { id: string; farmId?: number; fieldId?: number; title: string; activity: Activity; blockId?: number; assigneeId?: number; date: string; time: string; assignee: string; priority: 'Alta' | 'Media' | 'Baja'; status: TaskStatus; instructions: string; notes?: string; version?: number; inspectionId?: number | null; followupInspectionId?: number | null; inspectionWorkActive?: boolean | null;
  resowingCycleId?: number | null; resowingCheckId?: number | null;
  plantingClosed?: boolean | null; plantingHasExecution?: boolean | null;
  resowingStatus?: 'SCHEDULED' | 'EXECUTED' | 'VERIFIED' | 'CANCELED' | null;
  fertilizationCanceled?: boolean;
  canceled?: boolean;
  changes?: import('./task-changes').TaskChange[];
}
