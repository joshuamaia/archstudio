import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import type { Observable } from 'rxjs';
import { Api } from '../../core/api/api';
import { Resolution, RESOLUTIONS, ReviewAlert, SEVERITIES } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { Loadable } from '../../shared/loadable';
import { Badge, StatusView } from '../../shared/ui/ui';
import { EvidenceView } from './evidence-view';
import { GovernanceStore } from './store';

/** Alerts and the review workflow. The system raises the question and people answer it. */
@Component({
  selector: 'app-alerts-view',
  imports: [RouterLink, TranslatePipe, LabelPipe, Badge, StatusView, EvidenceView],
  template: `
    <p class="notice">
      <i class="pi pi-info-circle" aria-hidden="true"></i>{{ 'governance.never' | t }}
    </p>
    <div class="split">
      <section class="panel">
        <h2>{{ 'governance.alerts' | t }}</h2>
        <div class="filters">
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
            [attr.aria-label]="'field.type' | t"
            (change)="classification.set($any($event.target).value)"
          >
            <option value="">{{ 'governance.anyClass' | t }}</option>
            <option value="INCOMPATIBLE">{{ 'INCOMPATIBLE' | label }}</option>
            <option value="NEEDS_EVALUATION">{{ 'NEEDS_EVALUATION' | label }}</option>
          </select>
          <label class="check"
            ><input
              type="checkbox"
              [checked]="onlyOpen()"
              (change)="onlyOpen.set($any($event.target).checked)"
            />{{ 'governance.onlyOpen' | t }}</label
          >
        </div>
        <app-status [state]="alerts" />
        <ul class="plain scroll" tabindex="0" [attr.aria-label]="'governance.alerts' | t">
          @for (a of shown(); track a.id) {
            <li>
              <button
                type="button"
                class="pick"
                [attr.aria-current]="a.id === current()?.id"
                (click)="select(a)"
              >
                <strong>{{ a.triggerType | label }}</strong>
                <span>{{ store.titleOf(a.decisionId) }}</span>
                <span class="row"
                  ><app-badge [value]="a.severity" /><span class="tag">{{
                    a.status | label
                  }}</span></span
                >
              </button>
            </li>
          } @empty {
            <li class="muted">{{ 'governance.noAlerts' | t }}</li>
          }
        </ul>
      </section>
      <div class="stack">
        @if (current(); as a) {
          <section class="panel form">
            <header>
              <h2>{{ a.triggerType | label }}</h2>
              <div class="row">
                <app-badge [value]="a.severity" />
                <span class="tag" [class.bad]="a.classification === 'INCOMPATIBLE'">{{
                  a.classification | label
                }}</span>
                <span class="tag">{{ a.status | label }}</span>
              </div>
            </header>
            <h3>{{ 'governance.evidence' | t }}</h3>
            <app-evidence [projectId]="store.projectId()" [evidence]="a.evidence" />
            <p class="muted">
              {{ 'governance.source' | t }}: {{ a.source | label }}. {{ 'governance.since' | t }}:
              {{ i18n.date(a.firstSeenAt) }}.
              @if (a.resolution) {
                {{ 'governance.resolution' | t }}: {{ a.resolution | label }}. {{ a.note }}
              }
            </p>
            @if (isOpen(a)) {
              <div class="fields">
                <label class="field"
                  ><span>{{ 'governance.resolution' | t }}</span
                  ><select class="input" (change)="resolution.set($any($event.target).value)">
                    @for (r of resolutions; track r) {
                      <option [value]="r" [selected]="r === resolution()">{{ r | label }}</option>
                    }
                  </select></label
                >
                <label class="field"
                  ><span>{{ 'governance.note' | t }}</span
                  ><input
                    class="input"
                    maxlength="1900"
                    [value]="note()"
                    (input)="note.set($any($event.target).value)"
                /></label>
              </div>
              <div class="row">
                @if (a.status === 'OPEN') {
                  <button type="button" class="btn" (click)="acknowledge(a)">
                    {{ 'governance.acknowledge' | t }}
                  </button>
                }
                <button type="button" class="btn" (click)="close(a)">
                  {{ 'governance.closeAlert' | t }}
                </button>
              </div>
            }
          </section>
          @if (decision$(); as d) {
            <section class="panel form">
              <header>
                <h2>{{ store.titleOf(d.id) }}</h2>
                <div class="row">
                  <span class="tag" [class.good]="d.status === 'ACCEPTED'">{{
                    d.status | label
                  }}</span>
                  <app-badge [value]="d.reviewState" />
                </div>
              </header>
              <p>{{ d.content.decision }}</p>
              <div class="row">
                <a class="btn" routerLink="../decisions" [queryParams]="{ decision: d.id }">{{
                  'action.open' | t
                }}</a>
                <a class="btn" routerLink="." [queryParams]="{ view: 'trace', decision: d.id }">{{
                  'decisions.showInDiagram' | t
                }}</a>
                @if (d.status === 'ACCEPTED') {
                  @if (d.reviewState !== 'UNDER_REVIEW') {
                    <button type="button" class="btn" (click)="start(d.id)">
                      {{ 'governance.startReview' | t }}
                    </button>
                  }
                  <button type="button" class="btn primary" (click)="complete(d.id)">
                    {{ 'governance.completeReview' | t }}
                  </button>
                }
              </div>
              @if (d.status === 'ACCEPTED') {
                <p class="muted">{{ 'governance.completeHint' | t }}</p>
              }
            </section>
          }
        } @else {
          <p class="panel muted">{{ 'governance.selectAlert' | t }}</p>
        }
      </div>
    </div>
  `,
  styles: `
    :host {
      display: grid;
      gap: 1.25rem;
      min-width: 0;
    }
    .filters {
      display: grid;
      gap: 0.5rem;
      margin: 0.75rem 0;
    }
    .form {
      display: grid;
      gap: 0.85rem;
      > header {
        margin: 0;
      }
    }
    .pick span {
      font-size: 0.86rem;
    }
    .pick .tag {
      font-size: 0.78rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AlertsView {
  /** Decision to focus on, when the page was opened from one. */
  readonly decision = input<string>();
  protected readonly store = inject(GovernanceStore);
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  protected readonly severities = SEVERITIES;
  protected readonly resolutions = RESOLUTIONS;
  protected readonly alerts = new Loadable<ReviewAlert[]>();
  protected readonly severity = signal('');
  protected readonly classification = signal('');
  protected readonly onlyOpen = signal(true);
  protected readonly selected = signal<string | null>(null);
  protected readonly resolution = signal<Resolution>('DECISION_CONFIRMED');
  protected readonly note = signal('');

  protected readonly isOpen = (a: ReviewAlert) =>
    a.status === 'OPEN' || a.status === 'ACKNOWLEDGED';
  protected readonly shown = computed(() =>
    (this.alerts.data() ?? []).filter(
      (a) =>
        (!this.onlyOpen() || this.isOpen(a)) &&
        (!this.severity() || a.severity === this.severity()) &&
        (!this.classification() || a.classification === this.classification()) &&
        (!this.decision() || a.decisionId === this.decision()),
    ),
  );
  protected readonly current = computed(
    () => this.shown().find((a) => a.id === this.selected()) ?? this.shown().at(0),
  );
  protected readonly decision$ = computed(() => {
    const a = this.current();
    return a && this.store.decision(a.decisionId);
  });

  constructor() {
    this.alerts.load(this.api.alerts(this.store.projectId()));
  }

  protected select(a: ReviewAlert): void {
    this.selected.set(a.id);
    this.note.set('');
  }
  private send(request: Observable<unknown>): void {
    request.subscribe({
      next: () => {
        this.notifier.success('governance.reviewSaved');
        this.note.set('');
        this.alerts.retry();
        this.store.refresh();
      },
      error: this.notifier.failure,
    });
  }
  protected acknowledge(a: ReviewAlert): void {
    this.send(this.api.acknowledgeAlert(this.store.projectId(), a.id));
  }
  protected close(a: ReviewAlert): void {
    this.send(
      this.api.closeAlert(this.store.projectId(), a.id, this.resolution(), this.note().trim()),
    );
  }
  protected start(id: string): void {
    this.send(this.api.startReview(this.store.projectId(), id, this.note().trim()));
  }
  protected complete(id: string): void {
    this.send(
      this.api.completeReview(this.store.projectId(), id, this.resolution(), this.note().trim()),
    );
  }
}
