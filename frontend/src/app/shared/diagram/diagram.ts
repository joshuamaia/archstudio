import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import type { ArchitectureModel } from '../../core/api/models';
import { bounds, edgePath, NODE_HEIGHT, NODE_WIDTH } from './geometry';

export interface NodeMark {
  tone: string;
  glyph: string;
  text: string;
}

/** Read-only drawing of an architecture, used by simulations and version comparison. */
@Component({
  selector: 'app-diagram',
  template: `
    <svg
      [attr.viewBox]="viewBox()"
      role="img"
      [attr.aria-label]="label()"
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
        />
      }
      @for (c of nodes(); track c.id) {
        <g
          class="node"
          [class]="c.mark?.tone ?? ''"
          [attr.transform]="'translate(' + c.x + ' ' + c.y + ')'"
          (click)="picked.emit(c.id)"
        >
          <title>{{ c.name }}{{ c.mark ? ' — ' + c.mark.text : '' }}</title>
          <rect [attr.width]="width" [attr.height]="height" rx="4" class="body" />
          <rect width="5" [attr.height]="height" class="edge-mark" />
          <text x="16" y="27" class="name">{{ c.short }}</text>
          <text x="16" y="47" class="detail">{{ c.mark?.text ?? c.type }}</text>
          @if (c.mark) {
            <circle cx="172" cy="18" r="10" class="badge" />
            <text x="172" y="22.5" text-anchor="middle" class="glyph">{{ c.mark.glyph }}</text>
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
    }
    .arrow {
      fill: var(--line-strong);
    }
    .node {
      --tone: var(--line-strong);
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
      fill: var(--surface);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Diagram {
  readonly model = input.required<ArchitectureModel>();
  readonly marks = input<Record<string, NodeMark | undefined>>({});
  readonly edgeMarks = input<Record<string, string | undefined>>({});
  readonly label = input.required<string>();
  readonly picked = output<string>();
  protected readonly width = NODE_WIDTH;
  protected readonly height = NODE_HEIGHT;

  protected readonly viewBox = computed(() => {
    const b = bounds(this.model().components, this.model().groups);
    return `${b.x - 24} ${b.y - 24} ${b.width + 48} ${b.height + 48}`;
  });
  protected readonly nodes = computed(() =>
    this.model().components.map((c) => ({
      id: c.id,
      x: c.x,
      y: c.y,
      name: c.name,
      short: c.name.length > 19 ? `${c.name.slice(0, 18)}…` : c.name,
      type: c.type.charAt(0) + c.type.slice(1).replaceAll('_', ' ').toLowerCase(),
      mark: this.marks()[c.id],
    })),
  );
  /** Kept apart from the marks: a simulation changes marks many times per second, but not the geometry. */
  protected readonly edges = computed(() => {
    const nodes = new Map(this.model().components.map((c) => [c.id, c]));
    return this.model().connections.map((e) => ({
      id: e.id,
      async: e.async,
      path: edgePath(nodes.get(e.sourceId)!, nodes.get(e.targetId)!).path,
    }));
  });
}
