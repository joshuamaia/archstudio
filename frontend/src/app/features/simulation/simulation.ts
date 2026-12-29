import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api/api';
import {
  Architecture,
  Frame,
  Scenario,
  Simulation,
  SimulationConfig,
  SimulationEvent,
} from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { Notifier } from '../../core/notifier';
import { axes, Chart, ChartTokens, legend } from '../../shared/charts/chart';
import { Diagram, NodeMark } from '../../shared/diagram/diagram';
import { Loadable } from '../../shared/loadable';
import { Badge, EmptyView, STATE_STYLE, StatusView } from '../../shared/ui/ui';
import { FaultList, newFault } from './fault-list';
import { SimulationPlayer } from './player';
import { describeEvent, SimulationRun } from './run';

const DEFAULTS: SimulationConfig = {
  durationSeconds: 90,
  baseRps: 100,
  seed: 42,
  jitterPercent: 5,
  defaultCapacityRps: null,
  retriesEnabled: true,
  circuitBreakersEnabled: true,
  fallbacksEnabled: true,
  faults: [],
  explicitPatterns: true,
};

@Component({
  selector: 'app-simulation',
  imports: [
    RouterLink,
    TranslatePipe,
    LabelPipe,
    Chart,
    Diagram,
    Badge,
    StatusView,
    EmptyView,
    FaultList,
  ],
  providers: [SimulationPlayer, SimulationRun],
  templateUrl: './simulation.html',
  styleUrl: './simulation.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SimulationPage {
  readonly projectId = input.required<string>();
  /** Query parameter: execution to open. */
  readonly run = input<string>();

  protected readonly i18n = inject(I18n);
  protected readonly player = inject(SimulationPlayer);
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  protected readonly simulation = inject(SimulationRun);

  protected readonly speeds = [1, 2, 4, 10, 30];
  protected readonly architecture = new Loadable<Architecture>();
  protected readonly history = new Loadable<Simulation[]>();
  protected readonly scenarios = new Loadable<Scenario[]>();
  protected readonly config = signal<SimulationConfig>(DEFAULTS);
  protected readonly name = signal('');
  protected readonly scenario = signal<Scenario | null>(null);
  protected readonly running = this.simulation.running;
  protected readonly execution = this.simulation.execution;
  protected readonly compared = signal<Simulation | null>(null);

  constructor() {
    effect(() => {
      const id = this.projectId();
      untracked(() => {
        this.architecture.load(this.api.architecture(id), (a) => this.suggest(a));
        this.history.load(this.api.simulations(id));
        this.scenarios.load(this.api.scenarios(id));
      });
    });
    effect(() => {
      const run = this.run();
      if (run) {
        untracked(() => this.open(run));
      }
    });
  }

  /** Starts with a useful experiment: the most important data store stops. */
  private suggest(a: Architecture): void {
    const store = a.components.find((c) => c.category === 'DATA') ?? a.components.at(-1);
    if (store && !this.config().faults.length) {
      this.config.update((c) => ({
        ...c,
        faults: [
          {
            type: 'COMPONENT_DOWN',
            componentId: store.id,
            atSecond: 20,
            durationSeconds: 25,
            magnitude: 0,
          },
        ],
      }));
    }
  }

  protected set(change: Partial<SimulationConfig>): void {
    this.config.update((c) => ({ ...c, ...change }));
  }
  protected setNumber(
    key: 'durationSeconds' | 'baseRps' | 'seed' | 'jitterPercent' | 'defaultCapacityRps',
    field: HTMLInputElement,
  ): void {
    if (field.validity.valid) {
      this.set({ [key]: field.value === '' ? null : field.valueAsNumber });
    }
  }
  protected addFault(): void {
    this.set({
      faults: [
        ...this.config().faults,
        newFault('TRAFFIC_SPIKE', this.architecture.data()!, 10, 15),
      ],
    });
  }

  protected start(): void {
    this.compared.set(null);
    this.simulation.start(
      this.projectId(),
      this.name(),
      this.config(),
      this.scenario()?.id ?? null,
      () => this.history.retry(),
    );
  }
  protected cancel(): void {
    this.simulation.cancel(this.projectId());
  }
  protected open(id: string): void {
    this.simulation.open(this.projectId(), id, (s) => this.config.set(s.config));
  }
  protected compare(id: string): void {
    if (!id) {
      this.compared.set(null);
      return;
    }
    this.api
      .simulation(this.projectId(), id)
      .subscribe({ next: (s) => this.compared.set(s), error: this.notifier.failure });
  }
  protected remove(s: Simulation): void {
    this.api
      .deleteSimulation(this.projectId(), s.id)
      .subscribe({ next: () => this.history.retry(), error: this.notifier.failure });
  }
  protected saveScenario(): void {
    const s = this.scenario();
    this.api
      .saveScenario(this.projectId(), {
        id: s?.id ?? null,
        name: this.name().trim() || s?.name || '',
        config: this.config(),
        revision: s?.revision ?? 0,
      })
      .subscribe({
        next: (saved) => {
          this.scenario.set(saved);
          this.notifier.success('simulation.scenarioSaved');
          this.scenarios.retry();
        },
        error: this.notifier.failure,
      });
  }
  protected chooseScenario(id: string): void {
    const s = this.scenarios.data()?.find((x) => x.id === id) ?? null;
    this.scenario.set(s);
    if (s) {
      this.config.set(s.config);
      this.name.set(s.name);
    }
  }
  protected deleteScenario(): void {
    this.api.deleteScenario(this.projectId(), this.scenario()!.id).subscribe({
      next: () => {
        this.scenario.set(null);
        this.scenarios.retry();
      },
      error: this.notifier.failure,
    });
  }

  protected describe(e: SimulationEvent): string {
    return describeEvent(this.i18n, this.architecture.data()!, e);
  }

  protected readonly marks = computed<Record<string, NodeMark>>(() => {
    const nodes = this.player.frame()?.nodes ?? {};
    return Object.fromEntries(
      Object.entries(nodes).map(([id, n]) => [
        id,
        {
          ...STATE_STYLE[n.state],
          text: `${this.i18n.number(n.rps)} rps${n.utilization === null ? '' : ` · ${this.i18n.percent(n.utilization)}`}${n.backlog ? ` · ${this.i18n.number(n.backlog)} msg` : ''}`,
        },
      ]),
    );
  });
  protected readonly edgeMarks = computed<Record<string, string>>(() => {
    const f = this.player.frame();
    return f
      ? {
          ...Object.fromEntries(f.affectedConnections.map((id) => [id, 'bad'])),
          ...Object.fromEntries(f.openBreakers.map((id) => [id, 'warn'])),
        }
      : {};
  });
  protected readonly states = computed(() => {
    const nodes = this.player.frame()?.nodes ?? {};
    return this.architecture
      .data()!
      .components.filter((c) => nodes[c.id])
      .map((c) => ({ id: c.id, name: c.name, ...nodes[c.id] }));
  });

  // Charts are redrawn once per simulated second, not at every tick of the player.
  private readonly shown = computed(() => Math.floor(this.player.second()));
  private readonly series = computed(() => {
    const frames = this.player.frames().filter((f) => f.second <= this.shown());
    const step = Math.max(1, Math.ceil(frames.length / 400));
    return frames.filter((_, i) => i % step === 0 || i === frames.length - 1);
  });
  private line(pick: (f: Frame) => number, name: TextKey, unit: string, digits = 0) {
    const mine = this.series();
    const other = this.compared()?.frames ?? null;
    return (t: ChartTokens) => ({
      ...(other ? legend(t) : {}),
      ...axes(
        t,
        (other && other.length > mine.length ? other : mine).map((f) => f.second),
        (v) => this.i18n.number(v, digits),
        unit,
      ),
      animation: false,
      series: [
        {
          type: 'line',
          name: other ? this.execution()?.name : this.i18n.t(name),
          data: mine.map(pick),
          symbol: 'none',
          lineStyle: { width: 2 },
        },
        ...(other
          ? [
              {
                type: 'line',
                name: this.compared()!.name,
                data: other.map(pick),
                symbol: 'none',
                lineStyle: { width: 2, type: 'dashed' },
              },
            ]
          : []),
      ],
    });
  }
  private tableOf(pick: (f: Frame) => number, name: TextKey, digits = 0) {
    return {
      head: [this.i18n.t('simulation.second'), this.i18n.t(name)],
      rows: this.series().map((f) => [f.second, this.i18n.number(pick(f), digits)]),
    };
  }
  private readonly errorOf = (f: Frame) => f.errorRate * 100;
  protected readonly errors = computed(() => this.line(this.errorOf, 'simulation.errorRate', '%'));
  protected readonly errorsTable = computed(() =>
    this.tableOf(this.errorOf, 'simulation.errorRate', 1),
  );
  protected readonly latency = computed(() =>
    this.line((f) => f.latencyMs, 'simulation.latency', 'ms'),
  );
  protected readonly latencyTable = computed(() =>
    this.tableOf((f) => f.latencyMs, 'simulation.latency', 1),
  );
  protected readonly backlog = computed(() =>
    this.line((f) => f.backlog, 'simulation.backlog', 'msg'),
  );
  protected readonly backlogTable = computed(() =>
    this.tableOf((f) => f.backlog, 'simulation.backlog'),
  );
}
