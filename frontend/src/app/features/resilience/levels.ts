import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import type { ComponentState, Frame, ImpactLevel, NodeFrame } from '../../core/api/models';
import { I18n, TranslatePipe } from '../../core/i18n/i18n';
import { LEVEL_STYLE } from '../../shared/ui/ui';

const FROM_STATE: Record<ComponentState, ImpactLevel> = {
  HEALTHY: 'OPERATIONAL',
  DEGRADED: 'DEGRADED',
  RECOVERING: 'DEGRADED',
  OVERLOADED: 'HIGH_RISK',
  UNAVAILABLE: 'UNAVAILABLE',
};
/** Simulations stored before the levels existed only have the state. */
export const levelOf = (n: NodeFrame): ImpactLevel => n.level ?? FROM_STATE[n.state];

/** One row per component and one block per level: shows in which order the failure arrived and left. */
@Component({
  selector: 'app-level-strip',
  imports: [TranslatePipe],
  template: `
    @for (r of rows(); track r.id) {
      <span class="name">{{ r.name }}</span>
      <svg
        [attr.viewBox]="'0 0 ' + duration() + ' 10'"
        preserveAspectRatio="none"
        role="img"
        [attr.aria-label]="r.name + ': ' + r.text"
      >
        @for (s of r.segments; track s.from) {
          <rect [attr.x]="s.from" y="0" [attr.width]="s.to - s.from" height="10" [class]="s.tone">
            <title>{{ s.title }}</title>
          </rect>
        }
        <line
          [attr.x1]="second()"
          [attr.x2]="second()"
          y1="0"
          y2="10"
          vector-effect="non-scaling-stroke"
        />
      </svg>
    } @empty {
      <p class="muted">{{ 'simulation.quiet' | t }}</p>
    }
  `,
  styles: `
    :host {
      display: grid;
      grid-template-columns: minmax(6rem, auto) minmax(0, 1fr);
      gap: 0.35rem 0.75rem;
      align-items: center;
      font-size: 0.84rem;
    }
    .name {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      max-width: 11rem;
    }
    svg {
      width: 100%;
      height: 14px;
      background: var(--surface-2);
    }
    line {
      stroke: var(--ink);
      stroke-width: 2;
    }
    .ok {
      fill: var(--level-ok);
      opacity: 0.35;
    }
    .degraded {
      fill: var(--level-degraded);
    }
    .risk {
      fill: var(--level-risk);
    }
    .down {
      fill: var(--level-down);
    }
    .unknown {
      fill: var(--level-unknown);
    }
    p {
      grid-column: 1 / -1;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LevelStrip {
  readonly frames = input.required<Frame[]>();
  readonly duration = input.required<number>();
  readonly second = input.required<number>();
  readonly names = input.required<(id: string) => string>();
  private readonly i18n = inject(I18n);

  protected readonly rows = computed(() => {
    const frames = this.frames();
    const ids = Object.keys(frames[0]?.nodes ?? {});
    return ids
      .map((id) => {
        const segments: {
          from: number;
          to: number;
          level: ImpactLevel;
          tone: string;
          title: string;
        }[] = [];
        for (const f of frames) {
          const level = levelOf(f.nodes[id]);
          const last = segments.at(-1);
          if (last) {
            last.to = f.second;
          }
          if (last?.level !== level) {
            segments.push({
              from: f.second,
              to: f.second + 1,
              level,
              tone: LEVEL_STYLE[level].tone,
              title: '',
            });
          }
        }
        segments.forEach(
          (s) =>
            (s.title = `${this.i18n.number(s.from)}–${this.i18n.number(s.to)} s: ${this.i18n.label(s.level)}`),
        );
        return {
          id,
          name: this.names()(id),
          segments,
          text: segments.map((s) => s.title).join('; '),
          hit: segments.find((s) => s.level !== 'OPERATIONAL' && s.level !== 'UNDETERMINED')?.from,
        };
      })
      .filter((r) => r.hit !== undefined)
      .sort((a, b) => a.hit! - b.hit!);
  });
}
