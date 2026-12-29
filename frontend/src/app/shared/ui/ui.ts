import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import type { ComponentState, ImpactLevel, ReviewState, Severity } from '../../core/api/models';
import type { Loadable } from '../loadable';

/** Loading and failure of a {@link Loadable}. Renders nothing once there is data and no error. */
@Component({
  selector: 'app-status',
  imports: [TranslatePipe],
  template: `
    @if (state().error(); as error) {
      <div class="notice bad" role="alert">
        <i class="pi pi-exclamation-triangle" aria-hidden="true"></i>
        <span>{{ notifier.describe(error) }}</span>
        <button type="button" class="btn" (click)="state().retry()">
          {{ 'action.retry' | t }}
        </button>
      </div>
    } @else if (state().loading() && state().data() === undefined) {
      <div class="skeleton" role="status">
        <span class="sr-only">{{ 'state.loading' | t }}</span>
        <div></div>
        <div></div>
        <div></div>
      </div>
    }
  `,
  styles: `
    .notice {
      align-items: center;
    }
    .skeleton {
      display: grid;
      gap: 0.75rem;
      div {
        height: 3.25rem;
        border-radius: var(--radius);
        background: var(--surface-2);
        animation: pulse 1.4s ease-in-out infinite;
      }
      div:last-child {
        width: 62%;
      }
    }
    @keyframes pulse {
      50% {
        opacity: 0.45;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StatusView {
  readonly state = input.required<Loadable<unknown>>();
  protected readonly notifier = inject(Notifier);
}

@Component({
  selector: 'app-empty',
  template: `
    <i class="pi" [class]="'pi-' + icon()" aria-hidden="true"></i>
    <h2>{{ heading() }}</h2>
    @if (text()) {
      <p>{{ text() }}</p>
    }
    <div class="row"><ng-content /></div>
  `,
  styles: `
    :host {
      display: grid;
      justify-items: center;
      gap: 0.5rem;
      padding: 2.5rem 1rem;
      text-align: center;
      border: 1px dashed var(--line-strong);
      border-radius: var(--radius);
    }
    .pi {
      font-size: 1.6rem;
      color: var(--primary);
    }
    p {
      color: var(--ink-2);
      max-width: 52ch;
    }
    .row {
      margin-top: 0.5rem;
      justify-content: center;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EmptyView {
  readonly icon = input('inbox');
  readonly heading = input.required<string>();
  readonly text = input('');
}

const SEVERITY: Record<Severity, { icon: string; tone: string }> = {
  CRITICAL: { icon: 'pi-times-circle', tone: 'bad' },
  HIGH: { icon: 'pi-exclamation-triangle', tone: 'bad' },
  MEDIUM: { icon: 'pi-exclamation-circle', tone: 'warn' },
  LOW: { icon: 'pi-minus-circle', tone: '' },
  INFO: { icon: 'pi-question-circle', tone: '' },
};
export const STATE_STYLE: Record<ComponentState, { icon: string; tone: string; glyph: string }> = {
  HEALTHY: { icon: 'pi-check-circle', tone: 'good', glyph: '✓' },
  DEGRADED: { icon: 'pi-exclamation-circle', tone: 'warn', glyph: '!' },
  OVERLOADED: { icon: 'pi-exclamation-triangle', tone: 'warn', glyph: '▲' },
  UNAVAILABLE: { icon: 'pi-times-circle', tone: 'bad', glyph: '✕' },
  RECOVERING: { icon: 'pi-refresh', tone: 'primary', glyph: '↻' },
};

/** `tone` belongs to the diagram and `tag` to labels, where the text needs more contrast. */
export const LEVEL_STYLE: Record<
  ImpactLevel,
  { icon: string; tone: string; tag: string; glyph: string }
> = {
  OPERATIONAL: { icon: 'pi-check-circle', tone: 'ok', tag: 'good', glyph: '✓' },
  UNDETERMINED: { icon: 'pi-question-circle', tone: 'unknown', tag: '', glyph: '?' },
  DEGRADED: { icon: 'pi-exclamation-circle', tone: 'degraded', tag: 'warn', glyph: '!' },
  HIGH_RISK: { icon: 'pi-exclamation-triangle', tone: 'risk', tag: 'risk', glyph: '▲' },
  UNAVAILABLE: { icon: 'pi-times-circle', tone: 'down', tag: 'bad', glyph: '✕' },
};

@Component({
  selector: 'app-level',
  imports: [LabelPipe],
  template: `<span class="tag" [class]="style().tag"
    ><i class="pi" [class]="style().icon" aria-hidden="true"></i>{{ value() | label }}</span
  >`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LevelBadge {
  readonly value = input.required<ImpactLevel>();
  protected readonly style = computed(() => LEVEL_STYLE[this.value()]);
}

const REVIEW: Record<ReviewState, { icon: string; tone: string }> = {
  UP_TO_DATE: { icon: 'pi-check-circle', tone: 'good' },
  REVIEW_REQUIRED: { icon: 'pi-exclamation-circle', tone: 'warn' },
  UNDER_REVIEW: { icon: 'pi-eye', tone: 'primary' },
  POTENTIAL_CONFLICT: { icon: 'pi-exclamation-triangle', tone: 'bad' },
};

/** Severity, component state or review condition: always icon and text, never color alone. */
@Component({
  selector: 'app-badge',
  imports: [LabelPipe],
  template: `<span class="tag" [class]="style().tone"
    ><i class="pi" [class]="style().icon" aria-hidden="true"></i>{{ value() | label }}</span
  >`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Badge {
  readonly value = input.required<Severity | ComponentState | ReviewState>();
  protected readonly style = computed(
    () => ({ ...SEVERITY, ...STATE_STYLE, ...REVIEW })[this.value()],
  );
}

/** Score drawn as a protractor. */
@Component({
  selector: 'app-gauge',
  template: `
    <svg
      viewBox="0 0 200 116"
      role="img"
      [attr.aria-label]="label() + ': ' + i18n.number(value(), 1) + ' / 100'"
    >
      @for (tick of ticks; track tick.angle) {
        <line
          [attr.x1]="tick.x1"
          [attr.y1]="tick.y1"
          [attr.x2]="tick.x2"
          [attr.y2]="tick.y2"
          class="tick"
        />
      }
      <path d="M22 100A78 78 0 0 1 178 100" class="track" pathLength="100" />
      @if (value() !== null) {
        <path
          d="M22 100A78 78 0 0 1 178 100"
          class="fill"
          pathLength="100"
          [attr.stroke-dasharray]="value() + ' 200'"
          [class]="tone()"
        />
      }
      <text x="100" y="92" text-anchor="middle">{{ i18n.number(value(), 1) }}</text>
      <text x="100" y="110" text-anchor="middle" class="caption">/ 100</text>
    </svg>
  `,
  styles: `
    :host {
      display: block;
      max-width: 17rem;
      width: 100%;
    }
    svg {
      display: block;
      width: 100%;
    }
    path {
      fill: none;
      stroke-width: 9;
    }
    .track {
      stroke: var(--surface-2);
    }
    .fill {
      stroke: var(--primary);
      &.bad {
        stroke: var(--bad);
      }
      &.warn {
        stroke: var(--warn);
      }
      &.good {
        stroke: var(--good);
      }
    }
    .tick {
      stroke: var(--line-strong);
    }
    text {
      font: 750 34px var(--font-sans);
      fill: var(--ink);
    }
    .caption {
      font: 400 11px var(--font-sans);
      fill: var(--ink-2);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Gauge {
  protected readonly i18n = inject(I18n);
  readonly value = input.required<number | null>();
  readonly label = input('');
  protected readonly tone = computed(() => {
    const v = this.value() ?? 0;
    return v >= 80 ? 'good' : v >= 55 ? 'warn' : 'bad';
  });
  protected readonly ticks = Array.from({ length: 21 }, (_, i) => {
    const angle = Math.PI * (1 - i / 20);
    const inner = i % 5 === 0 ? 86 : 89;
    const p = (r: number) => ({ x: 100 + r * Math.cos(angle), y: 100 - r * Math.sin(angle) });
    return { angle, x1: p(inner).x, y1: p(inner).y, x2: p(94).x, y2: p(94).y };
  });
}
