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
  governance: {
    projects: number;
    resilience: number | null;
    governance: number | null;
    drift: number | null;
    openAlerts: number;
    pendingReviews: number;
    attention: {
      projectId: Uuid;
      name: string;
      resilience: number | null;
      governance: number | null;
      drift: number;
      openAlerts: number;
      pendingReviews: number;
    }[];
  };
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
  'CONNECTION_TIMEOUT',
  'NETWORK_PARTITION',
  'ZONE_DOWN',
  'REGION_DOWN',
  'PROCESSING_FAILURE',
] as const;
export type FaultType = (typeof FAULT_TYPES)[number];
export interface Fault {
  type: FaultType;
  componentId: Uuid | null;
  atSecond: number;
  durationSeconds: number;
  magnitude: number;
  connectionId?: Uuid | null;
  /** Name of a zone or region. */
  location?: string | null;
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
  /** Mechanisms only act when the diagram declares them. Older simulations did not have this. */
  explicitPatterns?: boolean;
}
/** From the least to the most serious. */
export const IMPACT_LEVELS = [
  'OPERATIONAL',
  'UNDETERMINED',
  'DEGRADED',
  'HIGH_RISK',
  'UNAVAILABLE',
] as const;
export type ImpactLevel = (typeof IMPACT_LEVELS)[number];
export interface NodeFrame {
  state: ComponentState;
  rps: number;
  utilization: number | null;
  errorRate: number;
  latencyMs: number;
  backlog: number;
  replicas: number;
  level?: ImpactLevel | null;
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
  worstLevels?: Record<Uuid, ImpactLevel> | null;
  deadLettered?: number | null;
  duplicates?: number | null;
  rejectedRequests?: number | null;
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

// Resilience
export const PATTERNS = [
  'CIRCUIT_BREAKER',
  'RETRY',
  'TIMEOUT',
  'BULKHEAD',
  'FALLBACK',
  'DEAD_LETTER_QUEUE',
  'RATE_LIMITING',
  'LOAD_BALANCING',
  'REPLICATION',
  'FAILOVER',
  'CACHE',
  'IDEMPOTENCY',
  'HEALTH_CHECK',
  'AUTOSCALING',
  'BACKPRESSURE',
] as const;
export type Pattern = (typeof PATTERNS)[number];
export interface PatternInfo {
  pattern: Pattern;
  scope: 'COMPONENT' | 'CONNECTION';
  defaults: Properties;
}
export interface Policy {
  pattern: Pattern;
  targetId: Uuid;
  enabled: boolean;
  parameters: Properties;
}
export type Concern =
  | 'SINGLE_POINT_OF_FAILURE'
  | 'IN_CYCLE'
  | 'EXCESSIVE_COUPLING'
  | 'NO_REDUNDANCY'
  | 'CONCENTRATION'
  | 'MISSING_RECOVERY';
export interface ComponentDependencies {
  componentId: Uuid;
  dependencies: Uuid[];
  dependents: Uuid[];
  transitiveDependencies: Uuid[];
  transitiveDependents: Uuid[];
  hardDependents: Uuid[];
  synchronousIn: number;
  synchronousOut: number;
  asynchronousIn: number;
  asynchronousOut: number;
  instability: number | null;
  redundant: boolean;
  critical: boolean;
  concerns: Concern[];
  missing: string[];
}
export const INDICATORS = [
  'resilience',
  'faultTolerance',
  'redundancy',
  'recoveryReadiness',
  'dependencyRisk',
  'blastRadius',
  'cascadingRisk',
] as const;
export type Indicator = (typeof INDICATORS)[number];
export type Indicators = Record<Indicator | 'confidence', number>;
export interface ResilienceOverview {
  dependencies: {
    components: ComponentDependencies[];
    cycles: { componentIds: Uuid[]; synchronous: boolean }[];
    chains: { componentIds: Uuid[]; hops: number }[];
    cascades: { originId: Uuid; affectedIds: Uuid[]; share: number }[];
    synchronousConnections: number;
    asynchronousConnections: number;
  };
  indicators: Indicators;
  policies: Policy[];
  applicable: Record<Uuid, Pattern[]>;
}
export interface BlastRadius {
  originIds: Uuid[];
  originConnections: Uuid[];
  directIds: Uuid[];
  indirectIds: Uuid[];
  impactedShare: number;
  levels: Record<Uuid, ImpactLevel>;
  firstImpact: Record<Uuid, number>;
  flows: {
    name: string;
    derived: boolean;
    level: ImpactLevel;
    componentIds: Uuid[];
    causes: Uuid[];
  }[];
  paths: Uuid[][];
  protections: { pattern: Pattern; targetId: Uuid; acted: boolean }[];
  risks: { type: string; componentIds: Uuid[]; value: number | null }[];
  recommendations: { policy: Policy; reason: string; priority: number }[];
  names: Record<Uuid, string>;
}
export interface Variant {
  versionId: Uuid | null;
  withoutMechanisms: boolean;
  policies: Policy[];
}
export interface ImpactSide {
  variant: Variant;
  versionNumber: number | null;
  summary: SimulationSummary;
  impact: BlastRadius;
  indicators: Indicators;
}
export interface ImpactComparison {
  id: Uuid;
  name: string;
  config: SimulationConfig;
  left: ImpactSide;
  right: ImpactSide;
  createdAt: string;
}

export const DECISION_STATUSES = [
  'DRAFT',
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
  assumptions: string[];
  constraints: string[];
  evidence: string[];
  validationCriteria: string[];
}
export const LINK_TYPES = [
  'CONNECTION',
  'VERSION',
  'BOUNDED_CONTEXT',
  'ENVIRONMENT',
  'TECHNOLOGY',
  'PATTERN',
  'BUSINESS_FLOW',
] as const;
export type LinkType = (typeof LINK_TYPES)[number];
export interface DecisionLink {
  type: LinkType;
  targetId: Uuid | null;
  value: string | null;
}
export const TRIGGER_TYPES = [
  'INSTANCES',
  'TECHNOLOGY_CHANGED',
  'COMPONENT_REMOVED',
  'DEPENDENCY_ADDED',
  'PROTOCOL_CHANGED',
  'COMMUNICATION_STYLE_CHANGED',
  'DATABASE_CHANGED',
  'SCALING_STRATEGY_CHANGED',
  'SERVICE_ADDED',
  'PROVIDER_CHANGED',
  'REQUIREMENTS_CHANGED',
  'NEW_SINGLE_POINT_OF_FAILURE',
  'COUPLING',
  'PROPERTY',
  'INDICATOR',
  'ASSUMPTION_EXPIRED',
  'REVIEW_DATE',
  'SIMULATION',
] as const;
export type TriggerType = (typeof TRIGGER_TYPES)[number];
export const OPERATORS = ['GT', 'GTE', 'LT', 'LTE', 'EQ', 'NEQ'] as const;
export type Operator = (typeof OPERATORS)[number];
export interface ReviewTrigger {
  id: Uuid | null;
  type: TriggerType;
  targetId: Uuid | null;
  subject: string | null;
  conditionId: Uuid | null;
  operator: Operator | null;
  value: string | null;
  severity: Severity;
  strict: boolean;
  note: string;
}
export type ReviewState = 'UP_TO_DATE' | 'REVIEW_REQUIRED' | 'UNDER_REVIEW' | 'POTENTIAL_CONFLICT';
export interface DecisionGovernance {
  owners: string[];
  decidedOn: string | null;
  lastReviewedOn: string | null;
  links: DecisionLink[];
  triggers: ReviewTrigger[];
  supersededById: Uuid | null;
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
  governance: DecisionGovernance;
  reviewState: ReviewState;
}
export type DecisionInput = DecisionContent & {
  owners: string[];
  decidedOn: string | null;
  lastReviewedOn: string | null;
  links: DecisionLink[];
  triggers: ReviewTrigger[];
  changeReason: string;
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
  governance: DecisionGovernance | null;
  changeReason: string | null;
}

// Governance
export interface Evidence {
  expected: string | null;
  observed: string | null;
  componentIds: Uuid[];
  connectionIds: Uuid[];
  names: Record<Uuid, string>;
  simulationId: Uuid | null;
  simulationName: string | null;
  referenceVersion: number | null;
}
export type Classification = 'INCOMPATIBLE' | 'NEEDS_EVALUATION';
export const RESOLUTIONS = [
  'DECISION_CONFIRMED',
  'DECISION_UPDATED',
  'DECISION_REPLACED',
  'ARCHITECTURE_FIXED',
  'RISK_ACCEPTED',
  'FALSE_POSITIVE',
] as const;
export type Resolution = (typeof RESOLUTIONS)[number];
export interface ReviewAlert {
  id: Uuid;
  decisionId: Uuid;
  triggerId: Uuid | null;
  triggerType: TriggerType;
  source: string;
  severity: Severity;
  classification: Classification;
  status: 'OPEN' | 'ACKNOWLEDGED' | 'RESOLVED' | 'DISMISSED' | 'CLEARED';
  evidence: Evidence;
  firstSeenAt: string;
  lastSeenAt: string;
  closedAt: string | null;
  resolution: Resolution | null;
  note: string;
}
export interface GovernanceMetrics {
  decisions: number;
  byStatus: Partial<Record<DecisionStatus, number>>;
  pendingReview: number;
  potentialConflicts: number;
  documentationCoverage: number;
  criticalCoverage: number | null;
  criticalWithoutDecision: Uuid[];
  alertsBySeverity: Partial<Record<Severity, number>>;
  driftScore: number;
  governanceScore: number | null;
  resilience: Indicators | null;
}
export interface GovernancePanel {
  metrics: GovernanceMetrics;
  alerts: ReviewAlert[];
  history: {
    id: Uuid;
    versionNumber: number;
    source: string;
    metrics: GovernanceMetrics;
    createdAt: string;
  }[];
}
export interface Hit {
  triggerId: Uuid | null;
  type: TriggerType;
  severity: Severity;
  classification: Classification;
  evidence: Evidence;
}
export interface DriftReport {
  referenceVersionId: Uuid | null;
  referenceVersion: number | null;
  diff: VersionComparison['diff'];
  score: number;
  decisions: {
    decisionId: Uuid;
    number: number;
    title: string;
    changedIds: Uuid[];
    hits: Hit[];
  }[];
  changesWithoutDecision: Uuid[];
  names: Record<Uuid, string>;
}
export interface MatrixRow {
  decision: Decision;
  referenceVersion: number | null;
  componentIds: Uuid[];
  connectionIds: Uuid[];
  risks: { ruleId: string; name: string; severity: Severity }[];
  alerts: ReviewAlert[];
  gaps: string[];
}
export interface MatrixComponent {
  componentId: Uuid;
  name: string;
  type: string;
  technology: string | null;
  criticality: string | null;
  critical: boolean;
  decisionIds: Uuid[];
}
export interface DecisionConflict {
  firstId: Uuid;
  secondId: Uuid;
  componentId: Uuid;
  type: TriggerType;
  subject: string | null;
  firstRule: string;
  secondRule: string;
}
export interface TraceMatrix {
  decisions: MatrixRow[];
  components: MatrixComponent[];
  conflicts: DecisionConflict[];
}
export interface GovernanceEvent {
  id: Uuid;
  decisionId: Uuid;
  alertId: Uuid | null;
  type: string;
  note: string;
  createdAt: string;
}
export interface DecisionEvidence {
  id: Uuid;
  decisionId: Uuid;
  simulationId: Uuid;
  outcome: 'CONFIRMED' | 'VIOLATED' | 'INCONCLUSIVE';
  evidence: Evidence;
  createdAt: string;
}
export interface DemoScenario {
  id: string;
  name: string;
  description: string;
  hint: string;
}
/** Stored results that a question to the advisor is about. */
export interface AdvisorFocus {
  simulationId?: Uuid | null;
  comparisonId?: Uuid | null;
  decisionId?: Uuid | null;
  governance?: boolean;
}
export interface TriggerDraft {
  triggers: ReviewTrigger[];
  discarded: number;
  model: string;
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
