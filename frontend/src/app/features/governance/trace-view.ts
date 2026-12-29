import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Diagram, NodeMark } from '../../shared/diagram/diagram';
import { Badge } from '../../shared/ui/ui';
import { GovernanceStore } from './store';

/** Works both ways: from a component to its decisions, and from a decision to what it covers. */
@Component({
  selector: 'app-trace-view',
  imports: [RouterLink, TranslatePipe, LabelPipe, Diagram, Badge],
  template: `
    <div class="board">
      <section class="panel">
        <p class="muted">{{ 'governance.traceText' | t }}</p>
        <div class="blueprint drawing tall">
          <app-diagram
            [model]="store.architecture.data()!"
            [marks]="marks()"
            [edgeMarks]="edgeMarks()"
            [selectable]="true"
            [selection]="component() ? [component()!] : []"
            [label]="'governance.traceDiagram' | t"
            (picked)="pick({ component: $event === component() ? null : $event })"
          />
        </div>
      </section>
      <section class="panel">
        <header>
          <h2>
            {{
              component()
                ? ('governance.decisionsOf' | t: { name: store.nameOf(component()!) })
                : ('governance.allDecisions' | t)
            }}
          </h2>
          @if (component() || decision()) {
            <button type="button" class="btn quiet" (click)="pick({})">
              {{ 'action.clear' | t }}
            </button>
          }
        </header>
        <ul class="plain scroll" tabindex="0" [attr.aria-label]="'governance.total' | t">
          @for (r of rows(); track r.decision.id) {
            <li>
              <button
                type="button"
                class="pick"
                [attr.aria-pressed]="r.decision.id === decision()"
                (click)="pick({ decision: r.decision.id === decision() ? null : r.decision.id })"
              >
                <strong>{{ store.titleOf(r.decision.id) }}</strong>
                <span class="row"
                  ><span class="tag" [class.good]="r.decision.status === 'ACCEPTED'">{{
                    r.decision.status | label
                  }}</span
                  ><app-badge [value]="r.decision.reviewState"
                /></span>
              </button>
              @if (r.decision.id === decision()) {
                <div class="detail">
                  <p>{{ r.decision.content.decision }}</p>
                  <a
                    class="btn"
                    routerLink="../decisions"
                    [queryParams]="{ decision: r.decision.id }"
                    >{{ 'action.open' | t }}</a
                  >
                </div>
              }
            </li>
          } @empty {
            <li>
              <p class="muted">{{ 'governance.noDecision' | t }}</p>
              @if (component()) {
                <a class="btn" routerLink="../decisions" [queryParams]="{ for: component() }">{{
                  'governance.writeDecision' | t
                }}</a>
              }
            </li>
          }
        </ul>
      </section>
    </div>
  `,
  styles: `
    .board {
      display: grid;
      gap: 1.25rem;
      grid-template-columns: minmax(0, 1fr) minmax(17rem, 23rem);
      align-items: start;
    }
    @media (max-width: 62rem) {
      .board {
        grid-template-columns: minmax(0, 1fr);
      }
    }
    .drawing {
      margin-top: 0.75rem;
    }
    .detail {
      padding: 0.6rem 0.9rem;
      display: grid;
      gap: 0.6rem;
      justify-items: start;
      font-size: 0.9rem;
    }
    li > p {
      margin-bottom: 0.6rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TraceView {
  readonly decision = input<string>();
  readonly component = input<string>();
  protected readonly store = inject(GovernanceStore);
  private readonly i18n = inject(I18n);
  private readonly router = inject(Router);

  private readonly matrix = computed(() => this.store.matrix.data()!);
  protected readonly rows = computed(() => {
    const id = this.component();
    return this.matrix().decisions.filter((r) => !id || r.componentIds.includes(id));
  });
  private readonly row = computed(() =>
    this.matrix().decisions.find((r) => r.decision.id === this.decision()),
  );
  protected readonly marks = computed<Record<string, NodeMark>>(() => {
    const row = this.row();
    const covered = row && new Set(row.componentIds);
    return Object.fromEntries(
      this.matrix().components.map((c) => {
        const n = c.decisionIds.length;
        const tone = covered
          ? covered.has(c.componentId)
            ? 'primary'
            : 'faded'
          : n
            ? 'primary'
            : c.critical
              ? 'degraded'
              : '';
        return [
          c.componentId,
          {
            tone,
            glyph: n ? String(n) : c.critical ? '!' : '',
            text: this.i18n.t('governance.decisionCount', { n }),
          },
        ];
      }),
    );
  });
  protected readonly edgeMarks = computed<Record<string, string>>(() => {
    const row = this.row();
    return row
      ? Object.fromEntries(
          this.store.architecture
            .data()!
            .connections.map((e) => [e.id, row.connectionIds.includes(e.id) ? 'lit' : 'faded']),
        )
      : {};
  });

  protected pick(choice: { component?: string | null; decision?: string | null }): void {
    this.router.navigate([], { queryParams: { view: 'trace', ...choice } });
  }
}
