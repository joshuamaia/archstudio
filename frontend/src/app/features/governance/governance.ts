import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  untracked,
} from '@angular/core';
import { Router } from '@angular/router';
import { Api } from '../../core/api/api';
import { TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { Notifier } from '../../core/notifier';
import { StatusView } from '../../shared/ui/ui';
import { AlertsView } from './alerts-view';
import { DriftView } from './drift-view';
import { HistoryView } from './history-view';
import { MatrixView } from './matrix-view';
import { PanelView } from './panel-view';
import { GovernanceStore, GovernanceView } from './store';
import { TraceView } from './trace-view';

@Component({
  selector: 'app-governance',
  imports: [
    TranslatePipe,
    StatusView,
    PanelView,
    AlertsView,
    TraceView,
    MatrixView,
    DriftView,
    HistoryView,
  ],
  providers: [GovernanceStore],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'governance.title' | t }}</h1>
          <p>{{ 'governance.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn" (click)="evaluate()">
          <i class="pi pi-refresh" aria-hidden="true"></i>{{ 'governance.evaluate' | t }}
        </button>
      </div>
      <div class="views" role="group" [attr.aria-label]="'governance.views' | t">
        @for (v of views; track v.id) {
          <button
            type="button"
            class="btn"
            [attr.aria-pressed]="current() === v.id"
            (click)="show(v.id)"
          >
            <i class="pi" [class]="v.icon" aria-hidden="true"></i>{{ v.label | t }}
          </button>
        }
      </div>
      <app-status [state]="store.panel" />
      <app-status [state]="store.matrix" />
      <app-status [state]="store.architecture" />
      @if (store.panel.data() && store.matrix.data() && store.architecture.data()) {
        @switch (current()) {
          @case ('panel') {
            <app-governance-panel />
          }
          @case ('alerts') {
            <app-alerts-view [decision]="decision()" />
          }
          @case ('trace') {
            <app-trace-view [decision]="decision()" [component]="component()" />
          }
          @case ('matrix') {
            <app-matrix-view />
          }
          @case ('drift') {
            <app-drift-view />
          }
          @case ('history') {
            <app-governance-history />
          }
        }
      }
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GovernancePage {
  readonly projectId = input.required<string>();
  /** Query parameters. */
  readonly view = input<GovernanceView>();
  readonly decision = input<string>();
  readonly component = input<string>();
  protected readonly store = inject(GovernanceStore);
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly notifier = inject(Notifier);
  protected readonly current = computed(() => this.view() ?? 'panel');
  protected readonly views: { id: GovernanceView; icon: string; label: TextKey }[] = [
    { id: 'panel', icon: 'pi-chart-bar', label: 'governance.view.panel' },
    { id: 'alerts', icon: 'pi-bell', label: 'governance.view.alerts' },
    { id: 'trace', icon: 'pi-link', label: 'governance.view.trace' },
    { id: 'matrix', icon: 'pi-table', label: 'governance.view.matrix' },
    { id: 'drift', icon: 'pi-directions-alt', label: 'governance.view.drift' },
    { id: 'history', icon: 'pi-history', label: 'governance.view.history' },
  ];

  constructor() {
    effect(() => {
      const id = this.projectId();
      untracked(() => this.store.open(id));
    });
  }

  protected show(view: GovernanceView): void {
    this.router.navigate([], { queryParams: { view } });
  }
  protected evaluate(): void {
    this.api.evaluateGovernance(this.projectId()).subscribe({
      next: () => {
        this.notifier.success('governance.evaluated');
        this.store.refresh();
      },
      error: this.notifier.failure,
    });
  }
}
