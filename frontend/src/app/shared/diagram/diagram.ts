import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import type { ArchitectureModel } from '../../core/api/models';
import { bounds, edgePath, NODE_HEIGHT, NODE_WIDTH } from './geometry';

export interface NodeMark {
  tone: string;
  glyph: string;
  text: string;
  /** 0 to 1. Colours the body, for heat maps. */
  heat?: number;
}

/** Read-only drawing of an architecture, used by simulations and version comparison. */
@Component({
  selector: 'app-diagram',
  template: `
    <svg
      [attr.viewBox]="viewBox()"
      [attr.role]="selectable() ? 'group' : 'img'"
      [attr.aria-label]="label()"
      [class.selectable]="selectable()"
      preserveAspectRatio="xMidYMid meet"
    >
      <defs>
        <marker
          id="diagram-arrow"
          viewBox="0 0 10 10"
          refX="9"
          refY="5"
          markerWidth="8"
          markerHeight="8"
          orient="auto-start-reverse"
        >
          <path d="M0 0L10 5L0 10z" class="arrow" />
        </marker>
      </defs>
      @for (g of model().groups; track g.id) {
        <rect
          class="group"
          [attr.x]="g.x"
          [attr.y]="g.y"
          [attr.width]="g.width"
          [attr.height]="g.height"
          rx="6"
        />
        <text class="group-name" [attr.x]="g.x + 12" [attr.y]="g.y + 20">{{ g.name }}</text>
      }
      @for (e of edges(); track e.id) {
        <path
          class="edge"
          [class]="edgeMarks()[e.id] ?? ''"
          [class.async]="e.async"
          [attr.d]="e.path"
          marker-end="url(#diagram-arrow)"
          [class.chosen]="selection().includes(e.id)"
        />
        @if (selectable()) {
          <path
            class="target"
            [attr.d]="e.path"
            [attr.data-edge]="e.id"
            (click)="edgePicked.emit(e.id)"
          >
            <title>{{ e.name }}</title>
          </path>
        }
      }
      @for (c of nodes(); track c.id) {
        <g
          class="node"
          [class]="c.mark?.tone ?? ''"
          [attr.transform]="'translate(' + c.x + ' ' + c.y + ')'"
          [class.chosen]="selection().includes(c.id)"
          [attr.data-node]="c.id"
          [attr.role]="selectable() ? 'button' : null"
          [attr.tabindex]="selectable() ? 0 : null"
          [attr.aria-pressed]="selectable() ? selection().includes(c.id) : null"
          (click)="picked.emit(c.id)"
          (keydown.enter)="press($event, c.id)"
          (keydown.space)="press($event, c.id)"
        >
          <!-- Also the accessible name of the choice. -->
          <title>{{ c.name }}{{ c.mark ? ' — ' + c.mark.text : '' }}</title>
          <rect
            [attr.width]="width"
            [attr.height]="height"
            rx="4"
            class="body"
            [style.fill]="c.mark && c.mark.heat !== undefined ? heat(c.mark.heat) : null"
          />
          <rect width="5" [attr.height]="height" class="edge-mark" />
          <text x="16" y="27" class="name">{{ c.short }}</text>
          <text x="16" y="47" class="detail">{{ c.detail }}</text>
          @if (c.mark?.glyph) {
            <circle cx="172" cy="18" r="10" class="badge" />
            <text x="172" y="22.5" text-anchor="middle" class="glyph">{{ c.mark!.glyph }}</text>
          }
        </g>
      }
    </svg>
  `,
  styles: `
    :host {
      display: block;
      height: 100%;
      min-height: 16rem;
    }
    svg {
      width: 100%;
      height: 100%;
      display: block;
    }
    .group {
      fill: var(--surface-2);
      opacity: 0.6;
      stroke: var(--line-strong);
      stroke-dasharray: 6 4;
    }
    .group-name {
      font: 600 12px var(--font-sans);
      fill: var(--ink-2);
    }
    .edge {
      fill: none;
      stroke: var(--line-strong);
      stroke-width: 1.6;
      &.async {
        stroke-dasharray: 6 4;
      }
      &.bad {
        stroke: var(--bad);
        stroke-width: 3;
      }
      &.warn {
        stroke: var(--warn);
        stroke-width: 3;
        stroke-dasharray: 2 5;
      }
      &.good {
        stroke: var(--good);
        stroke-width: 3;
      }
      &.lit {
        stroke: var(--primary);
        stroke-width: 3;
      }
      &.faded {
        opacity: 0.35;
      }
      &.chosen {
        stroke: var(--primary);
        stroke-width: 4;
      }
    }
    .target {
      fill: none;
      stroke: transparent;
      stroke-width: 18;
      cursor: pointer;
      &:hover {
        stroke: color-mix(in srgb, var(--primary) 18%, transparent);
      }
    }
    .selectable .node {
      cursor: pointer;
      &:focus-visible .body {
        stroke: var(--primary);
        stroke-width: 4;
      }
      &:focus-visible {
        outline: none;
      }
    }
    .chosen .body {
      stroke: var(--primary);
      stroke-width: 4;
    }
    .arrow {
      fill: var(--line-strong);
    }
    .node {
      --tone: var(--line-strong);
      --on-tone: var(--surface);
      transition: opacity 0.2s;
      &.ok,
      &.degraded,
      &.risk,
      &.down,
      &.unknown {
        --on-tone: #14202e;
        .body {
          fill: color-mix(in srgb, var(--tone) 16%, var(--surface));
          stroke-width: 2.4;
          transition: fill 0.25s;
        }
      }
      &.ok {
        --tone: var(--level-ok);
        .body {
          fill: var(--surface);
        }
      }
      &.degraded {
        --tone: var(--level-degraded);
      }
      &.risk {
        --tone: var(--level-risk);
      }
      &.down {
        --tone: var(--level-down);
        --on-tone: #fff;
      }
      &.unknown {
        --tone: var(--level-unknown);
        .body {
          stroke-dasharray: 5 4;
        }
      }
      &.good {
        --tone: var(--good);
      }
      &.warn {
        --tone: var(--warn);
      }
      &.bad {
        --tone: var(--bad);
      }
      &.primary {
        --tone: var(--primary);
      }
      &.faded {
        opacity: 0.55;
      }
    }
    .body {
      fill: var(--surface);
      stroke: var(--tone);
      stroke-width: 1.6;
    }
    .edge-mark,
    .badge {
      fill: var(--tone);
    }
    .name {
      font: 650 14px var(--font-sans);
      fill: var(--ink);
    }
    .detail {
      font: 400 11.5px var(--font-sans);
      fill: var(--ink-2);
    }
    .glyph {
      font: 700 12px var(--font-sans);
      fill: var(--on-tone);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Diagram {
  readonly model = input.required<ArchitectureModel>();
  readonly marks = input<Record<string, NodeMark | undefined>>({});
  readonly edgeMarks = input<Record<string, string | undefined>>({});
  readonly label = input.required<string>();
  /** Turns components and connections into choices, also with the keyboard. */
  readonly selectable = input(false);
  readonly selection = input<readonly string[]>([]);
  readonly picked = output<string>();
  readonly edgePicked = output<string>();
  protected readonly width = NODE_WIDTH;
  protected readonly height = NODE_HEIGHT;

  protected readonly viewBox = computed(() => {
    const b = bounds(this.model().components, this.model().groups);
    return `${b.x - 24} ${b.y - 24} ${b.width + 48} ${b.height + 48}`;
  });
  protected readonly nodes = computed(() =>
    this.model().components.map((c) => {
      const mark = this.marks()[c.id];
      const short = c.name.length > 19 ? `${c.name.slice(0, 18)}…` : c.name;
      const type = c.type.charAt(0) + c.type.slice(1).replaceAll('_', ' ').toLowerCase();
      const detail = mark?.text ?? type;
      return {
        id: c.id,
        x: c.x,
        y: c.y,
        name: c.name,
        short,
        detail,
        mark,
      };
    }),
  );
  /** Kept apart from the marks: a simulation changes marks many times per second, but not the geometry. */
  protected readonly edges = computed(() => {
    const nodes = new Map(this.model().components.map((c) => [c.id, c]));
    return this.model().connections.map((e) => ({
      id: e.id,
      async: e.async,
      name: `${nodes.get(e.sourceId)!.name} → ${nodes.get(e.targetId)!.name}`,
      path: edgePath(nodes.get(e.sourceId)!, nodes.get(e.targetId)!).path,
    }));
  });

  /** One hue, from light to dark. It stops early so that the text over it stays readable. */
  protected heat(value: number): string {
    return `color-mix(in srgb, var(--chart-1) ${Math.round(value * 45)}%, var(--surface))`;
  }
  protected press(event: Event, id: string): void {
    if (this.selectable()) {
      event.preventDefault();
      this.picked.emit(id);
    }
  }
}
