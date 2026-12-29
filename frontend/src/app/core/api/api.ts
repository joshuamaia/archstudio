import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { EventStream, ServerEvent } from './event-stream';
import * as m from './models';

const BASE = '/api/v1';

/** Typed client of the REST API. It holds no state. */
@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);
  private readonly stream = inject(EventStream);

  private get<T>(
    path: string,
    params?: Record<string, string | number | boolean | null | undefined>,
  ): Observable<T> {
    let query = new HttpParams();
    for (const [key, value] of Object.entries(params ?? {})) {
      if (value !== null && value !== undefined && value !== '') {
        query = query.set(key, value);
      }
    }
    return this.http.get<T>(BASE + path, { params: query });
  }
  private post<T>(path: string, body: unknown = {}): Observable<T> {
    return this.http.post<T>(BASE + path, body);
  }
  private put<T>(path: string, body: unknown): Observable<T> {
    return this.http.put<T>(BASE + path, body);
  }
  private text(path: string): Observable<string> {
    return this.http.get(BASE + path, { responseType: 'text' });
  }
  private delete(path: string): Observable<void> {
    return this.http.delete<void>(BASE + path);
  }

  dashboard = () => this.get<m.Dashboard>('/dashboard');

  // Projects
  projects = (query: m.ProjectQuery) => this.get<m.Page<m.Project>>('/projects', { ...query });
  project = (id: string) => this.get<m.Project>(`/projects/${id}`);
  createProject = (input: m.ProjectInput) => this.post<m.Project>('/projects', input);
  updateProject = (id: string, input: m.ProjectInput) =>
    this.put<m.Project>(`/projects/${id}`, input);
  duplicateProject = (id: string, name: string) =>
    this.post<m.Project>(`/projects/${id}/duplicate`, { name });
  setFavorite = (id: string, value: boolean) =>
    this.put<m.Project>(`/projects/${id}/favorite`, { value });
  setArchived = (id: string, value: boolean) =>
    this.put<m.Project>(`/projects/${id}/archived`, { value });
  deleteProject = (id: string) => this.delete(`/projects/${id}`);

  // Designer
  architecture = (id: string) => this.get<m.Architecture>(`/projects/${id}/architecture`);
  saveArchitecture = (id: string, revision: number, model: m.ArchitectureModel) =>
    this.put<{ revision: number; updatedAt: string }>(`/projects/${id}/architecture`, {
      revision,
      ...model,
    });

  // Catalogue and templates
  catalog = () => this.get<m.Catalog>('/component-catalog');
  saveCustomComponent = (type: string | null, input: m.CustomComponentInput) =>
    type
      ? this.put<m.ComponentType>(`/component-catalog/${type}`, input)
      : this.post<m.ComponentType>('/component-catalog', input);
  deleteCustomComponent = (type: string) => this.delete(`/component-catalog/${type}`);
  templates = () => this.get<m.TemplateSummary[]>('/templates');
  template = (id: string) => this.get<m.Template>(`/templates/${id}`);

  // Analysis and score
  runAnalysis = (id: string, versionId?: string | null): Observable<ServerEvent> =>
    this.stream.post(
      `${BASE}/projects/${id}/analysis/stream${versionId ? `?versionId=${versionId}` : ''}`,
      {},
    );
  latestAnalysis = (id: string) => this.get<m.Analysis | null>(`/projects/${id}/analysis/latest`);
  analyses = (id: string) => this.get<m.AnalysisSummary[]>(`/projects/${id}/analysis`);
  analysis = (id: string, analysisId: string) =>
    this.get<m.Analysis>(`/projects/${id}/analysis/${analysisId}`);
  rules = () => this.get<m.Rule[]>('/analysis-rules');
  saveRule = (rule: m.Rule) =>
    this.put<m.Rule>(`/analysis-rules/${rule.id}`, {
      enabled: rule.enabled,
      severityOverride: rule.severityOverride,
      parameters: rule.parameters,
      revision: rule.revision,
    });
  scores = (id: string) => this.get<m.Score[]>(`/projects/${id}/scores`);
  weights = () => this.get<m.ScoreWeights>('/settings/score-weights');
  saveWeights = (weights: m.ScoreWeights) =>
    this.put<m.ScoreWeights>('/settings/score-weights', weights);

  // Capacity and costs
  previewCapacity = (id: string, parameters: m.CapacityParameters) =>
    this.post<m.CapacityResult>(`/projects/${id}/capacity-plans/preview`, { parameters });
  capacityPlans = (id: string) => this.get<m.CapacityPlan[]>(`/projects/${id}/capacity-plans`);
  saveCapacityPlan = (id: string, name: string, parameters: m.CapacityParameters) =>
    this.post<m.CapacityPlan>(`/projects/${id}/capacity-plans`, { name, parameters });
  deleteCapacityPlan = (id: string, plan: string) =>
    this.delete(`/projects/${id}/capacity-plans/${plan}`);
  previewCosts = (id: string, parameters: m.CostParameters) =>
    this.post<m.CostResult>(`/projects/${id}/cost-estimates/preview`, { parameters });
  costEstimates = (id: string) => this.get<m.CostEstimate[]>(`/projects/${id}/cost-estimates`);
  saveCostEstimate = (
    id: string,
    name: string,
    versionId: string | null,
    parameters: m.CostParameters,
  ) => this.post<m.CostEstimate>(`/projects/${id}/cost-estimates`, { name, versionId, parameters });
  deleteCostEstimate = (id: string, estimate: string) =>
    this.delete(`/projects/${id}/cost-estimates/${estimate}`);
  compareCosts = (left: string, right: string) =>
    this.get<m.CostComparison>('/cost-estimates/compare', { left, right });

  // Simulation
  simulate = (
    id: string,
    name: string,
    config: m.SimulationConfig,
    scenarioId: string | null,
  ): Observable<ServerEvent> =>
    this.stream.post(`${BASE}/projects/${id}/simulations`, { name, config, scenarioId });
  simulations = (id: string) => this.get<m.Simulation[]>(`/projects/${id}/simulations`);
  simulation = (id: string, execution: string) =>
    this.get<m.Simulation>(`/projects/${id}/simulations/${execution}`);
  simulationEvents = (id: string, execution: string) =>
    this.get<m.SimulationEvent[]>(`/projects/${id}/simulations/${execution}/events`);
  cancelSimulation = (id: string, execution: string) =>
    this.post<void>(`/projects/${id}/simulations/${execution}/cancel`);
  deleteSimulation = (id: string, execution: string) =>
    this.delete(`/projects/${id}/simulations/${execution}`);
  scenarios = (id: string) => this.get<m.Scenario[]>(`/projects/${id}/simulations/scenarios`);
  saveScenario = (
    id: string,
    scenario: { id: string | null; name: string; config: m.SimulationConfig; revision: number },
  ) =>
    scenario.id
      ? this.put<m.Scenario>(`/projects/${id}/simulations/scenarios/${scenario.id}`, scenario)
      : this.post<m.Scenario>(`/projects/${id}/simulations/scenarios`, scenario);
  deleteScenario = (id: string, scenario: string) =>
    this.delete(`/projects/${id}/simulations/scenarios/${scenario}`);

  // Versions
  versions = (id: string) => this.get<m.Version[]>(`/projects/${id}/versions`);
  publishVersion = (id: string, name: string, description: string) =>
    this.post<m.Version>(`/projects/${id}/versions`, { name, description });
  restoreVersion = (id: string, version: string, description: string) =>
    this.post<m.Version>(`/projects/${id}/versions/${version}/restore`, { description });
  duplicateVersion = (id: string, version: string, projectName: string) =>
    this.post<{ projectId: string }>(`/projects/${id}/versions/${version}/duplicate`, {
      projectName,
    });
  compareVersions = (id: string, from: string | null, to: string | null) =>
    this.get<m.VersionComparison>(`/projects/${id}/versions/compare`, { from, to });

  // Decisions
  decisions = (id: string, q = '', status = '') =>
    this.get<m.Decision[]>(`/projects/${id}/decisions`, { q, status });
  saveDecision = (id: string, decision: string | null, input: m.DecisionInput) =>
    decision
      ? this.put<m.Decision>(`/projects/${id}/decisions/${decision}`, input)
      : this.post<m.Decision>(`/projects/${id}/decisions`, input);
  deleteDecision = (id: string, decision: string) =>
    this.delete(`/projects/${id}/decisions/${decision}`);
  decisionHistory = (id: string, decision: string) =>
    this.get<m.DecisionRevision[]>(`/projects/${id}/decisions/${decision}/history`);
  decisionMarkdown = (id: string, decision: string) =>
    this.http.get(`${BASE}/projects/${id}/decisions/${decision}/markdown`, {
      responseType: 'text',
    });

  supersedeDecision = (id: string, decision: string, replacementId: string, reason: string) =>
    this.post<m.Decision>(`/projects/${id}/decisions/${decision}/supersede`, {
      replacementId,
      reason,
    });

  // Resilience
  patterns = () => this.get<m.PatternInfo[]>('/resilience-patterns');
  resilience = (id: string, versionId: string | null = null) =>
    this.get<m.ResilienceOverview>(`/projects/${id}/resilience`, { versionId });
  configurePolicies = (id: string, policies: m.Policy[], revision: number) =>
    this.put<{ revision: number }>(`/projects/${id}/resilience/policies`, { policies, revision });
  impact = (id: string, execution: string) =>
    this.get<m.BlastRadius>(`/projects/${id}/resilience/impact/${execution}`);
  impactReport = (id: string, execution: string) =>
    this.text(`/projects/${id}/resilience/impact/${execution}/markdown`);
  compareImpact = (
    id: string,
    name: string,
    config: m.SimulationConfig,
    left: m.Variant,
    right: m.Variant,
  ) =>
    this.post<m.ImpactComparison>(`/projects/${id}/resilience/comparisons`, {
      name,
      config,
      left,
      right,
    });
  impactComparisons = (id: string) =>
    this.get<m.ImpactComparison[]>(`/projects/${id}/resilience/comparisons`);
  impactComparisonReport = (id: string, comparison: string) =>
    this.text(`/projects/${id}/resilience/comparisons/${comparison}/markdown`);
  deleteImpactComparison = (id: string, comparison: string) =>
    this.delete(`/projects/${id}/resilience/comparisons/${comparison}`);

  // Governance
  governance = (id: string) => this.get<m.GovernancePanel>(`/projects/${id}/governance`);
  evaluateGovernance = (id: string) =>
    this.post<m.GovernanceMetrics>(`/projects/${id}/governance/evaluations`);
  drift = (id: string, versionId: string | null = null) =>
    this.get<m.DriftReport>(`/projects/${id}/governance/drift`, { versionId });
  traceMatrix = (id: string) => this.get<m.TraceMatrix>(`/projects/${id}/governance/matrix`);
  alerts = (id: string, decisionId: string | null = null, onlyOpen = false) =>
    this.get<m.ReviewAlert[]>(`/projects/${id}/governance/alerts`, { decisionId, onlyOpen });
  acknowledgeAlert = (id: string, alert: string) =>
    this.post<m.ReviewAlert>(`/projects/${id}/governance/alerts/${alert}/acknowledge`);
  closeAlert = (id: string, alert: string, resolution: m.Resolution, note: string) =>
    this.post<m.ReviewAlert>(`/projects/${id}/governance/alerts/${alert}/close`, {
      resolution,
      note,
    });
  governanceEvents = (id: string, decisionId: string | null = null, limit = 100) =>
    this.get<m.GovernanceEvent[]>(`/projects/${id}/governance/events`, { decisionId, limit });
  startReview = (id: string, decision: string, note = '') =>
    this.post<m.Decision>(`/projects/${id}/decisions/${decision}/review/start`, { note });
  completeReview = (id: string, decision: string, resolution: m.Resolution, note: string) =>
    this.post<m.Decision>(`/projects/${id}/decisions/${decision}/review/complete`, {
      resolution,
      note,
    });
  decisionEvidence = (id: string, decision: string) =>
    this.get<m.DecisionEvidence[]>(`/projects/${id}/decisions/${decision}/evidence`);

  // Demonstrations
  demoScenarios = () => this.get<m.DemoScenario[]>('/demo-scenarios');
  createDemo = (id: string) => this.post<{ projectId: string }>(`/demo-scenarios/${id}`);

  // Architecture as code
  export = (id: string, format: m.ExportFormat, versionId: string | null = null) =>
    this.http.get(`${BASE}/projects/${id}/export`, {
      params: versionId ? { format, versionId } : { format },
      responseType: 'text',
    });
  import = (document: string) =>
    this.http.post<{ projectId: string }>(`${BASE}/projects/import`, document, {
      headers: { 'Content-Type': 'application/json' },
    });

  // AI advisor
  ask = (
    id: string,
    question: string,
    conversationId: string | null,
    focus?: m.AdvisorFocus,
  ): Observable<ServerEvent> =>
    this.stream.post(`${BASE}/projects/${id}/advisor`, {
      question,
      conversationId,
      ...(focus ? { focus: { governance: false, ...focus } } : {}),
    });
  suggestTriggers = (id: string, decision: string): Observable<ServerEvent> =>
    this.stream.post(`${BASE}/projects/${id}/advisor/trigger-draft/${decision}`, {});
  draftDecision = (id: string, topic: string): Observable<ServerEvent> =>
    this.stream.post(`${BASE}/projects/${id}/advisor/decision-draft`, { topic });
  conversations = (id: string) =>
    this.get<m.Conversation[]>(`/projects/${id}/advisor/conversations`);
  messages = (id: string, conversation: string) =>
    this.get<m.ChatMessage[]>(`/projects/${id}/advisor/conversations/${conversation}`);
  deleteConversation = (id: string, conversation: string) =>
    this.delete(`/projects/${id}/advisor/conversations/${conversation}`);
  savedMessages = (id: string) => this.get<m.ChatMessage[]>(`/projects/${id}/advisor/saved`);
  saveMessage = (id: string, message: string, value: boolean) =>
    this.put<m.ChatMessage>(`/projects/${id}/advisor/messages/${message}/saved`, { value });
  aiStatus = () => this.get<m.AiStatus>('/ai/status');
  aiModels = () => this.get<m.AiModel[]>('/ai/models');
  aiTest = () =>
    this.post<{ answer: string; durationMs: number; completionTokens: number | null }>('/ai/test');
  saveAiOptions = (options: m.AiOptions) => this.put<m.AiOptions>('/settings/ai', options);
}
