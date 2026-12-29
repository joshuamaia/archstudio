import { ChangeDetectionStrategy, Component, effect, inject, input } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { LabelPipe, TranslatePipe } from '../core/i18n/i18n';
import type { TextKey } from '../core/i18n/en-US';
import { StatusView } from '../shared/ui/ui';
import { ProjectContext } from './project-context';

@Component({
  selector: 'app-project-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, TranslatePipe, LabelPipe, StatusView],
  providers: [ProjectContext],
  template: `
    <header>
      <nav class="crumbs" [attr.aria-label]="'nav.breadcrumb' | t">
        <a routerLink="/projects">{{ 'nav.projects' | t }}</a>
        <span aria-hidden="true">/</span>
        @if (context.project.data(); as p) {
          <strong aria-current="page">{{ p.name }}</strong>
          <span class="tag">{{ p.status | label }}</span>
          <span class="tag primary">{{
            p.currentVersion
              ? ('project.version' | t: { n: p.currentVersion })
              : ('project.unversioned' | t)
          }}</span>
        }
      </nav>
      <nav class="tabs" [attr.aria-label]="'nav.project' | t">
        @for (tab of tabs; track tab.path) {
          <a [routerLink]="tab.path" routerLinkActive="active" ariaCurrentWhenActive="page"
            ><i class="pi" [class]="tab.icon" aria-hidden="true"></i>{{ tab.label | t }}</a
          >
        }
      </nav>
    </header>
    <div class="body">
      @if (context.project.error()) {
        <div class="page"><app-status [state]="context.project" /></div>
      } @else {
        <router-outlet />
      }
    </div>
  `,
  styles: `
    :host {
      display: grid;
      grid-template-rows: auto minmax(0, 1fr);
      height: 100%;
    }
    header {
      background: var(--surface);
      border-bottom: 1px solid var(--line);
      min-width: 0;
    }
    .crumbs a {
      padding-block: 0.2rem;
    }
    .crumbs {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      padding: 0.65rem 1.25rem 0;
      font-size: 0.875rem;
      color: var(--ink-2);
      strong {
        color: var(--ink);
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
    }
    .tabs {
      display: flex;
      overflow-x: auto;
      padding: 0 0.75rem;
      scrollbar-width: thin;
      a {
        display: inline-flex;
        align-items: center;
        gap: 0.4rem;
        padding: 0.6rem 0.5rem;
        color: var(--ink-2);
        font-size: 0.875rem;
        font-weight: 550;
        text-decoration: none;
        white-space: nowrap;
        border-bottom: 2px solid transparent;
        outline-offset: -2px;
        &:hover {
          color: var(--ink);
        }
        &.active {
          color: var(--primary);
          border-color: var(--primary);
        }
      }
      .pi {
        font-size: 0.85rem;
      }
    }
    .body {
      overflow: auto;
      min-height: 0;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProjectShell {
  readonly projectId = input.required<string>();
  protected readonly context = inject(ProjectContext);
  protected readonly tabs: { path: string; icon: string; label: TextKey }[] = [
    { path: 'designer', icon: 'pi-sitemap', label: 'tab.designer' },
    { path: 'analysis', icon: 'pi-search', label: 'tab.analysis' },
    { path: 'score', icon: 'pi-gauge', label: 'tab.score' },
    { path: 'simulation', icon: 'pi-play-circle', label: 'tab.simulation' },
    { path: 'resilience', icon: 'pi-shield', label: 'tab.resilience' },
    { path: 'capacity', icon: 'pi-chart-bar', label: 'tab.capacity' },
    { path: 'costs', icon: 'pi-wallet', label: 'tab.costs' },
    { path: 'versions', icon: 'pi-history', label: 'tab.versions' },
    { path: 'decisions', icon: 'pi-book', label: 'tab.decisions' },
    { path: 'governance', icon: 'pi-verified', label: 'tab.governance' },
    { path: 'advisor', icon: 'pi-comments', label: 'tab.advisor' },
    { path: 'code', icon: 'pi-code', label: 'tab.code' },
  ];

  constructor() {
    effect(() => this.context.open(this.projectId()));
  }
}
