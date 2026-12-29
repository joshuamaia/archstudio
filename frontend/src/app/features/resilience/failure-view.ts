import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Api } from '../../core/api/api';
import {
  ComponentNode,
  Fault,
  FaultType,
  IMPACT_LEVELS,
  SimulationEvent,
} from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { Notifier } from '../../core/notifier';
import { Diagram, NodeMark } from '../../shared/diagram/diagram';
import { download, fileName } from '../../shared/files';
import { LEVEL_STYLE, LevelBadge, StatusView } from '../../shared/ui/ui';
import { AskBox } from '../advisor/ask-box';
import { canFail, FaultList, locations, newFault, simulable } from '../simulation/fault-list';
import { describeEvent } from '../simulation/run';
import { ImpactPanel } from './impact-panel';
import { levelOf, LevelStrip } from './levels';
import { Studio } from './studio';

interface Preset {
  id: string;
  label: TextKey;
  type: FaultType;
  pick: 'none' | 'component' | 'components' | 'connection' | 'place';
  magnitude?: number;
  fits?: (c: ComponentNode) => boolean;
}
const CLIENTS = ['WEB_APPLICATION', 'MOBILE_APPLICATION', 'DESKTOP_APPLICATION'];
const isServer = (c: ComponentNode) => !CLIENTS.includes(c.type) && canFail(c);
const PRESETS: Preset[] = [
  {
    id: 'service',
    label: 'resilience.preset.service',
    type: 'COMPONENT_DOWN',
    pick: 'component',
    fits: (c) => c.category === 'APPLICATION' && isServer(c),
  },
  {
    id: 'database',
    label: 'resilience.preset.database',
    type: 'COMPONENT_DOWN',
    pick: 'component',
    fits: (c) => c.category === 'DATA',
  },
  {
    id: 'gateway',
    label: 'resilience.preset.gateway',
    type: 'COMPONENT_DOWN',
    pick: 'component',
    fits: (c) => c.type === 'API_GATEWAY',
  },
  {
    id: 'broker',
    label: 'resilience.preset.broker',
    type: 'COMPONENT_DOWN',
    pick: 'component',
    fits: (c) => c.category === 'MESSAGING' && !/CONSUMER|DEAD_LETTER/.test(c.type),
  },
  {
    id: 'auth',
    label: 'resilience.preset.auth',
    type: 'COMPONENT_DOWN',
    pick: 'component',
    fits: (c) => c.category === 'SECURITY' && canFail(c),
  },
  {
    id: 'latency',
    label: 'resilience.preset.latency',
    type: 'LATENCY_INCREASE',
    pick: 'component',
    magnitude: 20,
    fits: isServer,
  },
  {
    id: 'timeout',
    label: 'resilience.preset.timeout',
    type: 'CONNECTION_TIMEOUT',
    pick: 'connection',
  },
  {
    id: 'overload',
    label: 'resilience.preset.overload',
    type: 'TRAFFIC_SPIKE',
    pick: 'none',
    magnitude: 10,
  },
  {
    id: 'saturation',
    label: 'resilience.preset.saturation',
    type: 'CPU_SATURATION',
    pick: 'component',
    magnitude: 0.8,
    fits: isServer,
  },
  {
    id: 'multiple',
    label: 'resilience.preset.multiple',
    type: 'COMPONENT_DOWN',
    pick: 'components',
    fits: isServer,
  },
  {
    id: 'partition',
    label: 'resilience.preset.partition',
    type: 'NETWORK_PARTITION',
    pick: 'component',
    fits: isServer,
  },
  { id: 'zone', label: 'resilience.preset.zone', type: 'ZONE_DOWN', pick: 'place' },
  { id: 'region', label: 'resilience.preset.region', type: 'REGION_DOWN', pick: 'place' },
];

/** Choose what fails on the diagram, watch it spread and read how far it went. */
@Component({
  selector: 'app-failure-view',
  imports: [
    TranslatePipe,
    LabelPipe,
    Diagram,
    LevelBadge,
    StatusView,
    AskBox,
    FaultList,
    ImpactPanel,
    LevelStrip,
  ],
  templateUrl: './failure-view.html',
  styleUrl: '../simulation/simulation.scss',
  styles: `
    :host {
      display: block;
    }
    .presets {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(8.6rem, 1fr));
      gap: 0.4rem;
      .btn {
        font-weight: 500;
        font-size: 0.82rem;
        padding-inline: 0.5rem;
      }
    }
    .recommendations li {
      padding: 0.5rem 0;
      border-bottom: 1px solid var(--line);
      small {
        display: block;
        color: var(--ink-2);
        padding-left: 1.55rem;
      }
    }
    .events button {
      border: 0;
      background: none;
      padding: 0;
      min-height: 1.5rem;
      font: inherit;
      color: inherit;
      text-align: left;
      cursor: pointer;
      &:hover {
        text-decoration: underline;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FailureView {
  protected readonly studio = inject(Studio);
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  private readonly router = inject(Router);
  protected readonly run = this.studio.run;
  protected readonly player = this.run.player;
  protected readonly presets = PRESETS;
  protected readonly levels = IMPACT_LEVELS;
  protected readonly speeds = [1, 2, 4, 10, 30];
  protected readonly preset = signal<Preset | null>(null);
  protected readonly model = computed(() => this.studio.architecture.data()!);
  private readonly reachable = computed(() => simulable(this.model()));
  protected readonly questions: TextKey[] = ['ask.explainRun', 'ask.mechanisms', 'ask.newDecision'];

  constructor() {
    const [first, ...others] = this.studio.config().faults;
    const down = this.model().components.find((c) => c.id === first?.componentId);
    if (first?.type === 'COMPONENT_DOWN' && !others.length && down) {
      this.preset.set(PRESETS.find((p) => p.pick === 'component' && p.fits!(down)) ?? null);
    } else if (!first) {
      this.choose(PRESETS.find((p) => p.id === 'database' && this.available(p)) ?? PRESETS[7]);
    }
  }

  protected available(p: Preset): boolean {
    const m = this.model();
    return p.pick === 'none'
      ? true
      : p.pick === 'connection'
        ? this.reachable().connections.length > 0
        : p.pick === 'place'
          ? locations(m, p.type === 'REGION_DOWN' ? 'region' : 'zone').length > 0
          : m.components.some((c) => p.fits!(c));
  }
  protected choose(p: Preset): void {
    this.preset.set(p);
    const fault = newFault(p.type, this.model());
    if (p.fits) {
      fault.componentId = this.model().components.find((c) => p.fits!(c))!.id;
    }
    fault.magnitude = p.magnitude ?? fault.magnitude;
    this.studio.set({ faults: [fault] });
  }

  /** Options of the select, which does the same as clicking the diagram. */
  protected readonly options = computed(() => {
    const m = this.model();
    const p = this.preset();
    switch (p?.pick) {
      case 'component':
        return m.components.filter(isServer).map((c) => ({ value: c.id, name: c.name }));
      case 'connection':
        return this.reachable().connections.map((e) => ({
          value: e.id,
          name: this.studio.nameOf(e.id),
        }));
      case 'place':
        return locations(m, p.type === 'REGION_DOWN' ? 'region' : 'zone').map((name) => ({
          value: name,
          name,
        }));
      default:
        return [];
    }
  });
  protected readonly hint = computed<TextKey | null>(() => {
    const pick = this.preset()?.pick;
    return pick === 'component'
      ? 'resilience.chooseComponent'
      : pick === 'components'
        ? 'resilience.chooseMany'
        : pick === 'connection'
          ? 'resilience.chooseConnection'
          : pick === 'place'
            ? 'resilience.choosePlace'
            : null;
  });
  protected readonly target = computed(() => {
    const f = this.studio.config().faults[0];
    return f?.componentId ?? f?.connectionId ?? f?.location ?? '';
  });
  protected readonly selection = computed(() =>
    this.studio
      .config()
      .faults.flatMap((f) => [f.componentId, f.connectionId])
      .filter((id): id is string => !!id),
  );

  protected retarget(value: string): void {
    const pick = this.preset()?.pick;
    const change: Partial<Fault> =
      pick === 'connection'
        ? { connectionId: value }
        : pick === 'place'
          ? { location: value }
          : { componentId: value };
    this.studio.set({
      faults: this.studio.config().faults.map((f, i) => (i ? f : { ...f, ...change })),
    });
  }
  protected pickComponent(id: string): void {
    const pick = this.preset()?.pick;
    if (pick !== 'component' && pick !== 'components') {
      return;
    }
    if (!canFail(this.model().components.find((c) => c.id === id)!)) {
      this.notifier.warn('resilience.notSimulated');
    } else if (pick === 'component') {
      this.retarget(id);
    } else {
      const faults = this.studio.config().faults;
      const rest = faults.filter((f) => f.componentId !== id);
      const added: Fault = { ...newFault('COMPONENT_DOWN', this.model()), componentId: id };
      this.studio.set({ faults: rest.length < faults.length ? rest : [...faults, added] });
    }
  }
  protected pickConnection(id: string): void {
    if (this.preset()?.pick !== 'connection') {
      return;
    }
    if (!this.reachable().connections.some((e) => e.id === id)) {
      this.notifier.warn('resilience.notSimulated');
    } else {
      this.retarget(id);
    }
  }
  /** Detailed edits no longer correspond to a preset. */
  protected customise(faults: Fault[]): void {
    this.preset.set(null);
    this.studio.set({ faults });
  }
  protected number(key: 'durationSeconds' | 'baseRps', field: HTMLInputElement): void {
    if (field.validity.valid && field.value) {
      this.studio.set({ [key]: field.valueAsNumber });
    }
  }
  protected openRun(id: string): void {
    this.preset.set(null);
    this.studio.openRun(id);
  }

  protected readonly marks = computed<Record<string, NodeMark>>(() => {
    const nodes = this.player.frame()?.nodes ?? {};
    return Object.fromEntries(
      Object.entries(nodes).map(([id, n]) => {
        const level = levelOf(n);
        return [
          id,
          {
            tone: LEVEL_STYLE[level].tone,
            glyph: LEVEL_STYLE[level].glyph,
            text: `${this.i18n.label(level)}${n.utilization === null ? '' : ` · ${this.i18n.percent(n.utilization)}`}`,
          },
        ];
      }),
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
  protected describe(e: SimulationEvent): string {
    return describeEvent(this.i18n, this.model(), e);
  }
  protected jump(second: number): void {
    this.player.pause();
    this.player.second.set(second);
  }

  protected compareSelected(): void {
    this.router.navigate([], { queryParams: { view: 'comparison' }, queryParamsHandling: 'merge' });
  }
  protected applySelected(): void {
    this.studio.apply(this.studio.selected(), () => this.studio.selected.set([]));
  }
  protected export(format: 'md' | 'json'): void {
    const run = this.run.finished()!;
    if (format === 'json') {
      const { id, name, config, summary, createdAt } = run;
      download(
        fileName(name, 'json'),
        JSON.stringify(
          {
            simulation: { id, name, createdAt, config, summary },
            impact: this.studio.impact.data(),
            events: this.player.events(),
          },
          null,
          2,
        ),
        'application/json',
      );
      return;
    }
    this.api.impactReport(this.studio.projectId(), run.id).subscribe({
      next: (text) => download(fileName(run.name, 'md'), text, 'text/markdown;charset=utf-8'),
      error: this.notifier.failure,
    });
  }
}
