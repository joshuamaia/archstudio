import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api/api';
import type { Analysis, Score } from '../../core/api/models';
import { SEVERITIES } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { axes, Chart, ChartTokens, legend } from '../../shared/charts/chart';
import { Loadable } from '../../shared/loadable';
import { Badge, EmptyView, Gauge, StatusView } from '../../shared/ui/ui';

@Component({
  selector: 'app-score',
  imports: [RouterLink, TranslatePipe, LabelPipe, Chart, Gauge, Badge, StatusView, EmptyView],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'score.title' | t }}</h1>
          <p>{{ 'score.notice' | t }}</p>
        </div>
      </div>
      <app-status [state]="state" />
      @if (state.data(); as scores) {
        @if (selected(); as s) {
          <div class="split">
            <section class="panel gauge">
              <label class="field"
                ><span>{{ 'score.evaluation' | t }}</span
                ><select class="input" (change)="selectedId.set($any($event.target).value)">
                  @for (o of scores; track o.id) {
                    <option [value]="o.id">{{ title(o) }}</option>
                  }
                </select></label
              >
              <app-gauge [value]="s.overall" [label]="'score.title' | t" />
              <p class="muted">{{ 'score.coverage' | t: { n: i18n.number(s.coverage) } }}</p>
              <label class="field"
                ><span>{{ 'score.compareWith' | t }}</span
                ><select class="input" (change)="comparedId.set($any($event.target).value)">
                  <option value="">—</option>
                  @for (o of scores; track o.id) {
                    @if (o.id !== s.id) {
                      <option [value]="o.id">{{ title(o) }}</option>
                    }
                  }
                </select></label
              >
              @if (compared(); as c) {
                <p
                  class="notice"
                  [class.good]="s.overall > c.overall"
                  [class.bad]="s.overall < c.overall"
                >
                  {{ 'score.difference' | t: { n: signed(s.overall - c.overall) } }}
                </p>
              }
            </section>
            <section class="panel">
              <app-chart
                [heading]="'score.radar' | t"
                [option]="radar()"
                [table]="radarTable()"
                [height]="340"
              />
            </section>
          </div>
          <section class="panel">
            <h2>{{ 'score.dimensions' | t }}</h2>
            @for (d of s.dimensions; track d.dimension) {
              <details>
                <summary>
                  <strong>{{ d.dimension | label }}</strong><span class="bar" aria-hidden="true"
                    ><span [style.width.%]="d.score ?? 0"></span></span
                  ><span class="num">{{
                    d.score === null ? ('score.notApplicable' | t) : i18n.number(d.score, 1)
                  }}</span
                  ><small class="muted">{{
                    'score.weight' | t: { n: i18n.number(d.weight, 2) }
                  }}</small>
                </summary>
                @if (d.deductions.length) {
                  <table class="data">
                    <thead>
                      <tr>
                        <th scope="col">{{ 'score.rule' | t }}</th>
                        <th scope="col" class="num">{{ 'score.points' | t }}</th>
                        <th scope="col" class="num">{{ 'score.occurrences' | t }}</th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (x of d.deductions; track x.ruleId) {
                        <tr>
                          <td>
                            {{ ruleName(x.ruleId) }} <code>{{ x.ruleId }}</code>
                          </td>
                          <td class="num">−{{ i18n.number(x.points, 1) }}</td>
                          <td class="num">{{ x.findings }}</td>
                        </tr>
                      }
                    </tbody>
                  </table>
                } @else {
                  <p class="muted">
                    {{ (d.score === null ? 'score.noRules' : 'score.noDeductions') | t }}
                  </p>
                }
              </details>
            }
          </section>
          <div class="grid-2">
            <section class="panel">
              <app-chart
                [heading]="'score.history' | t"
                [option]="history()"
                [table]="historyTable()"
              />
            </section>
            <section class="panel">
              <app-chart [heading]="'score.risks' | t" [option]="risks()" [table]="risksTable()" />
            </section>
          </div>
          @if (priorities().length) {
            <section class="panel">
              <h2>{{ 'score.priorities' | t }}</h2>
              <ol>
                @for (p of priorities(); track p.ruleId) {
                  <li>
                    <app-badge [value]="p.severity" />
                    <div>
                      <strong>{{ p.name }}</strong>
                      <p>{{ p.recommendation }}</p>
                    </div>
                    <span class="num">{{ 'score.gain' | t: { n: i18n.number(p.points, 1) } }}</span>
                  </li>
                }
              </ol>
            </section>
          }
        } @else {
          <app-empty icon="gauge" [heading]="'score.none' | t" [text]="'analysis.noneText' | t"
            ><a class="btn primary" routerLink="../analysis">{{ 'tab.analysis' | t }}</a></app-empty
          >
        }
      }
    </div>
  `,
  styles: `
    .gauge {
      display: grid;
      gap: 0.9rem;
      justify-items: center;
      .field {
        width: 100%;
      }
    }
    details {
      border-top: 1px solid var(--line);
      &:first-of-type {
        margin-top: 0.6rem;
      }
    }
    summary {
      display: grid;
      grid-template-columns: 11rem minmax(0, 1fr) 5.5rem 5.5rem;
      gap: 1rem;
      align-items: center;
      padding: 0.55rem 0;
      cursor: pointer;
      list-style: none;
    }
    .bar {
      height: 8px;
      background: var(--surface-2);
      border-radius: 0 4px 4px 0;
      overflow: hidden;
      span {
        display: block;
        height: 100%;
        background: var(--primary);
        border-radius: 0 4px 4px 0;
      }
    }
    ol {
      padding: 0;
      margin-top: 0.6rem;
      list-style: none;
      li {
        display: grid;
        grid-template-columns: 7.2rem minmax(0, 1fr) auto;
        gap: 0.75rem;
        padding: 0.6rem 0;
        border-top: 1px solid var(--line);
        p {
          color: var(--ink-2);
          font-size: 0.9rem;
        }
      }
    }
    @media (max-width: 48rem) {
      summary,
      ol li {
        grid-template-columns: 1fr auto;
      }
      .bar {
        grid-column: 1 / -1;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ScorePage {
  readonly projectId = input.required<string>();
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  protected readonly state = new Loadable<Score[]>();
  private readonly analysis = new Loadable<Analysis>();
  protected readonly selectedId = signal('');
  protected readonly comparedId = signal('');
  protected readonly selected = computed(
    () => this.state.data()?.find((s) => s.id === this.selectedId()) ?? this.state.data()?.[0],
  );
  protected readonly compared = computed(() =>
    this.state.data()?.find((s) => s.id === this.comparedId() && s !== this.selected()),
  );

  constructor() {
    effect(() => {
      const id = this.projectId();
      untracked(() => this.state.load(this.api.scores(id)));
    });
    effect(() => {
      const execution = this.selected()?.executionId;
      if (execution) {
        untracked(() => this.analysis.load(this.api.analysis(this.projectId(), execution)));
      }
    });
  }

  protected title(s: Score): string {
    return `${s.versionNumber ? this.i18n.t('project.version', { n: s.versionNumber }) : this.i18n.t('versions.working')} · ${this.i18n.date(s.createdAt)}`;
  }
  protected signed(value: number): string {
    return (value > 0 ? '+' : '') + this.i18n.number(value, 1);
  }
  protected ruleName(id: string): string {
    return this.analysis.data()?.findings.find((f) => f.ruleId === id)?.name ?? '';
  }

  protected readonly radar = computed(() => {
    const s = this.selected()!;
    const c = this.compared();
    const values = (x: Score) =>
      s.dimensions.map((d) => x.dimensions.find((e) => e.dimension === d.dimension)?.score ?? 0);
    return (t: ChartTokens) => ({
      ...(c ? legend(t) : {}),
      tooltip: {
        trigger: 'item',
        backgroundColor: t.surface,
        borderColor: t.line,
        textStyle: { color: t.ink },
      },
      radar: {
        radius: '68%',
        center: ['50%', '54%'],
        indicator: s.dimensions.map((d) => ({
          name: this.i18n.label(d.dimension) + (d.score === null ? ' (n/a)' : ''),
          max: 100,
        })),
        axisName: { color: t.muted, fontSize: 12 },
        splitLine: { lineStyle: { color: t.line } },
        splitArea: { show: false },
        axisLine: { lineStyle: { color: t.line } },
      },
      series: [
        {
          type: 'radar',
          symbolSize: 7,
          data: [
            {
              name: this.title(s),
              value: values(s),
              lineStyle: { width: 2 },
              areaStyle: { opacity: 0.12 },
            },
            ...(c
              ? [{ name: this.title(c), value: values(c), lineStyle: { width: 2, type: 'dashed' } }]
              : []),
          ],
        },
      ],
    });
  });
  protected readonly radarTable = computed(() => {
    const c = this.compared();
    return {
      head: [
        this.i18n.t('score.dimensions'),
        this.title(this.selected()!),
        ...(c ? [this.title(c)] : []),
      ],
      rows: this.selected()!.dimensions.map((d) => [
        this.i18n.label(d.dimension),
        this.i18n.number(d.score, 1),
        ...(c
          ? [this.i18n.number(c.dimensions.find((x) => x.dimension === d.dimension)?.score, 1)]
          : []),
      ]),
    };
  });
  private readonly timeline = computed(() => [...this.state.data()!].reverse());
  protected readonly history = computed(() => {
    const items = this.timeline();
    return (t: ChartTokens) => {
      const a = axes(
        t,
        items.map((s) => this.title(s)),
        (v) => this.i18n.number(v),
      );
      return {
        ...a,
        yAxis: { ...(a['yAxis'] as object), min: 0, max: 100 },
        series: [
          {
            type: 'line',
            name: this.i18n.t('score.title'),
            data: items.map((s) => s.overall),
            symbolSize: 8,
            lineStyle: { width: 2 },
          },
        ],
      };
    };
  });
  protected readonly historyTable = computed(() => ({
    head: [this.i18n.t('score.evaluation'), this.i18n.t('score.title')],
    rows: this.timeline().map((s) => [this.title(s), this.i18n.number(s.overall, 1)]),
  }));

  private readonly counts = computed(() =>
    SEVERITIES.filter((s) => s !== 'INFO').map((s) => ({
      severity: s,
      n: this.analysis.data()?.severities[s] ?? 0,
    })),
  );
  protected readonly risks = computed(() => {
    const items = this.counts();
    return (t: ChartTokens) => ({
      ...axes(
        t,
        items.map((i) => this.i18n.label(i.severity)),
        (v) => this.i18n.number(v),
      ),
      series: [
        {
          type: 'bar',
          name: this.i18n.t('score.risks'),
          data: items.map((i) => i.n),
          barMaxWidth: 46,
          itemStyle: { borderRadius: [4, 4, 0, 0] },
          label: { show: true, position: 'top', color: t.ink },
        },
      ],
    });
  });
  protected readonly risksTable = computed(() => ({
    head: [this.i18n.t('field.severity'), this.i18n.t('score.occurrences')],
    rows: this.counts().map((i) => [this.i18n.label(i.severity), i.n]),
  }));

  /** Rules that remove more points, considering the weight of each dimension. */
  protected readonly priorities = computed(() => {
    const s = this.selected();
    const findings = this.analysis.data()?.findings ?? [];
    if (!s) {
      return [];
    }
    const scored = s.dimensions.filter((d) => d.score !== null);
    const total = scored.reduce((sum, d) => sum + d.weight, 0) || 1;
    const points = new Map<string, number>();
    scored.forEach((d) =>
      d.deductions.forEach((x) =>
        points.set(x.ruleId, (points.get(x.ruleId) ?? 0) + (x.points * d.weight) / total),
      ),
    );
    return [...points]
      .sort((a, b) => b[1] - a[1])
      .flatMap(([ruleId, value]) => {
        const f = findings.find(
          (x) => x.ruleId === ruleId && x.status !== 'INSUFFICIENT_INFORMATION',
        );
        return f
          ? [
              {
                ruleId,
                points: value,
                severity: f.severity,
                name: f.name,
                recommendation: f.recommendation,
              },
            ]
          : [];
      })
      .slice(0, 6);
  });
}
