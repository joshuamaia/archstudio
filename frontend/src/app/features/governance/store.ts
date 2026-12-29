import { computed, inject, Injectable, signal } from '@angular/core';
import { Api } from '../../core/api/api';
import type {
  Architecture,
  Decision,
  GovernancePanel,
  Operator,
  ReviewTrigger,
  TraceMatrix,
} from '../../core/api/models';
import { I18n } from '../../core/i18n/i18n';
import { Loadable } from '../../shared/loadable';

export type GovernanceView = 'panel' | 'alerts' | 'trace' | 'matrix' | 'drift' | 'history';

export const adr = (n: number) => `ADR-${String(n).padStart(4, '0')}`;

/** State shared by the sections of the page. */
@Injectable()
export class GovernanceStore {
  private readonly api = inject(Api);
  private readonly i18n = inject(I18n);
  readonly projectId = signal('');
  readonly panel = new Loadable<GovernancePanel>();
  readonly matrix = new Loadable<TraceMatrix>();
  readonly architecture = new Loadable<Architecture>();

  private readonly decisions = computed(
    () => new Map(this.matrix.data()?.decisions.map((r) => [r.decision.id, r.decision])),
  );
  private readonly names = computed(
    () => new Map(this.architecture.data()?.components.map((c) => [c.id, c.name])),
  );

  open(projectId: string): void {
    this.projectId.set(projectId);
    this.refresh();
  }
  refresh(): void {
    const id = this.projectId();
    this.panel.load(this.api.governance(id));
    this.matrix.load(this.api.traceMatrix(id));
    this.architecture.load(this.api.architecture(id));
  }

  decision(id: string): Decision | undefined {
    return this.decisions().get(id);
  }
  titleOf(id: string): string {
    const d = this.decision(id);
    return d ? `${adr(d.number)} · ${d.title}` : this.i18n.t('analysis.removed');
  }
  nameOf = (id: string): string => this.names().get(id) ?? this.i18n.t('analysis.removed');
}

/** Condition of a trigger as a short sentence. */
export function describeTrigger(
  i18n: I18n,
  t: ReviewTrigger,
  nameOf: (id: string) => string,
): string {
  const where = t.targetId ? nameOf(t.targetId) : '';
  const subject =
    t.type === 'INDICATOR'
      ? i18n.dynamic(`indicator.${t.subject}`, t.subject ?? '')
      : t.type === 'PROPERTY'
        ? i18n.dynamic(`prop.${t.subject}`, t.subject ?? '')
        : i18n.label(t.type);
  if (t.type === 'SIMULATION') {
    const failing = t.conditionId ? nameOf(t.conditionId) : i18n.t('decisions.triggerAny');
    return `${where}: ${i18n.t('decisions.triggerWorst').toLowerCase()} ${i18n.label(t.value)} (${failing})`;
  }
  const rule = t.operator ? ` ${i18n.label(t.operator)} ${t.value}` : t.value ? ` ${t.value}` : '';
  return `${subject}${rule}${where ? ` — ${where}` : ''}`;
}

const SYMBOL: Record<string, Operator> = {
  '>': 'GT',
  '≥': 'GTE',
  '<': 'LT',
  '≤': 'LTE',
  '=': 'EQ',
  '≠': 'NEQ',
};
/** The server sends facts as language-neutral text, such as "> 1", "≤ DEGRADED" or "provider=cloud, replicas=3". */
export function describeRule(i18n: I18n, text: string | null): string {
  if (!text) {
    return '—';
  }
  // Names given by people are never touched: only codes that have a translation change.
  const word = (value: string) => i18n.dynamic(`enum.${value}`, value);
  const subject = (key: string) =>
    i18n.dynamic(`prop.${key}`, i18n.dynamic(`indicator.${key}`, key));
  const rule = /^(?:(\w+) )?([>≥<≤=≠]) (.+)$/.exec(text);
  if (rule) {
    return `${rule[1] ? `${subject(rule[1])} ` : ''}${i18n.label(SYMBOL[rule[2]])} ${word(rule[3])}`;
  }
  return text
    .split(', ')
    .map((part) => {
      const [, key, value] = /^(\w+)=(.*)$/.exec(part) ?? [];
      return key ? `${subject(key)}: ${word(value)}` : word(part);
    })
    .join(', ');
}
