import {
  ChangeDetectionStrategy,
  Component,
  effect,
  inject,
  input,
  untracked,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { EmptyView, StatusView } from '../../shared/ui/ui';
import { SimulationPlayer } from '../simulation/player';
import { SimulationRun } from '../simulation/run';
import { ComparisonView } from './comparison-view';
import { DependencyView } from './dependency-view';
import { FailureView } from './failure-view';
import { MechanismView } from './mechanism-view';
import { Studio, StudioView } from './studio';

@Component({
  selector: 'app-resilience',
  imports: [
    RouterLink,
    TranslatePipe,
    StatusView,
    EmptyView,
    DependencyView,
    FailureView,
    MechanismView,
    ComparisonView,
  ],
  providers: [SimulationPlayer, SimulationRun, Studio],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'resilience.title' | t }}</h1>
          <p>{{ 'resilience.subtitle' | t }}</p>
        </div>
        <div class="views" role="group" [attr.aria-label]="'resilience.views' | t">
          @for (v of views; track v.id) {
            <button
              type="button"
              class="btn"
              [attr.aria-pressed]="studio.view() === v.id"
              (click)="show(v.id)"
            >
              <i class="pi" [class]="v.icon" aria-hidden="true"></i>{{ v.label | t }}
            </button>
          }
        </div>
      </div>
      <app-status [state]="studio.architecture" />
      <app-status [state]="studio.overview" />
      @if (studio.architecture.data(); as a) {
        @if (!a.components.length) {
          <app-empty
            icon="sitemap"
            [heading]="'project.noComponents' | t"
            [text]="'project.noComponentsText' | t"
            ><a class="btn primary" routerLink="../designer">{{ 'tab.designer' | t }}</a></app-empty
          >
        } @else if (studio.overview.data()) {
          @switch (studio.view()) {
            @case ('dependencies') {
              <app-dependency-view />
            }
            @case ('failure') {
              <app-failure-view />
            }
            @case ('mechanisms') {
              <app-mechanism-view />
            }
            @case ('comparison') {
              <app-comparison-view />
            }
          }
        }
      }
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ResiliencePage {
  readonly projectId = input.required<string>();
  /** Query parameters: section and simulation to open. */
  readonly view = input<StudioView>();
  readonly run = input<string>();
  protected readonly studio = inject(Studio);
  private readonly router = inject(Router);
  protected readonly views: { id: StudioView; icon: string; label: TextKey }[] = [
    { id: 'dependencies', icon: 'pi-share-alt', label: 'resilience.view.dependencies' },
    { id: 'failure', icon: 'pi-bolt', label: 'resilience.view.failure' },
    { id: 'mechanisms', icon: 'pi-shield', label: 'resilience.view.mechanisms' },
    { id: 'comparison', icon: 'pi-arrow-right-arrow-left', label: 'resilience.view.comparison' },
  ];

  constructor() {
    effect(() => {
      const id = this.projectId();
      untracked(() => this.studio.open(id));
    });
    effect(() => {
      const view = this.view() ?? (this.run() ? 'failure' : 'dependencies');
      untracked(() => this.studio.view.set(view));
    });
    effect(() => {
      const run = this.run();
      if (run) {
        untracked(() => this.studio.openRun(run));
      }
    });
  }

  /** The section is part of the address, so it can be linked and survives a reload. */
  protected show(view: StudioView): void {
    this.router.navigate([], { queryParams: { view }, queryParamsHandling: 'merge' });
  }
}
