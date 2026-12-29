import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import type { Concern } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { Diagram, NodeMark } from '../../shared/diagram/diagram';
import { IndicatorFigures } from './indicators';
import { Studio } from './studio';

type Colouring = 'concerns' | 'reach' | 'coupling';

/** Deterministic reading of the diagram: who depends on whom and where one failure takes others with it. */
@Component({
  selector: 'app-dependency-view',
  imports: [RouterLink, TranslatePipe, LabelPipe, Diagram, IndicatorFigures],
  template: `
    @if (studio.overview.data(); as o) {
      <app-indicators [values]="o.indicators" />
      <div class="board">
        <section class="panel">
          <header>
            <h2>{{ 'resilience.view.dependencies' | t }}</h2>
            <label class="row colour"
              >{{ 'resilience.color' | t }}
              <select class="input" (change)="colouring.set($any($event.target).value)">
                @for (c of colourings; track c.id) {
                  <option [value]="c.id" [selected]="c.id === colouring()">
                    {{ c.label | t }}
                  </option>
                }
              </select></label
            >
          </header>
          <div class="blueprint drawing tall">
            <app-diagram
              [model]="studio.architecture.data()!"
              [marks]="marks()"
              [edgeMarks]="edgeMarks()"
              [selectable]="true"
              [selection]="selection()"
              [label]="'resilience.view.dependencies' | t"
              (picked)="pick($event)"
            />
          </div>
        </section>
        <section class="panel detail">
          @if (current(); as c) {
            <h2>{{ studio.nameOf(c.componentId) }}</h2>
            <p class="row">
              @if (c.critical) {
                <span class="tag bad">{{ 'resilience.critical' | t }}</span>
              }
              @for (x of c.concerns; track x) {
                <span class="tag warn">{{ x | label }}</span>
              }
            </p>
            <dl>
              <dt>{{ 'resilience.directOut' | t }}</dt>
              <dd>{{ list(c.dependencies) }}</dd>
              <dt>{{ 'resilience.directIn' | t }}</dt>
              <dd>{{ list(c.dependents) }}</dd>
              <dt>{{ 'resilience.allOut' | t }}</dt>
              <dd>{{ list(c.transitiveDependencies) }}</dd>
              <dt>{{ 'resilience.stopsWith' | t }}</dt>
              <dd>{{ list(c.hardDependents) }}</dd>
              @if (c.missing.length) {
                <dt>{{ 'resilience.missing' | t }}</dt>
                <dd>{{ labels(c.missing) }}</dd>
              }
              <dt>{{ 'resilience.color.coupling' | t }}</dt>
              <dd>
                {{ 'resilience.sync' | t: { in: c.synchronousIn, out: c.synchronousOut } }}<br />{{
                  'resilience.async' | t: { in: c.asynchronousIn, out: c.asynchronousOut }
                }}
              </dd>
              <dt>{{ 'resilience.instability' | t }}</dt>
              <dd>{{ i18n.number(c.instability, 2) }}</dd>
            </dl>
            <a
              class="btn"
              routerLink="../governance"
              [queryParams]="{ view: 'trace', component: c.componentId }"
              >{{ 'tab.decisions' | t }}</a
            >
          } @else {
            <p class="muted">{{ 'resilience.pickHint' | t }}</p>
          }
        </section>
      </div>
      <div class="grid-2">
        <section class="panel">
          <h2>{{ 'resilience.concerns' | t }}</h2>
          <ul class="plain concerns">
            @for (c of concerns(); track c.concern) {
              <li>
                <strong>{{ c.concern | label }}</strong>
                <span class="row">
                  @for (id of c.ids; track id) {
                    <button type="button" class="btn quiet" (click)="pick(id)">
                      {{ studio.nameOf(id) }}
                    </button>
                  }
                </span>
              </li>
            } @empty {
              <li class="muted">{{ 'resilience.noConcern' | t }}</li>
            }
          </ul>
        </section>
        <section class="panel">
          <h2>{{ 'resilience.cascades' | t }}</h2>
          <ul>
            @for (c of o.dependencies.cascades; track c.originId) {
              <li>
                <strong>{{ studio.nameOf(c.originId) }}</strong>
                {{
                  'resilience.cascadeText'
                    | t: { n: i18n.number(c.share * 100), names: list(c.affectedIds) }
                }}
              </li>
            } @empty {
              <li>{{ 'resilience.noCascades' | t }}</li>
            }
          </ul>
        </section>
        <section class="panel">
          <h2>{{ 'resilience.chains' | t }}</h2>
          <ul>
            @for (c of o.dependencies.chains; track $index) {
              <li>
                {{ path(c.componentIds) }}
                <span class="muted">({{ 'resilience.hops' | t: { n: c.hops } }})</span>
              </li>
            } @empty {
              <li>—</li>
            }
          </ul>
        </section>
        <section class="panel">
          <h2>{{ 'resilience.cycles' | t }}</h2>
          <ul>
            @for (c of o.dependencies.cycles; track $index) {
              <li>
                {{ path(c.componentIds) }} →
                {{ studio.nameOf(c.componentIds[0]) }}
                <span class="tag" [class.bad]="c.synchronous">{{
                  (c.synchronous ? 'mode.sync' : 'mode.async') | t
                }}</span>
              </li>
            } @empty {
              <li>{{ 'resilience.noCycles' | t }}</li>
            }
          </ul>
        </section>
      </div>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 1.25rem;
      min-width: 0;
    }
    .board {
      display: grid;
      gap: 1.25rem;
      grid-template-columns: minmax(0, 1fr) minmax(15rem, 20rem);
      align-items: start;
    }
    @media (max-width: 62rem) {
      .board {
        grid-template-columns: minmax(0, 1fr);
      }
    }
    .colour {
      font-size: 0.875rem;
      .input {
        width: auto;
      }
    }
    .detail {
      display: grid;
      gap: 0.75rem;
      .btn {
        justify-self: start;
      }
    }
    dl {
      display: grid;
      gap: 0.15rem;
      font-size: 0.9rem;
    }
    dt {
      color: var(--ink-2);
      font-size: 0.8125rem;
      margin-top: 0.4rem;
    }
    h2 + ul {
      margin-top: 0.5rem;
    }
    ul:not(.plain) {
      padding-left: 1.1rem;
      display: grid;
      gap: 0.4rem;
      font-size: 0.9rem;
    }
    .concerns li {
      padding: 0.4rem 0;
      border-bottom: 1px solid var(--line);
      &:last-child {
        border: 0;
      }
    }
    .concerns .btn {
      font-weight: 500;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DependencyView {
  protected readonly studio = inject(Studio);
  protected readonly i18n = inject(I18n);
  protected readonly colouring = signal<Colouring>('concerns');
  protected readonly selected = signal<string | null>(null);
  protected readonly colourings: { id: Colouring; label: TextKey }[] = [
    { id: 'concerns', label: 'resilience.color.concerns' },
    { id: 'reach', label: 'resilience.color.reach' },
    { id: 'coupling', label: 'resilience.color.coupling' },
  ];

  private readonly components = computed(
    () => this.studio.overview.data()!.dependencies.components,
  );
  protected readonly current = computed(() =>
    this.components().find((c) => c.componentId === this.selected()),
  );
  protected readonly selection = computed(() => (this.selected() ? [this.selected()!] : []));

  protected readonly marks = computed<Record<string, NodeMark>>(() => {
    const all = this.components();
    const current = this.current();
    const related = current && new Set([...current.dependencies, ...current.dependents]);
    const degree = (c: (typeof all)[0]) => c.dependencies.length + c.dependents.length;
    const most = Math.max(1, ...all.map(degree));
    return Object.fromEntries(
      all.map((c) => {
        const faded = related && c !== current && !related.has(c.componentId) ? 'faded' : '';
        if (this.colouring() === 'concerns') {
          const n = c.concerns.length;
          const serious = c.concerns.includes('SINGLE_POINT_OF_FAILURE');
          return [
            c.componentId,
            {
              tone: `${n ? (serious ? 'risk' : 'degraded') : ''} ${faded}`,
              glyph: n ? String(n) : '',
              text: n
                ? this.i18n.t('resilience.concernsText', { n })
                : this.i18n.t('resilience.noConcern'),
            },
          ];
        }
        const reach = c.hardDependents.length / Math.max(1, all.length - 1);
        return [
          c.componentId,
          {
            tone: faded,
            glyph: '',
            heat: this.colouring() === 'reach' ? reach : degree(c) / most,
            text:
              this.colouring() === 'reach'
                ? this.i18n.t('resilience.reachText', { n: this.i18n.number(reach * 100) })
                : this.i18n.t('resilience.degreeText', { n: degree(c) }),
          },
        ];
      }),
    );
  });
  protected readonly edgeMarks = computed<Record<string, string>>(() => {
    const id = this.selected();
    return id
      ? Object.fromEntries(
          this.studio.architecture
            .data()!
            .connections.map((e) => [
              e.id,
              e.sourceId === id || e.targetId === id ? 'lit' : 'faded',
            ]),
        )
      : {};
  });
  protected readonly concerns = computed(() => {
    const found = new Map<Concern, string[]>();
    this.components().forEach((c) =>
      c.concerns.forEach((x) => found.set(x, [...(found.get(x) ?? []), c.componentId])),
    );
    return [...found].map(([concern, ids]) => ({ concern, ids }));
  });

  protected pick(id: string): void {
    this.selected.update((s) => (s === id ? null : id));
  }
  protected list(ids: string[]): string {
    return ids.map(this.studio.nameOf).join(', ') || '—';
  }
  protected path(ids: string[]): string {
    return ids.map(this.studio.nameOf).join(' → ');
  }
  protected labels(values: string[]): string {
    return values.map((v) => this.i18n.label(v)).join(', ');
  }
}
