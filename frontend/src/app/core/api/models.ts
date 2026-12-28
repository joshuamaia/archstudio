/** Contracts of the REST API. */
export type Uuid = string;
export type PropertyValue = string | number | boolean;
export type Properties = Record<string, PropertyValue>;

export const PROTOCOLS = [
  'HTTP',
  'REST',
  'SOAP',
  'GRPC',
  'WEBSOCKET',
  'SSE',
  'JDBC',
  'TCP',
  'EVENT',
  'MESSAGING',
  'REPLICATION',
] as const;
export type Protocol = (typeof PROTOCOLS)[number];
export const CATEGORIES = [
  'APPLICATION',
  'INFRASTRUCTURE',
  'DATA',
  'MESSAGING',
  'SECURITY',
  'OBSERVABILITY',
  'AI',
  'CUSTOM',
] as const;
export type ComponentCategory = (typeof CATEGORIES)[number];

export interface ComponentNode {
  id: Uuid;
  type: string;
  category: ComponentCategory;
  name: string;
  description: string;
  x: number;
  y: number;
  groupId: Uuid | null;
  properties: Properties;
}
export interface ConnectionEdge {
  id: Uuid;
  sourceId: Uuid;
  targetId: Uuid;
  protocol: Protocol;
  async: boolean;
  label: string;
  properties: Properties;
}
export interface ComponentGroup {
  id: Uuid;
  name: string;
  color: string | null;
  x: number;
  y: number;
  width: number;
  height: number;
}
export interface ArchitectureModel {
  components: ComponentNode[];
  connections: ConnectionEdge[];
  groups: ComponentGroup[];
}
export interface Architecture extends ArchitectureModel {
  projectId: Uuid;
  revision: number;
  updatedAt: string;
}

export type ProjectStatus = 'DRAFT' | 'ACTIVE' | 'ARCHIVED';
export interface Project {
  id: Uuid;
  name: string;
  description: string;
  category: string;
  tags: string[];
  requirements: string;
  status: ProjectStatus;
  favorite: boolean;
  currentVersion: number;
  templateId: string | null;
  createdAt: string;
  updatedAt: string;
  revision: number;
}
export interface ProjectInput {
  name: string;
  description: string;
  category: string;
  tags: string[];
  requirements: string;
  templateId?: string | null;
  status?: ProjectStatus;
  revision?: number;
}
export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  total: number;
}
export interface ProjectQuery {
  q?: string;
  status?: ProjectStatus | '';
  category?: string;
  favorite?: boolean;
  sort: string;
  desc: boolean;
  page: number;
  size: number;
}

export interface ProjectCard {
  id: Uuid;
  name: string;
  category: string;
  status: ProjectStatus;
  favorite: boolean;
  currentVersion: number;
  components: number;
  score: number | null;
  updatedAt: string;
}
export interface Dashboard {
  projects: number;
  architectures: number;
  versions: number;
  components: number;
  analyses: number;
  simulations: number;
  averageScore: number | null;
  criticalRisks: number;
  recent: ProjectCard[];
  favorites: ProjectCard[];
  latestSimulations: {
    id: Uuid;
    projectId: Uuid;
    projectName: string;
    name: string;
    status: ExecutionStatus;
    availability: number | null;
    createdAt: string;
  }[];
  evolution: { day: string; averageScore: number; analyses: number }[];
}

export interface PropertyDefinition {
  key: string;
  group: string;
  kind: 'NUMBER' | 'INTEGER' | 'BOOLEAN' | 'TEXT' | 'SELECT';
  unit: string | null;
  min: number | null;
  max: number | null;
  options: string[];
}
export interface ComponentType {
  type: string;
  category: ComponentCategory;
  name: string;
  icon: string;
  description: string;
  defaultProperties: Properties;
  propertyKeys: string[];
  custom: boolean;
  revision: number;
}
export interface Catalog {
  components: ComponentType[];
  properties: PropertyDefinition[];
}
export interface CustomComponentInput {
  name: string;
  category: ComponentCategory;
  icon: string;
  description: string;
  defaultProperties: Properties;
  revision: number;
}
export interface TemplateSummary {
  id: string;
  antipattern: boolean;
  name: string;
  description: string;
  componentCount: number;
  connectionCount: number;
}
export interface Template {
  id: string;
  antipattern: boolean;
  guide: {
    name: string;
    description: string;
    requirements: string[];
    advantages: string[];
    disadvantages: string[];
    tradeOffs: string[];
    recommended: string[];
    notRecommended: string[];
  };
  model: ArchitectureModel;
}

export const SEVERITIES = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'INFO'] as const;
export type Severity = (typeof SEVERITIES)[number];
export type FindingStatus =
  'CONFIRMED' | 'POTENTIAL_RISK' | 'INSUFFICIENT_INFORMATION' | 'RECOMMENDATION';
export type RuleCategory =
  'STRUCTURE' | 'RESILIENCE' | 'SECURITY' | 'DATA' | 'MESSAGING' | 'OBSERVABILITY' | 'PERFORMANCE';
export const DIMENSIONS = [
  'SCALABILITY',
  'RESILIENCE',
  'SECURITY',
  'MAINTAINABILITY',
  'OBSERVABILITY',
  'PERFORMANCE',
  'AVAILABILITY',
  'COUPLING',
] as const;
export type Dimension = (typeof DIMENSIONS)[number];

export interface Finding {
  ruleId: string;
  name: string;
  category: RuleCategory;
  severity: Severity;
  status: FindingStatus;
  message: string;
  impact: string;
  recommendation: string;
  reference: string;
  componentIds: Uuid[];
  connectionIds: Uuid[];
  evidence: Record<string, unknown>;
}
export interface GraphMetrics {
  components: number;
  connections: number;
  synchronousConnections: number;
  entryPoints: number;
  cycles: number;
  acyclic: boolean;
  weakComponents: number;
  articulationPoints: Uuid[];
  criticalPath: Uuid[];
  criticalPathLatencyMs: number;
  criticalPathLatencyComplete: boolean;
  longestSyncChain: number;
  averageDegree: number;
  density: number;
}
export interface RuleOutcome {
  ruleId: string;
  state: 'PASSED' | 'VIOLATED' | 'NOT_APPLICABLE' | 'DISABLED';
  checked: number;
  unknown: number;
  violations: number;
}
export interface Analysis {
  id: Uuid;
  projectId: Uuid;
  versionId: Uuid | null;
  versionNumber: number | null;
  createdAt: string;
  durationMs: number;
  metrics: GraphMetrics;
  severities: Partial<Record<Severity, number>>;
  findings: Finding[];
  outcomes: RuleOutcome[];
}
export interface AnalysisSummary {
  id: Uuid;
  versionId: Uuid | null;
  versionNumber: number | null;
  createdAt: string;
  durationMs: number;
  severities: Partial<Record<Severity, number>>;
}
export interface Rule {
  id: string;
  category: RuleCategory;
  severity: Severity;
  dimensions: Dimension[];
  text: {
    name: string;
    description: string;
    criteria: string;
    impact: string;
    recommendation: string;
    reference: string;
  };
  enabled: boolean;
  severityOverride: Severity | null;
  defaults: Record<string, number>;
  parameters: Record<string, number>;
  revision: number;
}

export interface DimensionScore {
  dimension: Dimension;
  score: number | null;
  coverage: number;
  weight: number;
  deductions: { ruleId: string; points: number; findings: number }[];
}
export interface ArchitectureScore {
  overall: number;
  coverage: number;
  dimensions: DimensionScore[];
}
export interface Score extends ArchitectureScore {
  id: Uuid;
  executionId: Uuid;
  versionNumber: number | null;
  createdAt: string;
}
export type ScoreWeights = Record<Dimension, number>;

export interface CapacityParameters {
  requestsPerSecond: number | null;
  concurrentUsers: number;
  thinkTimeSeconds: number;
  processingTimeMs: number;
  capacityPerInstance: number | null;
  cacheHitRatio: number | null;
  requestSizeKb: number;
  responseSizeKb: number;
  messageSizeKb: number;
  dailyDataGb: number;
  monthlyGrowthPercent: number;
  consumerRate: number;
  storageCapacityGb: number;
  targetUtilization: number;
  errorRate: number;
  horizonMonths: number;
  overrides: Record<Uuid, { replicas: number | null; capacityRps: number | null }>;
}
export interface ComponentCapacity {
  id: Uuid;
  name: string;
  arrivalRps: number;
  replicas: number;
  capacityPerInstance: number;
  source: 'MODEL' | 'OVERRIDE' | 'PARAMETER' | 'DERIVED';
  totalCapacity: number;
  utilization: number;
  recommendedReplicas: number;
  throughputRps: number;
  meanInstancesBusy: number;
  queueModel: 'APPLICABLE' | 'UNSTABLE';
  waitMs: number | null;
  responseMs: number | null;
  concurrentRequests: number | null;
}
export interface CapacityResult {
  entryRps: number;
  offeredRps: number;
  maxSustainableRps: number | null;
  bottleneckId: Uuid | null;
  components: ComponentCapacity[];
  queues: {
    queueId: Uuid;
    consumerId: Uuid | null;
    queue: string;
    consumer: string | null;
    arrivalRate: number;
    serviceRate: number;
    growthPerSecond: number;
    backlogPerHour: number;
    secondsUntilFull: number | null;
    recommendedConsumers: number;
  }[];
  network: {
    ingressMbps: number;
    egressMbps: number;
    messagingMbps: number;
    monthlyTransferGb: number;
  };
  storage: {
    monthlyGb: number;
    projection: { month: number; totalGb: number }[];
    monthsUntilFull: number | null;
  };
  scaling: { replicas: number; utilization: number; responseMs: number | null }[];
}
export interface CapacityPlan {
  id: Uuid;
  name: string;
  versionNumber: number | null;
  parameters: CapacityParameters;
  result: CapacityResult;
  createdAt: string;
}

export const COST_FIELDS = [
  'costPerHour',
  'hoursPerMonth',
  'storageGb',
  'costPerGbMonth',
  'transferGb',
  'costPerGbTransfer',
  'messagesMillions',
  'costPerMillionMessages',
  'managedServiceCost',
  'fixedCost',
  'variableCost',
] as const;
export type CostField = (typeof COST_FIELDS)[number];
export type CostItem = Partial<Record<CostField, number | null>> & { instances?: number | null };
export interface CostParameters {
  currency: string;
  sharedFixedCost: number;
  monthlyGrowthPercent: number;
  horizonMonths: number;
  items: Record<Uuid, CostItem>;
}
export interface CostResult {
  currency: string;
  monthly: number;
  annual: number;
  components: {
    id: Uuid;
    name: string;
    category: ComponentCategory;
    instances: number;
    total: number;
    percentage: number;
  }[];
  categories: { category: string; total: number; percentage: number }[];
  projection: { month: number; monthly: number; accumulated: number }[];
  scaling: { factor: number; monthly: number; increase: number }[];
  unpriced: Uuid[];
}
export interface CostEstimate {
  id: Uuid;
  projectId: Uuid;
  name: string;
  versionNumber: number | null;
  parameters: CostParameters;
  result: CostResult;
  createdAt: string;
}
export interface CostComparison {
  left: CostEstimate;
  right: CostEstimate;
  monthlyDifference: number;
  percentageDifference: number | null;
}

export type ComponentState = 'HEALTHY' | 'DEGRADED' | 'OVERLOADED' | 'UNAVAILABLE' | 'RECOVERING';
export const FAULT_TYPES = [
  'TRAFFIC_INCREASE',
  'TRAFFIC_SPIKE',
  'COMPONENT_DOWN',
  'LATENCY_INCREASE',
  'CPU_SATURATION',
  'MEMORY_SATURATION',
  'MESSAGE_ACCUMULATION',
  'CONSUMER_LOSS',
  'REPLICA_LOSS',
  'SCALE_OUT',
  'CACHE_DOWN',
  'CIRCUIT_OPEN',
  'RECOVER',
] as const;
export type FaultType = (typeof FAULT_TYPES)[number];
export interface Fault {
  type: FaultType;
  componentId: Uuid | null;
  atSecond: number;
  durationSeconds: number;
  magnitude: number;
}
export interface SimulationConfig {
  durationSeconds: number;
  baseRps: number;
  seed: number;
  jitterPercent: number;
  defaultCapacityRps: number | null;
  retriesEnabled: boolean;
  circuitBreakersEnabled: boolean;
  fallbacksEnabled: boolean;
  faults: Fault[];
}
export interface NodeFrame {
  state: ComponentState;
  rps: number;
  utilization: number | null;
  errorRate: number;
  latencyMs: number;
  backlog: number;
  replicas: number;
}
export interface Frame {
  second: number;
  requestRps: number;
  successRps: number;
  errorRate: number;
  latencyMs: number;
  backlog: number;
  nodes: Record<Uuid, NodeFrame>;
  affectedConnections: Uuid[];
  openBreakers: Uuid[];
}
export interface SimulationEvent {
  sequence: number;
  second: number;
  type: string;
  componentId: Uuid | null;
  connectionId: Uuid | null;
  from: ComponentState | null;
  to: ComponentState | null;
  detail: string | null;
}
export interface SimulationSummary {
  totalRequests: number;
  failedRequests: number;
  availability: number;
  peakErrorRate: number;
  averageLatencyMs: number;
  peakLatencyMs: number;
  maxBacklog: number;
  lostMessages: number;
  firstFailureSecond: number | null;
  recoverySeconds: number | null;
  affectedComponents: number;
  mostLoadedComponentId: Uuid | null;
  peakUtilization: number | null;
  worstStates: Record<Uuid, ComponentState>;
  processedEvents: number;
  truncatedEvents: number;
}
export type ExecutionStatus = 'RUNNING' | 'COMPLETED' | 'CANCELLED' | 'FAILED';
export interface Simulation {
  id: Uuid;
  projectId: Uuid;
  versionId: Uuid | null;
  versionNumber: number | null;
  scenarioId: Uuid | null;
  name: string;
  status: ExecutionStatus;
  config: SimulationConfig;
  summary: SimulationSummary | null;
  frames: Frame[] | null;
  durationMs: number | null;
  createdAt: string;
}
export interface Scenario {
  id: Uuid;
  name: string;
  config: SimulationConfig;
  updatedAt: string;
  revision: number;
}

export interface Version {
  id: Uuid;
  projectId: Uuid;
  number: number;
  name: string;
  description: string;
  restoredFrom: number | null;
  componentCount: number;
  createdAt: string;
}
export interface Modified {
  id: Uuid;
  name: string;
  changes: { property: string; before: unknown; after: unknown }[];
}
export interface ComparisonSide {
  version: Version | null;
  model: ArchitectureModel;
  score: ArchitectureScore;
  risks: Partial<Record<Severity, number>>;
  monthlyCost: number;
  maxSustainableRps: number | null;
}
export interface VersionComparison {
  before: ComparisonSide;
  after: ComparisonSide;
  diff: {
    addedComponents: ComponentNode[];
    removedComponents: ComponentNode[];
    modifiedComponents: Modified[];
    addedConnections: ConnectionEdge[];
    removedConnections: ConnectionEdge[];
    modifiedConnections: Modified[];
    unchanged: number;
  };
  resolvedRules: string[];
  introducedRules: string[];
}

export const DECISION_STATUSES = [
  'PROPOSED',
  'ACCEPTED',
  'REJECTED',
  'DEPRECATED',
  'SUPERSEDED',
] as const;
export type DecisionStatus = (typeof DECISION_STATUSES)[number];
export interface DecisionContent {
  context: string;
  problem: string;
  requirements: string;
  alternatives: { name: string; description: string }[];
  decision: string;
  justification: string;
  positiveConsequences: string[];
  negativeConsequences: string[];
  tradeOffs: string;
}
export interface Decision {
  id: Uuid;
  number: number;
  title: string;
  status: DecisionStatus;
  content: DecisionContent;
  componentIds: Uuid[];
  relatedIds: Uuid[];
  versionId: Uuid | null;
  aiSuggested: boolean;
  createdAt: string;
  updatedAt: string;
  revision: number;
}
export type DecisionInput = DecisionContent & {
  title: string;
  status: DecisionStatus;
  componentIds: Uuid[];
  relatedIds: Uuid[];
  versionId: Uuid | null;
  aiSuggested: boolean;
  revision: number;
};
export interface DecisionRevision {
  revision: number;
  title: string;
  status: DecisionStatus;
  content: DecisionContent;
  createdAt: string;
}
export interface DecisionDraft {
  title: string;
  content: DecisionContent;
  model: string;
}

export interface AiOptions {
  enabled: boolean;
  model: string;
  contextTokens: number;
  temperature: number;
  maxOutputTokens: number;
  timeoutSeconds: number;
}
export interface AiStatus {
  availability:
    'DISABLED_BY_ADMIN' | 'DISABLED_BY_USER' | 'UNREACHABLE' | 'MODEL_MISSING' | 'READY';
  options: AiOptions;
  lastResponseMs: number | null;
  lastPromptTokens: number | null;
  lastCompletionTokens: number | null;
  inferences: number;
  failures: number;
  busy: boolean;
}
export interface AiModel {
  name: string;
  sizeBytes: number;
  parameterSize: string | null;
  quantization: string | null;
}
export interface Conversation {
  id: Uuid;
  title: string;
  updatedAt: string;
}
export interface ChatMessage {
  id: Uuid;
  conversationId: Uuid;
  user: boolean;
  content: string;
  saved: boolean;
  complete: boolean;
  model: string | null;
  promptTokens: number | null;
  completionTokens: number | null;
  durationMs: number | null;
  createdAt: string;
}
export interface Answer {
  message: ChatMessage;
  referencedComponents: string[];
  invalidReferences: string[];
}
export type ExportFormat = 'json' | 'mermaid' | 'plantuml' | 'svg' | 'markdown';
