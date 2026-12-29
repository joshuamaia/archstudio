import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Api } from '../../core/api/api';
import type { DemoScenario, Template, TemplateSummary } from '../../core/api/models';
import { TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { Notifier } from '../../core/notifier';
import { Diagram } from '../../shared/diagram/diagram';
import { Loadable } from '../../shared/loadable';
import { StatusView } from '../../shared/ui/ui';

@Component({
  selector: 'app-templates',
  imports: [RouterLink, TranslatePipe, Diagram, StatusView],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'templates.title' | t }}</h1>
          <p>{{ 'templates.subtitle' | t }}</p>
        </div>
      </div>
      <section class="panel">
        <h2>{{ 'templates.demos' | t }}</h2>
        <p class="muted">{{ 'templates.demosText' | t }}</p>
        <app-status [state]="demos" />
        <ul class="plain demos">
          @for (d of demos.data(); track d.id) {
            <li>
              <h3>{{ d.name }}</h3>
              <p>{{ d.description }}</p>
              <p class="muted">
                <strong>{{ 'templates.demoTry' | t }}:</strong> {{ d.hint }}
              </p>
              <button type="button" class="btn" [disabled]="!!creating()" (click)="create(d)">
                <i class="pi pi-plus" aria-hidden="true"></i>{{ 'templates.demoCreate' | t
                }}<span class="sr-only">: {{ d.name }}</span>
              </button>
            </li>
          }
        </ul>
      </section>
      <app-status [state]="list" />
      <div class="split">
        <nav class="panel" [attr.aria-label]="'templates.title' | t">
          @for (group of groups(); track group.label) {
            <h2>{{ group.label | t }}</h2>
            <ul class="plain">
              @for (item of group.items; track item.id) {
                <li>
                  <button
                    type="button"
                    [attr.aria-current]="item.id === detail.data()?.id"
                    (click)="show(item.id)"
                  >
                    <strong>{{ item.name }}</strong><small>{{
                      'templates.size'
                        | t: { components: item.componentCount, connections: item.connectionCount }
                    }}</small>
                  </button>
                </li>
              }
            </ul>
          }
        </nav>
        <div class="stack">
          <app-status [state]="detail" />
          @if (detail.data(); as d) {
            <section class="panel">
              <header>
                <h2>{{ d.guide.name }}</h2>
                <a
                  class="btn primary"
                  routerLink="/projects"
                  [queryParams]="{ new: 1, template: d.id }"
                  ><i class="pi pi-plus" aria-hidden="true"></i>{{ 'templates.use' | t }}</a
                >
              </header>
              @if (d.antipattern) {
                <p class="notice warn">
                  <i class="pi pi-exclamation-triangle" aria-hidden="true"></i
                  >{{ 'templates.antipatternNotice' | t }}
                </p>
              }
              <p>{{ d.guide.description }}</p>
              <div class="blueprint drawing">
                <app-diagram [model]="d.model" [label]="d.guide.name" />
              </div>
            </section>
            <div class="grid-2">
              @for (part of parts; track part.key) {
                <section class="panel">
                  <h3>{{ part.label | t }}</h3>
                  <ul>
                    @for (line of d.guide[part.key]; track line) {
                      <li>{{ line }}</li>
                    }
                  </ul>
                </section>
              }
            </div>
          }
        </div>
      </div>
    </div>
  `,
  styles: `
    nav {
      display: grid;
      gap: 0.5rem;
      h2:not(:first-child) {
        margin-top: 0.75rem;
      }
    }
    nav button {
      width: 100%;
      display: grid;
      gap: 0.1rem;
      padding: 0.5rem 0.7rem;
      text-align: left;
      border: 0;
      border-left: 3px solid transparent;
      background: none;
      color: inherit;
      font: inherit;
      cursor: pointer;
      strong {
        font-weight: 600;
        font-size: 0.9rem;
      }
      small {
        color: var(--ink-2);
      }
      &:hover {
        background: var(--surface-2);
      }
      &[aria-current='true'] {
        background: var(--primary-soft);
        border-color: var(--primary);
      }
    }
    .demos {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(100%, 18rem), 1fr));
      gap: 1rem;
      margin-top: 1rem;
      li {
        display: grid;
        gap: 0.5rem;
        grid-template-rows: auto 1fr auto auto;
        justify-items: start;
        padding: 0.9rem;
        border: 1px solid var(--line);
        border-radius: var(--radius);
        font-size: 0.9rem;
      }
    }
    .drawing {
      height: 23rem;
      margin-top: 1rem;
      border: 1px solid var(--line);
    }
    h3 + ul {
      padding-left: 1.1rem;
      margin-top: 0.4rem;
      display: grid;
      gap: 0.3rem;
      font-size: 0.9rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TemplatesPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly notifier = inject(Notifier);
  protected readonly demos = new Loadable<DemoScenario[]>();
  protected readonly creating = signal('');
  protected readonly list = new Loadable<TemplateSummary[]>();
  protected readonly detail = new Loadable<Template>();
  protected readonly groups = computed(() => {
    const all = this.list.data() ?? [];
    return [
      { label: 'templates.references' as TextKey, items: all.filter((t) => !t.antipattern) },
      { label: 'templates.antipatterns' as TextKey, items: all.filter((t) => t.antipattern) },
    ].filter((g) => g.items.length);
  });
  protected readonly parts = [
    { key: 'requirements', label: 'field.requirements' },
    { key: 'tradeOffs', label: 'templates.tradeOffs' },
    { key: 'advantages', label: 'templates.advantages' },
    { key: 'disadvantages', label: 'templates.disadvantages' },
    { key: 'recommended', label: 'templates.recommended' },
    { key: 'notRecommended', label: 'templates.notRecommended' },
  ] as const;

  constructor() {
    this.demos.load(this.api.demoScenarios());
    this.list.load(this.api.templates(), (all) => all.length && this.show(all[0].id));
  }
  protected create(d: DemoScenario): void {
    this.creating.set(d.id);
    this.api.createDemo(d.id).subscribe({
      next: ({ projectId }) => this.router.navigate(['/projects', projectId]),
      error: (error) => {
        this.creating.set('');
        this.notifier.failure(error);
      },
    });
  }
  protected show(id: string): void {
    this.detail.load(this.api.template(id));
  }
}
