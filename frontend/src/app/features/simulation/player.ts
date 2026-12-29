import { computed, DestroyRef, inject, Injectable, signal } from '@angular/core';
import type { Frame, SimulationEvent } from '../../core/api/models';

/** Plays the frames received from the server on the clock of the simulation. Pausing or changing speed is local. */
@Injectable()
export class SimulationPlayer {
  readonly frames = signal<Frame[]>([]);
  readonly events = signal<SimulationEvent[]>([]);
  readonly second = signal(0);
  readonly speed = signal(4);
  readonly playing = signal(false);
  readonly duration = signal(0);
  private timer?: ReturnType<typeof setInterval>;

  readonly frame = computed(() => {
    const frames = this.frames();
    let low = 0;
    let high = frames.length - 1;
    // Long simulations are sampled, so the second may not have its own frame: takes the latest one before it.
    while (low < high) {
      const middle = Math.ceil((low + high) / 2);
      if (frames[middle].second <= this.second()) {
        low = middle;
      } else {
        high = middle - 1;
      }
    }
    return frames[low];
  });
  readonly visibleEvents = computed(() => this.events().filter((e) => e.second <= this.second()));

  constructor() {
    inject(DestroyRef).onDestroy(() => this.pause());
  }

  reset(duration: number): void {
    this.pause();
    this.frames.set([]);
    this.events.set([]);
    this.second.set(0);
    this.duration.set(duration);
  }

  play(): void {
    if (this.second() >= this.duration()) {
      this.second.set(0);
    }
    this.pause();
    this.playing.set(true);
    this.timer = setInterval(() => this.tick(), 100);
  }

  pause(): void {
    clearInterval(this.timer);
    this.playing.set(false);
  }

  restart(): void {
    this.second.set(0);
    this.play();
  }

  /** Moves by whole seconds, always paused. */
  step(seconds: number): void {
    this.pause();
    const available = this.frames().at(-1)?.second ?? 0;
    this.second.set(Math.min(available, Math.max(0, Math.floor(this.second() + 1e-6) + seconds)));
  }

  private tick(): void {
    // Never goes ahead of what was already received.
    const available = this.frames().at(-1)?.second ?? 0;
    const next = Math.min(available, this.second() + this.speed() / 10);
    this.second.set(next);
    if (next >= this.duration()) {
      this.pause();
    }
  }
}
