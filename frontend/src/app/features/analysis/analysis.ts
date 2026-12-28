import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api/api';
import {
  Analysis,
  AnalysisSummary,
  Architecture,
  Finding,
  SEVERITIES,
  Severity,
} from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { Loadable } from '../../shared/loadable';
import { Badge, EmptyView, StatusView } from '../../shared/ui/ui';

@Component({
  selector: 'app-analysis',
  imports: [RouterLink, TranslatePipe, LabelPipe, StatusView, EmptyView, Badge],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'analysis.title' | t }}</h1>
          <p>{{ 'analysis.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn primary" [disabled]="running()" (click)="run()">
          <i class="pi pi-search" aria-hidden="true"></i
          >{{ (running() ? 'analysis.running' : 'analysis.run') | t }}
        </button>
      </div>
      @if (running()) {
        <div
          class="progress"
          role="progressbar"
          [attr.aria-label]="'analysis.running' | t"
          aria-valuemin="0"
          [attr.aria-valuemax]="progress().total"
          [attr.aria-valuenow]="progress().completed"
        >
          <span [style.width.%]="(100 * progress().completed) / progress().total"></span>
        </div>
      }
      <app-status [state]="state" />
      @if (state.data(); as a) {
        <dl class="figures">
          @for (s of severities; track s) {
            <div>
              <dt>{{ s | label }}</dt>
              <dd>{{ a.severities[s] ?? 0 }}</dd>
            </div>
          }
          <div>
            <dt>{{ 'analysis.passed' | t }}</dt>
            <dd>
              {{ passed() }}<small>{{ 'analysis.ofRules' | t: { n: a.outcomes.length } }}</small>
            </dd>
          </div>
        </dl>
        <div class="split">
          <aside class="stack">
            <section class="panel">
              <h2>{{ 'analysis.metrics' | t }}</h2>
              <dl class="facts">
                <dt>{{ 'metric.cycles' | t }}</dt>
                <dd>{{ a.metrics.cycles }}</dd>
                <dt>{{ 'metric.chain' | t }}</dt>
                <dd>{{ a.metrics.longestSyncChain }}</dd>
                <dt>{{ 'metric.sync' | t }}</dt>
                <dd>{{ a.metrics.synchronousConnections }} / {{ a.metrics.connections }}</dd>
                <dt>{{ 'metric.parts' | t }}</dt>
                <dd>{{ a.metrics.weakComponents }}</dd>
                <dt>{{ 'metric.degree' | t }}</dt>
                <dd>{{ i18n.number(a.metrics.averageDegree, 2) }}</dd>
                <dt>{{ 'metric.path' | t }}</dt>
                <dd>
                  {{ i18n.number(a.metrics.criticalPathLatencyMs) }} ms{{
                    a.metrics.criticalPathLatencyComplete ? '' : ' *'
                  }}
                </dd>
              </dl>
              @if (a.metrics.criticalPath.length > 1) {
                <p class="path">{{ names(a.metrics.criticalPath, ' → ') }}</p>
              }
              @if (!a.metrics.criticalPathLatencyComplete) {
                <p class="muted small">* {{ 'metric.partial' | t }}</p>
              }
              @if (a.metrics.articulationPoints.length) {
                <h3>{{ 'metric.cut' | t }}</h3>
                <p class="small">{{ names(a.metrics.articulationPoints) }}</p>
              }
            </section>
            <section class="panel">
              <h2>{{ 'analysis.history' | t }}</h2>
              <ul class="plain history">
                @for (h of history.data(); track h.id) {
                  <li>
                    <button type="button" [attr.aria-current]="h.id === a.id" (click)="open(h.id)">
                      {{ i18n.date(h.createdAt)
                      }}<small
                        >{{
                          h.versionNumber
                            ? ('project.version' | t: { n: h.versionNumber })
                            : ('versions.working' | t)
                        }}
                        · {{ 'analysis.critical' | t: { n: h.severities.CRITICAL ?? 0 } }}</small
                      >
                    </button>
                  </li>
                }
              </ul>
            </section>
          </aside>
          <section class="panel">
            <header>
              <h2>{{ 'analysis.findings' | t: { n: visible().length } }}</h2>
              <div class="row">
                <select
                  class="input"
                  [attr.aria-label]="'field.severity' | t"
                  (change)="severity.set($any($event.target).value)"
                >
                  <option value="">{{ 'analysis.anySeverity' | t }}</option>
                  @for (s of severities; track s) {
                    <option [value]="s">{{ s | label }}</option>
                  }
                </select>
                <select
                  class="input"
                  [attr.aria-label]="'field.category' | t"
                  (change)="category.set($any($event.target).value)"
                >
                  <option value="">{{ 'catalog.all' | t }}</option>
                  @for (c of categories(); track c) {
                    <option [value]="c">{{ c | label }}</option>
                  }
                </select>
                <label class="check"
                  ><input
                    type="checkbox"
                    [checked]="unknown()"
                    (change)="unknown.set($any($event.target).checked)"
                  />{{ 'analysis.showUnknown' | t }}</label
                >
              </div>
            </header>
            @for (f of visible(); track $index) {
              <details>
                <summary>
                  <app-badge [value]="f.severity" /><span
                    ><strong>{{ f.name }}</strong
                    ><small>{{ f.message }}</small></span
                  ><code>{{ f.ruleId }}</code>
                </summary>
                <div class="body">
                  <p>
                    <span class="tag">{{ f.status | label }}</span>
                    <span class="tag">{{ f.category | label }}</span>
                  </p>
                  <dl>
                    <dt>{{ 'finding.impact' | t }}</dt>
                    <dd>{{ f.impact }}</dd>
                    <dt>{{ 'finding.recommendation' | t }}</dt>
                    <dd>{{ f.recommendation }}</dd>
                    @if (f.componentIds.length) {
                      <dt>{{ 'list.components' | t }}</dt>
                      <dd>{{ names(f.componentIds) }}</dd>
                    }
                    <dt>{{ 'finding.reference' | t }}</dt>
                    <dd>{{ f.reference }}</dd>
                  </dl>
                </div>
              </details>
            } @empty {
              <app-empty
                icon="check-circle"
                [heading]="'analysis.clean' | t"
                [text]="'analysis.cleanText' | t"
              />
            }
          </section>
        </div>
      } @else if (state.data() === null) {
        <app-empty icon="search" [heading]="'analysis.none' | t" [text]="'analysis.noneText' | t"
          ><button type="button" class="btn primary" [disabled]="running()" (click)="run()">
            {{ 'analysis.run' | t }}</button
          ><a class="btn" routerLink="../designer">{{ 'tab.designer' | t }}</a></app-empty
        >
      }
    </div>
  `,
  styles: `
    .progress {
      height: 6px;
      background: var(--surface-2);
      border-radius: 3px;
      overflow: hidden;
      span {
        display: block;
        height: 100%;
        background: var(--primary);
        transition: width 0.1s;
      }
    }
    .facts {
      display: grid;
      grid-template-columns: 1fr auto;
      gap: 0.35rem 0.75rem;
      font-size: 0.875rem;
      margin-top: 0.6rem;
      dt {
        color: var(--ink-2);
      }
      dd {
        font-weight: 600;
        font-variant-numeric: tabular-nums;
      }
    }
    .path {
      margin-top: 0.75rem;
      padding-top: 0.75rem;
      border-top: 1px solid var(--line);
      font-size: 0.8125rem;
    }
    .small {
      font-size: 0.8125rem;
    }
    h3 {
      margin-top: 0.75rem;
    }
    .history button {
      width: 100%;
      text-align: left;
      padding: 0.45rem 0.5rem;
      border: 0;
      background: none;
      color: inherit;
      font: 550 0.86rem var(--font-sans);
      cursor: pointer;
      small {
        display: block;
        color: var(--ink-2);
        font-weight: 400;
      }
      &:hover,
      &[aria-current='true'] {
        background: var(--primary-soft);
      }
    }
    select {
      width: auto;
    }
    details {
      border-top: 1px solid var(--line);
    }
    summary {
      display: grid;
      grid-template-columns: 7.2rem minmax(0, 1fr) auto;
      gap: 0.75rem;
      align-items: baseline;
      padding: 0.7rem 0;
      cursor: pointer;
      list-style: none;
      strong {
        display: block;
        font-weight: 650;
      }
      small {
        color: var(--ink-2);
        font-size: 0.86rem;
      }
      code {
        color: var(--ink-2);
      }
      &:hover strong {
        color: var(--primary);
      }
    }
    .body {
      padding: 0 0 1rem 7.95rem;
      display: grid;
      gap: 0.6rem;
      dl {
        display: grid;
        gap: 0.15rem;
        font-size: 0.9rem;
      }
      dt {
        font-weight: 650;
        margin-top: 0.4rem;
      }
    }
    @media (max-width: 48rem) {
      summary {
        grid-template-columns: 1fr auto;
        span {
          grid-column: 1 / -1;
          grid-row: 2;
        }
      }
      .body {
        padding-left: 0;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AnalysisPage {
  readonly projectId = input.required<string>();
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  private readonly destroy = inject(DestroyRef);

  protected readonly severities = SEVERITIES;
  protected readonly state = new Loadable<Analysis | null>();
  protected readonly history = new Loadable<AnalysisSummary[]>();
  private readonly architecture = new Loadable<Architecture>();
  protected readonly running = signal(false);
  protected readonly progress = signal({ completed: 0, total: 1 });
  protected readonly severity = signal<Severity | ''>('');
  protected readonly category = signal('');
  protected readonly unknown = signal(false);

  private readonly nameOf = computed(
    () => new Map(this.architecture.data()?.components.map((c) => [c.id, c.name])),
  );
  protected readonly passed = computed(
    () => this.state.data()?.outcomes.filter((o) => o.state === 'PASSED').length ?? 0,
  );
  protected readonly categories = computed(() =>
    [...new Set(this.state.data()?.findings.map((f) => f.category))].sort(),
  );
  protected readonly visible = computed<Finding[]>(() =>
    (this.state.data()?.findings ?? [])
      .filter(
        (f) =>
          (!this.severity() || f.severity === this.severity()) &&
          (!this.category() || f.category === this.category()),
      )
      .filter((f) => this.unknown() || f.status !== 'INSUFFICIENT_INFORMATION')
      .sort((a, b) => SEVERITIES.indexOf(a.severity) - SEVERITIES.indexOf(b.severity)),
  );

  constructor() {
    effect(() => {
      const id = this.projectId();
      untracked(() => {
        this.state.load(this.api.latestAnalysis(id));
        this.history.load(this.api.analyses(id));
        this.architecture.load(this.api.architecture(id));
      });
    });
  }

  protected names(ids: string[], separator = ', '): string {
    return ids
      .map((id) => this.nameOf().get(id) ?? this.i18n.t('analysis.removed'))
      .join(separator);
  }
  protected open(id: string): void {
    this.state.load(this.api.analysis(this.projectId(), id));
  }
  protected run(): void {
    this.running.set(true);
    this.progress.set({ completed: 0, total: 1 });
    this.api
      .runAnalysis(this.projectId())
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (event) => {
          if (event.name === 'progress') {
            this.progress.set(event.data as { completed: number; total: number });
          } else if (event.name === 'result') {
            this.state.data.set(event.data as Analysis);
          }
        },
        error: (error) => {
          this.running.set(false);
          this.notifier.failure(error);
        },
        complete: () => {
          this.running.set(false);
          this.history.retry();
          this.architecture.retry();
        },
      });
  }
}
