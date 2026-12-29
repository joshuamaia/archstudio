import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SEVERITIES } from '../../core/api/models';
import { I18n, TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { axes, Chart, ChartTokens, legend } from '../../shared/charts/chart';
import { Badge, Gauge } from '../../shared/ui/ui';
import { AskBox } from '../advisor/ask-box';
import { describeRule, GovernanceStore } from './store';

@Component({
  selector: 'app-governance-panel',
  imports: [RouterLink, TranslatePipe, Chart, Badge, Gauge, AskBox],
  template: `
    @if (metrics(); as m) {
      <div class="top">
        <section class="panel score">
          <h2>{{ 'indicator.governance' | t }}</h2>
          <app-gauge [value]="m.governanceScore" [label]="'indicator.governance' | t" />
          <p class="muted">{{ 'indicator.notice' | t }}</p>
        </section>
        <dl class="figures">
          <div>
            <dt>{{ 'governance.total' | t }}</dt>
            <dd>{{ m.decisions }}</dd>
          </div>
          <div>
            <dt>{{ 'governance.accepted' | t }}</dt>
            <dd>{{ m.byStatus.ACCEPTED ?? 0 }}</dd>
          </div>
          <div>
            <dt>{{ 'governance.pending' | t }}</dt>
            <dd>
              <a routerLink="." [queryParams]="{ view: 'alerts' }">{{ m.pendingReview }}</a>
            </dd>
          </div>
          <div>
            <dt>{{ 'governance.conflicting' | t }}</dt>
            <dd>
              <a routerLink="." [queryParams]="{ view: 'alerts' }">{{ m.potentialConflicts }}</a>
            </dd>
          </div>
          <div>
            <dt>{{ 'governance.coverage' | t }}</dt>
            <dd>
              <a routerLink="." [queryParams]="{ view: 'matrix' }"
                >{{ i18n.number(m.documentationCoverage) }}%</a
              >
            </dd>
          </div>
          <div>
            <dt>{{ 'governance.criticalCoverage' | t }}</dt>
            <dd>
              {{ i18n.number(m.criticalCoverage) }}{{ m.criticalCoverage === null ? '' : '%' }}
            </dd>
          </div>
          <div>
            <dt>{{ 'indicator.drift' | t }}</dt>
            <dd>
              <a routerLink="." [queryParams]="{ view: 'drift' }">{{
                i18n.number(m.driftScore)
              }}</a>
              <small>{{ 'indicator.lower' | t }}</small>
            </dd>
          </div>
          <div>
            <dt>{{ 'indicator.resilience' | t }}</dt>
            <dd>
              <a routerLink="../resilience">{{ i18n.number(m.resilience?.resilience) }}</a>
              <small>{{ 'indicator.higher' | t }}</small>
            </dd>
          </div>
        </dl>
      </div>
      <div class="grid-2">
        <section class="panel">
          <h2>{{ 'governance.alertsBySeverity' | t }}</h2>
          <ul class="plain">
            @for (s of severities(); track s.severity) {
              <li class="severity">
                <app-badge [value]="s.severity" />
                <span class="bar" aria-hidden="true"><span [style.width.%]="s.share"></span></span>
                <strong class="num">{{ s.count }}</strong>
              </li>
            }
          </ul>
        </section>
        <section class="panel">
          <h2>{{ 'governance.criticalWithout' | t }}</h2>
          <ul class="plain">
            @for (id of m.criticalWithoutDecision; track id) {
              <li class="missing">
                <a routerLink="." [queryParams]="{ view: 'trace', component: id }">{{
                  store.nameOf(id)
                }}</a>
                <a class="btn" routerLink="../decisions" [queryParams]="{ for: id }"
                  >{{ 'governance.writeDecision' | t
                  }}<span class="sr-only">: {{ store.nameOf(id) }}</span></a
                >
              </li>
            } @empty {
              <li class="muted">{{ 'governance.criticalNone' | t }}</li>
            }
          </ul>
        </section>
        <section class="panel">
          @if (history().length > 1) {
            <app-chart
              [heading]="'governance.evolution' | t"
              [option]="evolution()"
              [table]="table()"
              [height]="230"
            />
          } @else {
            <h2>{{ 'governance.evolution' | t }}</h2>
            <p class="muted">{{ 'governance.evolutionNone' | t }}</p>
          }
        </section>
        <section class="panel">
          <h2>{{ 'governance.conflicts' | t }}</h2>
          <ul class="plain">
            @for (c of store.matrix.data()!.conflicts; track $index) {
              <li class="conflict">
                {{
                  'governance.conflictText'
                    | t
                      : {
                          a: store.titleOf(c.firstId),
                          ruleA: rule(c.type, c.subject, c.firstRule),
                          b: store.titleOf(c.secondId),
                          ruleB: rule(c.type, c.subject, c.secondRule),
                          component: store.nameOf(c.componentId),
                        }
                }}
              </li>
            } @empty {
              <li class="muted">{{ 'governance.noConflicts' | t }}</li>
            }
          </ul>
        </section>
      </div>
      <section class="panel">
        <app-ask-box
          [projectId]="store.projectId()"
          [questions]="questions"
          [focus]="{ governance: true }"
        />
      </section>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 1.25rem;
      min-width: 0;
    }
    .top {
      display: grid;
      gap: 1.25rem;
      grid-template-columns: minmax(15rem, 19rem) minmax(0, 1fr);
      align-items: start;
    }
    @media (max-width: 62rem) {
      .top {
        grid-template-columns: minmax(0, 1fr);
      }
    }
    .score {
      display: grid;
      gap: 0.75rem;
      justify-items: center;
      h2 {
        justify-self: start;
      }
      p {
        font-size: 0.8125rem;
      }
    }
    dd a {
      color: inherit;
      text-underline-offset: 4px;
      text-decoration-thickness: 1px;
    }
    .severity {
      display: grid;
      grid-template-columns: 7.5rem minmax(0, 1fr) 2rem;
      gap: 0.75rem;
      align-items: center;
      padding: 0.35rem 0;
      .bar {
        margin: 0;
      }
    }
    .missing {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 0.5rem;
      padding: 0.35rem 0;
      border-bottom: 1px solid var(--line);
      > a:first-child {
        min-height: 1.5rem;
        overflow-wrap: anywhere;
      }
    }
    .conflict {
      padding: 0.4rem 0;
      font-size: 0.9rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PanelView {
  protected readonly store = inject(GovernanceStore);
  protected readonly i18n = inject(I18n);
  protected readonly questions: TextKey[] = [
    'ask.reviewFirst',
    'ask.inconsistencies',
    'ask.newDecision',
    'ask.summary',
  ];
  protected readonly metrics = computed(() => this.store.panel.data()?.metrics);
  protected readonly severities = computed(() => {
    const counts = this.metrics()!.alertsBySeverity;
    const most = Math.max(1, ...Object.values(counts));
    return SEVERITIES.map((severity) => ({
      severity,
      count: counts[severity] ?? 0,
      share: ((counts[severity] ?? 0) / most) * 100,
    }));
  });
  /** Oldest first. */
  protected readonly history = computed(() =>
    [...this.store.panel.data()!.history].sort((a, b) => a.createdAt.localeCompare(b.createdAt)),
  );
  private readonly labels = computed(() =>
    this.history().map(
      (h) =>
        `${this.i18n.date(h.createdAt, false)}${h.versionNumber ? ` v${h.versionNumber}` : ''}`,
    ),
  );
  private readonly lines = computed(() => [
    {
      name: this.i18n.t('indicator.governance'),
      data: this.history().map((h) => h.metrics.governanceScore),
    },
    {
      name: this.i18n.t('indicator.resilience'),
      data: this.history().map((h) => h.metrics.resilience?.resilience ?? null),
    },
    {
      name: this.i18n.t('indicator.drift'),
      data: this.history().map((h) => h.metrics.driftScore),
    },
  ]);
  protected readonly evolution = computed(() => {
    const [labels, lines] = [this.labels(), this.lines()];
    return (t: ChartTokens) => {
      const base = axes(t, labels, (v) => this.i18n.number(v));
      return {
        ...base,
        yAxis: { ...(base['yAxis'] as object), min: 0, max: 100 },
        ...legend(t),
        grid: { left: 8, right: 16, top: 44, bottom: 8, containLabel: true },
        series: lines.map((l) => ({
          type: 'line',
          ...l,
          symbolSize: 8,
          connectNulls: true,
          lineStyle: { width: 2 },
        })),
      };
    };
  });
  protected readonly table = computed(() => ({
    head: [this.i18n.t('field.date'), ...this.lines().map((l) => l.name)],
    rows: this.labels().map((label, i) => [
      label,
      ...this.lines().map((l) => this.i18n.number(l.data[i], 1)),
    ]),
  }));

  protected rule(type: string, subject: string | null, rule: string): string {
    // The rule already starts with the property or indicator, when it has one.
    const text = describeRule(this.i18n, rule);
    return subject ? text : `${this.i18n.label(type)} ${text}`;
  }
}
