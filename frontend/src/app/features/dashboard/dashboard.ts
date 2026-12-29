import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api/api';
import type { Dashboard } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { axes, Chart, ChartTokens } from '../../shared/charts/chart';
import { Loadable } from '../../shared/loadable';
import { EmptyView, Gauge, StatusView } from '../../shared/ui/ui';

@Component({
  selector: 'app-dashboard',
  imports: [RouterLink, TranslatePipe, LabelPipe, Chart, Gauge, StatusView, EmptyView],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'dashboard.title' | t }}</h1>
          <p>{{ 'dashboard.subtitle' | t }}</p>
        </div>
        <a class="btn primary" routerLink="/projects" [queryParams]="{ new: 1 }"
          ><i class="pi pi-plus" aria-hidden="true"></i>{{ 'projects.new' | t }}</a
        >
      </div>
      <app-status [state]="state" />
      @if (state.data(); as d) {
        <div class="top">
          <section class="panel score">
            <h2>{{ 'dashboard.averageScore' | t }}</h2>
            <app-gauge [value]="d.averageScore" [label]="'dashboard.averageScore' | t" />
            <p class="muted">{{ 'score.notice' | t }}</p>
          </section>
          <div class="stack">
            <dl class="figures">
              <div>
                <dt>{{ 'dashboard.projects' | t }}</dt>
                <dd>{{ i18n.number(d.projects) }}</dd>
              </div>
              <div>
                <dt>{{ 'dashboard.architectures' | t }}</dt>
                <dd>{{ i18n.number(d.architectures) }}</dd>
              </div>
              <div>
                <dt>{{ 'dashboard.versions' | t }}</dt>
                <dd>{{ i18n.number(d.versions) }}</dd>
              </div>
              <div>
                <dt>{{ 'dashboard.components' | t }}</dt>
                <dd>{{ i18n.number(d.components) }}</dd>
              </div>
              <div>
                <dt>{{ 'dashboard.analyses' | t }}</dt>
                <dd>{{ i18n.number(d.analyses) }}</dd>
              </div>
              <div>
                <dt>{{ 'dashboard.critical' | t }}</dt>
                <dd [class.critical]="d.criticalRisks">{{ i18n.number(d.criticalRisks) }}</dd>
              </div>
            </dl>
            <section class="panel">
              @if (d.evolution.length) {
                <app-chart
                  [heading]="'dashboard.evolution' | t"
                  [option]="evolution()"
                  [table]="table()"
                  [height]="190"
                />
              } @else {
                <h2>{{ 'dashboard.evolution' | t }}</h2>
                <p class="muted">{{ 'dashboard.noEvolution' | t }}</p>
              }
            </section>
          </div>
        </div>
        <section class="panel governance">
          <h2>{{ 'dashboard.governance' | t }}</h2>
          @if (d.governance.projects) {
            <dl class="figures">
              <div>
                <dt>{{ 'indicator.resilience' | t }}</dt>
                <dd>
                  {{ i18n.number(d.governance.resilience)
                  }}<small>{{ 'indicator.higher' | t }}</small>
                </dd>
              </div>
              <div>
                <dt>{{ 'indicator.governance' | t }}</dt>
                <dd>
                  {{ i18n.number(d.governance.governance)
                  }}<small>{{ 'indicator.higher' | t }}</small>
                </dd>
              </div>
              <div>
                <dt>{{ 'indicator.drift' | t }}</dt>
                <dd>
                  {{ i18n.number(d.governance.drift) }}<small>{{ 'indicator.lower' | t }}</small>
                </dd>
              </div>
              <div>
                <dt>{{ 'governance.alerts' | t }}</dt>
                <dd>{{ i18n.number(d.governance.openAlerts) }}</dd>
              </div>
              <div>
                <dt>{{ 'governance.pending' | t }}</dt>
                <dd>{{ i18n.number(d.governance.pendingReviews) }}</dd>
              </div>
            </dl>
            <h3>{{ 'dashboard.attention' | t }}</h3>
            <ul class="plain list">
              @for (p of d.governance.attention; track p.projectId) {
                <li>
                  <a
                    [routerLink]="['/projects', p.projectId, 'governance']"
                    [queryParams]="{ view: 'alerts' }"
                    >{{ p.name }}</a
                  >
                  <span class="muted">{{
                    'dashboard.attentionCard'
                      | t: { alerts: p.openAlerts, reviews: p.pendingReviews }
                  }}</span>
                  <strong class="num">{{ i18n.number(p.governance) }}</strong>
                </li>
              } @empty {
                <li class="muted">{{ 'dashboard.attentionNone' | t }}</li>
              }
            </ul>
          } @else {
            <p class="muted">{{ 'dashboard.governanceNone' | t }}</p>
          }
        </section>
        <div class="grid-2">
          <section class="panel">
            <header>
              <h2>{{ 'dashboard.recent' | t }}</h2>
              <a routerLink="/projects">{{ 'dashboard.all' | t }}</a>
            </header>
            @if (d.recent.length) {
              <ul class="plain list">
                @for (p of d.recent; track p.id) {
                  <li>
                    <a [routerLink]="['/projects', p.id]">
                      @if (p.favorite) {
                        <i class="pi pi-star-fill" [attr.aria-label]="'projects.favorite' | t"></i>
                      }
                      {{ p.name }}</a
                    >
                    <span class="muted">{{
                      'dashboard.cardMeta'
                        | t: { components: p.components, date: i18n.date(p.updatedAt, false) }
                    }}</span>
                    <strong class="num">{{ i18n.number(p.score, 1) }}</strong>
                  </li>
                }
              </ul>
            } @else {
              <app-empty
                icon="folder"
                [heading]="'projects.empty' | t"
                [text]="'projects.emptyText' | t"
              />
            }
          </section>
          <section class="panel">
            <header>
              <h2>{{ 'dashboard.simulations' | t }}</h2>
            </header>
            @if (d.latestSimulations.length) {
              <ul class="plain list">
                @for (s of d.latestSimulations; track s.id) {
                  <li>
                    <a
                      [routerLink]="['/projects', s.projectId, 'simulation']"
                      [queryParams]="{ run: s.id }"
                      >{{ s.name }}</a
                    >
                    <span class="muted">{{ s.projectName }} · {{ s.status | label }}</span>
                    <strong class="num">{{
                      s.availability === null ? '—' : i18n.number(s.availability, 1) + '%'
                    }}</strong>
                  </li>
                }
              </ul>
            } @else {
              <p class="muted">{{ 'dashboard.noSimulations' | t }}</p>
            }
          </section>
          @if (d.favorites.length) {
            <section class="panel">
              <header>
                <h2>{{ 'dashboard.favorites' | t }}</h2>
              </header>
              <ul class="plain list">
                @for (p of d.favorites; track p.id) {
                  <li>
                    <a [routerLink]="['/projects', p.id]">{{ p.name }}</a><span class="muted">{{
                      p.category
                    }}</span
                    ><strong class="num">{{ i18n.number(p.score, 1) }}</strong>
                  </li>
                }
              </ul>
            </section>
          }
        </div>
      }
    </div>
  `,
  styles: `
    .top {
      display: grid;
      gap: 1.25rem;
      grid-template-columns: minmax(15rem, 19rem) minmax(0, 1fr);
    }
    .score {
      display: grid;
      gap: 0.75rem;
      justify-items: center;
      align-content: space-between;
      h2 {
        justify-self: start;
      }
      p {
        font-size: 0.8125rem;
      }
    }
    .governance {
      display: grid;
      gap: 1rem;
    }
    .critical {
      color: var(--bad);
    }
    .list li {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      gap: 0.1rem 0.75rem;
      align-items: center;
      padding: 0.55rem 0;
      border-bottom: 1px solid var(--line);
      &:last-child {
        border: 0;
      }
    }
    .list a {
      font-weight: 600;
      text-decoration: none;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      &:hover {
        text-decoration: underline;
      }
    }
    .list strong {
      grid-area: 1 / 2 / 3 / 3;
    }
    .list .muted {
      font-size: 0.8125rem;
    }
    .pi-star-fill {
      color: var(--warn);
      font-size: 0.75rem;
      margin-right: 0.35rem;
    }
    @media (max-width: 62rem) {
      .top {
        grid-template-columns: minmax(0, 1fr);
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardPage {
  protected readonly i18n = inject(I18n);
  protected readonly state = new Loadable<Dashboard>();

  protected readonly evolution = computed(() => {
    const points = this.state.data()!.evolution;
    return (t: ChartTokens) => ({
      ...axes(
        t,
        points.map((p) => this.i18n.date(`${p.day}T12:00:00`, false)),
        (v) => this.i18n.number(v),
      ),
      yAxis: { ...(axes(t, [], (v) => this.i18n.number(v))['yAxis'] as object), min: 0, max: 100 },
      grid: { left: 8, right: 16, top: 12, bottom: 8, containLabel: true },
      series: [
        {
          type: 'line',
          name: this.i18n.t('dashboard.averageScore'),
          data: points.map((p) => p.averageScore),
          symbolSize: 8,
          lineStyle: { width: 2 },
        },
      ],
    });
  });
  protected readonly table = computed(() => ({
    head: [
      this.i18n.t('field.date'),
      this.i18n.t('dashboard.averageScore'),
      this.i18n.t('dashboard.analyses'),
    ],
    rows: this.state
      .data()!
      .evolution.map((p) => [
        this.i18n.date(`${p.day}T12:00:00`, false),
        this.i18n.number(p.averageScore, 1),
        p.analyses,
      ]),
  }));

  constructor() {
    this.state.load(inject(Api).dashboard());
  }
}
