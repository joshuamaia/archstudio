import { computed, inject, Injectable, signal } from '@angular/core';
import { Api } from '../../core/api/api';
import type {
  Architecture,
  BlastRadius,
  Pattern,
  PatternInfo,
  Policy,
  ResilienceOverview,
  Simulation,
  SimulationConfig,
  Version,
} from '../../core/api/models';
import { I18n } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { Loadable } from '../../shared/loadable';
import { newFault, simulable } from '../simulation/fault-list';
import { SimulationRun } from '../simulation/run';

export type StudioView = 'dependencies' | 'failure' | 'mechanisms' | 'comparison';

const DEFAULTS: SimulationConfig = {
  durationSeconds: 60,
  baseRps: 100,
  seed: 42,
  jitterPercent: 0,
  defaultCapacityRps: null,
  retriesEnabled: true,
  circuitBreakersEnabled: true,
  fallbacksEnabled: true,
  faults: [],
  explicitPatterns: true,
};

export const samePolicy = (a: Policy, b: Policy) =>
  a.pattern === b.pattern && a.targetId === b.targetId;

/** State shared by the sections of the studio: a failure prepared in one is compared in another. */
@Injectable()
export class Studio {
  private readonly api = inject(Api);
  private readonly i18n = inject(I18n);
  private readonly notifier = inject(Notifier);
  readonly run = inject(SimulationRun);

  readonly projectId = signal('');
  readonly view = signal<StudioView>('dependencies');
  readonly architecture = new Loadable<Architecture>();
  readonly overview = new Loadable<ResilienceOverview>();
  readonly patterns = new Loadable<PatternInfo[]>();
  readonly history = new Loadable<Simulation[]>();
  readonly versions = new Loadable<Version[]>();
  readonly impact = new Loadable<BlastRadius>();
  readonly config = signal<SimulationConfig>(DEFAULTS);
  readonly name = signal('');
  /** Recommended mechanisms chosen to be tried virtually. */
  readonly selected = signal<Policy[]>([]);

  private readonly names = computed(() => {
    const a = this.architecture.data();
    const names = new Map(a?.components.map((c) => [c.id, c.name]));
    a?.connections.forEach((e) =>
      names.set(e.id, `${names.get(e.sourceId)} → ${names.get(e.targetId)}`),
    );
    return names;
  });

  open(projectId: string): void {
    this.projectId.set(projectId);
    this.patterns.load(this.api.patterns());
    this.history.load(this.api.simulations(projectId));
    this.versions.load(this.api.versions(projectId));
    this.refresh();
  }
  refresh(): void {
    this.architecture.load(this.api.architecture(this.projectId()), (a) => {
      // The comparison needs a failure too, even when it is the first section to be opened.
      const target = a.components.find((c) => c.category === 'DATA') ?? simulable(a).components[0];
      if (target && !this.config().faults.length) {
        this.set({ faults: [{ ...newFault('COMPONENT_DOWN', a), componentId: target.id }] });
      }
    });
    this.overview.load(this.api.resilience(this.projectId()));
  }

  nameOf = (id: string): string => this.names().get(id) ?? this.i18n.t('analysis.removed');

  set(change: Partial<SimulationConfig>): void {
    this.config.update((c) => ({ ...c, ...change }));
  }

  start(): void {
    this.impact.data.set(undefined);
    this.selected.set([]);
    const { projectId, run } = this;
    run.start(projectId(), this.name(), this.config(), null, () => {
      this.history.retry();
      this.loadImpact();
    });
  }
  openRun(id: string): void {
    this.impact.data.set(undefined);
    this.selected.set([]);
    this.run.open(this.projectId(), id, (s) => {
      this.config.set(s.config);
      this.name.set(s.name);
      this.loadImpact();
    });
  }
  private loadImpact(): void {
    const done = this.run.finished();
    if (done) {
      this.impact.load(this.api.impact(this.projectId(), done.id));
    }
  }

  toggle(policy: Policy): void {
    this.selected.update((all) =>
      all.some((p) => samePolicy(p, policy))
        ? all.filter((p) => !samePolicy(p, policy))
        : [...all, policy],
    );
  }
  isSelected(policy: Policy): boolean {
    return this.selected().some((p) => samePolicy(p, policy));
  }

  /** Writes mechanisms into the diagram. The server refuses it when somebody changed the diagram meanwhile. */
  apply(policies: Policy[], done: () => void): void {
    this.notifier.confirm(
      'action.apply',
      this.i18n.t('resilience.applyConfirm', { n: policies.length }),
      () =>
        this.api
          .configurePolicies(this.projectId(), policies, this.architecture.data()!.revision)
          .subscribe({
            next: () => {
              this.notifier.success('resilience.applied');
              this.refresh();
              done();
            },
            error: this.notifier.failure,
          }),
    );
  }

  describe(p: Policy): string {
    const values = Object.entries(p.parameters)
      .filter(([, v]) => typeof v !== 'boolean')
      .map(([k, v]) => `${this.i18n.dynamic(`prop.${k}`, k)}: ${this.value(v)}`);
    return values.join(' · ');
  }
  private value(v: string | number | boolean): string {
    return typeof v === 'number' ? this.i18n.number(v, 2) : this.i18n.label(String(v));
  }
  applicable(id: string): Pattern[] {
    return this.overview.data()?.applicable[id] ?? [];
  }
}
