import { computed, DestroyRef, inject, Injectable, signal } from '@angular/core';
import type { Subscription } from 'rxjs';
import { Api } from '../../core/api/api';
import type {
  ArchitectureModel,
  Frame,
  Simulation,
  SimulationConfig,
  SimulationEvent,
} from '../../core/api/models';
import { I18n } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { SimulationPlayer } from './player';

/** One simulation at a time: runs it on the server, or opens a stored one, and hands the frames to the player. */
@Injectable()
export class SimulationRun {
  private readonly api = inject(Api);
  private readonly i18n = inject(I18n);
  private readonly notifier = inject(Notifier);
  readonly player = inject(SimulationPlayer);
  private subscription?: Subscription;

  readonly running = signal(false);
  readonly execution = signal<Simulation | null>(null);
  /** Execution with a stored result, that is, not running, cancelled or failed. */
  readonly finished = computed(() => {
    const e = this.execution();
    return !this.running() && e?.status === 'COMPLETED' ? e : null;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.subscription?.unsubscribe());
  }

  /** @param done called when the stream ends, with or without a failure */
  start(
    projectId: string,
    name: string,
    config: SimulationConfig,
    scenarioId: string | null,
    done: () => void,
  ): void {
    this.subscription?.unsubscribe();
    this.player.reset(config.durationSeconds);
    this.execution.set(null);
    this.running.set(true);
    let frames: Frame[] = [];
    let events: SimulationEvent[] = [];
    // Frames arrive much faster than they are played: they are appended in batches.
    const flush = () => {
      if (frames.length) {
        const [newFrames, newEvents] = [frames, events];
        frames = [];
        events = [];
        this.player.frames.update((f) => f.concat(newFrames));
        this.player.events.update((e) => e.concat(newEvents));
      }
    };
    const batch = setInterval(flush, 60);
    const finish = () => {
      clearInterval(batch);
      flush();
      this.running.set(false);
      done();
    };
    const title =
      name.trim() ||
      `${this.i18n.t('simulation.default')} ${this.i18n.date(new Date().toISOString())}`;
    this.subscription = this.api.simulate(projectId, title, config, scenarioId).subscribe({
      next: ({ name: type, data }) => {
        if (type === 'frame') {
          const message = data as { frame: Frame; events: SimulationEvent[] };
          frames.push(message.frame);
          events.push(...message.events);
        } else {
          this.execution.set(data as Simulation);
          if (type === 'started') {
            this.player.play();
          }
        }
      },
      error: (error) => {
        finish();
        this.notifier.failure(error);
      },
      complete: finish,
    });
    // Leaving the page in the middle must not leave the timer behind.
    this.subscription.add(() => clearInterval(batch));
  }

  /** Stops the calculation when it is still running, and the playback in any case. */
  cancel(projectId: string): void {
    const execution = this.execution();
    if (this.running() && execution) {
      this.api
        .cancelSimulation(projectId, execution.id)
        .subscribe({ error: this.notifier.failure });
    }
    this.player.pause();
  }

  /** Shows a stored simulation at its end. */
  open(projectId: string, id: string, done?: (s: Simulation) => void): void {
    this.api.simulation(projectId, id).subscribe({
      next: (s) => {
        this.execution.set(s);
        this.player.reset(s.config.durationSeconds);
        this.player.frames.set(s.frames ?? []);
        this.player.second.set(s.config.durationSeconds);
        this.api
          .simulationEvents(projectId, id)
          .subscribe({ next: (e) => this.player.events.set(e), error: this.notifier.failure });
        done?.(s);
      },
      error: this.notifier.failure,
    });
  }
}

/** Sentence for the timeline. */
export function describeEvent(i18n: I18n, model: ArchitectureModel, e: SimulationEvent): string {
  const nameOf = (id: string | null) =>
    id ? (model.components.find((c) => c.id === id)?.name ?? i18n.t('analysis.removed')) : '';
  const edge = e.connectionId ? model.connections.find((c) => c.id === e.connectionId) : undefined;
  const subject = edge
    ? `${nameOf(edge.sourceId)} → ${nameOf(edge.targetId)}`
    : nameOf(e.componentId);
  const change = e.to ? `: ${e.from ? `${i18n.label(e.from)} → ` : ''}${i18n.label(e.to)}` : '';
  const detail =
    e.type === 'FAULT_STARTED' || e.type === 'FAULT_ENDED' ? `: ${i18n.label(e.detail)}` : '';
  return `${i18n.label(e.type)}${detail}${subject ? ` — ${subject}` : ''}${change}`;
}
