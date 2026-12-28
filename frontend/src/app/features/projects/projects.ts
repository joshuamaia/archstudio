import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import type { MenuItem } from 'primeng/api';
import { Dialog } from 'primeng/dialog';
import { Menu } from 'primeng/menu';
import { Api } from '../../core/api/api';
import type {
  Page,
  Project,
  ProjectInput,
  ProjectQuery,
  ProjectStatus,
  TemplateSummary,
} from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { Loadable } from '../../shared/loadable';
import { EmptyView, StatusView } from '../../shared/ui/ui';
import { ProjectForm } from './project-form';

@Component({
  selector: 'app-projects',
  imports: [RouterLink, TranslatePipe, LabelPipe, Dialog, Menu, StatusView, EmptyView, ProjectForm],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'projects.title' | t }}</h1>
          <p>{{ 'projects.subtitle' | t }}</p>
        </div>
        <div class="row">
          <label class="btn import"
            ><i class="pi pi-upload" aria-hidden="true"></i>{{ 'projects.import' | t
            }}<input
              type="file"
              class="sr-only"
              accept="application/json,.json"
              (change)="importFile($any($event.target))"
          /></label>
          <button type="button" class="btn primary" (click)="create()">
            <i class="pi pi-plus" aria-hidden="true"></i>{{ 'projects.new' | t }}
          </button>
        </div>
      </div>
      <div class="filters" role="search">
        <input
          class="input"
          type="search"
          [attr.aria-label]="'projects.search' | t"
          [placeholder]="'projects.search' | t"
          [value]="text()"
          (input)="search($any($event.target).value)"
        />
        <select
          class="input"
          [attr.aria-label]="'field.status' | t"
          (change)="patch({ status: $any($event.target).value })"
        >
          <option value="">{{ 'projects.anyStatus' | t }}</option>
          @for (s of statuses; track s) {
            <option [value]="s">{{ s | label }}</option>
          }
        </select>
        <select
          class="input"
          [attr.aria-label]="'projects.sort' | t"
          (change)="sort($any($event.target).value)"
        >
          <option value="updatedAt:desc">{{ 'projects.sortRecent' | t }}</option>
          <option value="createdAt:desc">{{ 'projects.sortCreated' | t }}</option>
          <option value="name:asc">{{ 'projects.sortName' | t }}</option>
        </select>
        <button
          type="button"
          class="btn"
          [attr.aria-pressed]="!!query().favorite"
          (click)="patch({ favorite: query().favorite ? undefined : true })"
        >
          <i class="pi pi-star" aria-hidden="true"></i>{{ 'projects.favorites' | t }}
        </button>
      </div>
      <app-status [state]="state" />
      @if (state.data(); as page) {
        @if (page.items.length) {
          <ul class="plain cards">
            @for (p of page.items; track p.id) {
              <li class="panel">
                <div class="card-head">
                  <h2>
                    <a [routerLink]="['/projects', p.id]">{{ p.name }}</a>
                  </h2>
                  <button
                    type="button"
                    class="btn quiet icon"
                    [attr.aria-pressed]="p.favorite"
                    [attr.aria-label]="('projects.favorite' | t) + ': ' + p.name"
                    (click)="favorite(p)"
                  >
                    <i
                      class="pi"
                      [class.pi-star]="!p.favorite"
                      [class.pi-star-fill]="p.favorite"
                      aria-hidden="true"
                    ></i>
                  </button>
                  <button
                    type="button"
                    class="btn quiet icon"
                    aria-haspopup="menu"
                    [attr.aria-label]="('field.actions' | t) + ': ' + p.name"
                    (click)="openMenu($event, p)"
                  >
                    <i class="pi pi-ellipsis-v" aria-hidden="true"></i>
                  </button>
                </div>
                <p>{{ p.description }}</p>
                <div class="row">
                  <span class="tag primary">{{ p.category }}</span>
                  @for (tag of p.tags; track tag) {
                    <span class="tag">{{ tag }}</span>
                  }
                </div>
                <p class="meta">
                  {{ p.status | label }} ·
                  {{
                    p.currentVersion
                      ? ('project.version' | t: { n: p.currentVersion })
                      : ('project.unversioned' | t)
                  }}
                  · {{ i18n.date(p.updatedAt) }}
                </p>
              </li>
            }
          </ul>
          <nav class="row pager" [attr.aria-label]="'projects.pages' | t">
            <button
              type="button"
              class="btn"
              [disabled]="page.page === 0"
              (click)="patch({ page: page.page - 1 })"
            >
              {{ 'action.previous' | t }}
            </button>
            <span class="muted">{{
              'projects.pageOf' | t: { page: page.page + 1, pages: pages(), total: page.total }
            }}</span>
            <button
              type="button"
              class="btn"
              [disabled]="page.page + 1 >= pages()"
              (click)="patch({ page: page.page + 1 })"
            >
              {{ 'action.next' | t }}
            </button>
          </nav>
        } @else {
          <app-empty
            icon="folder-open"
            [heading]="(filtered() ? 'projects.noMatch' : 'projects.empty') | t"
            [text]="(filtered() ? 'projects.noMatchText' : 'projects.emptyText') | t"
          >
            @if (!filtered()) {
              <button type="button" class="btn primary" (click)="create()">
                {{ 'projects.new' | t }}</button><a class="btn" routerLink="/templates">{{
                'nav.templates' | t
              }}</a>
            }
          </app-empty>
        }
      }
    </div>
    <p-menu #menu [model]="actions()" [popup]="true" appendTo="body" />
    <p-dialog
      [visible]="open()"
      (visibleChange)="close()"
      [modal]="true"
      [draggable]="false"
      [header]="(editing() ? 'projects.edit' : 'projects.new') | t"
      [style]="{ width: 'min(38rem, 94vw)' }"
    >
      @if (open()) {
        <app-project-form
          [project]="editing()"
          [template]="template() ?? ''"
          [templates]="templates()"
          [busy]="busy()"
          (saved)="save($event)"
          (cancelled)="close()"
        />
      }
    </p-dialog>
  `,
  styles: `
    .filters {
      display: grid;
      grid-template-columns: minmax(12rem, 1fr) auto auto auto;
      gap: 0.6rem;
    }
    .cards {
      display: grid;
      gap: 1rem;
      grid-template-columns: repeat(auto-fill, minmax(min(100%, 19rem), 1fr));
    }
    .cards li {
      display: grid;
      gap: 0.6rem;
      align-content: space-between;
    }
    .card-head {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto auto;
      align-items: start;
      h2 {
        padding-top: 0.35rem;
        overflow-wrap: anywhere;
      }
      a {
        color: inherit;
        text-decoration: none;
        &:hover {
          text-decoration: underline;
        }
      }
    }
    .meta {
      font-size: 0.8125rem;
      color: var(--ink-2);
    }
    .pager {
      justify-content: center;
    }
    .pi-star-fill {
      color: var(--warn);
    }
    .import:focus-within {
      outline: 2px solid var(--primary);
      outline-offset: 2px;
    }
    @media (max-width: 48rem) {
      .filters {
        grid-template-columns: 1fr 1fr;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProjectsPage {
  /** Query parameters used by other pages to open the form. */
  readonly new = input<string>();
  readonly template = input<string>();

  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  private readonly router = inject(Router);
  private readonly menu = viewChild.required<Menu>('menu');
  private timer?: ReturnType<typeof setTimeout>;

  protected readonly statuses: ProjectStatus[] = ['DRAFT', 'ACTIVE', 'ARCHIVED'];
  protected readonly state = new Loadable<Page<Project>>();
  protected readonly text = signal('');
  protected readonly query = signal<ProjectQuery>({
    sort: 'updatedAt',
    desc: true,
    page: 0,
    size: 12,
  });
  protected readonly filtered = computed(
    () => !!(this.query().q || this.query().status || this.query().favorite),
  );
  protected readonly pages = computed(() =>
    Math.max(1, Math.ceil((this.state.data()?.total ?? 0) / this.query().size)),
  );
  protected readonly open = signal(false);
  protected readonly editing = signal<Project | null>(null);
  protected readonly busy = signal(false);
  protected readonly templates = signal<TemplateSummary[]>([]);
  protected readonly actions = signal<MenuItem[]>([]);

  constructor() {
    effect(() => {
      const query = this.query();
      untracked(() => this.state.load(this.api.projects(query)));
    });
    effect(() => {
      if (this.new()) {
        untracked(() => this.create());
      }
    });
  }

  protected patch(change: Partial<ProjectQuery>): void {
    this.query.update((q) => ({ ...q, page: 0, ...change }));
  }
  protected search(text: string): void {
    this.text.set(text);
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.patch({ q: text.trim() || undefined }), 300);
  }
  protected sort(value: string): void {
    const [sort, direction] = value.split(':');
    this.patch({ sort, desc: direction === 'desc' });
  }

  protected create(): void {
    this.editing.set(null);
    this.open.set(true);
    if (!this.templates().length) {
      this.api
        .templates()
        .subscribe({ next: (t) => this.templates.set(t), error: this.notifier.failure });
    }
  }
  protected close(): void {
    this.open.set(false);
    if (this.new()) {
      this.router.navigate(['/projects'], { replaceUrl: true });
    }
  }
  protected save(input: ProjectInput): void {
    const editing = this.editing();
    this.busy.set(true);
    (editing ? this.api.updateProject(editing.id, input) : this.api.createProject(input)).subscribe(
      {
        next: (project) => {
          this.busy.set(false);
          this.notifier.success(editing ? 'projects.saved' : 'projects.created');
          if (editing) {
            this.close();
            this.state.retry();
          } else {
            this.router.navigate(['/projects', project.id, 'designer']);
          }
        },
        error: (error) => {
          this.busy.set(false);
          this.notifier.failure(error);
        },
      },
    );
  }

  protected favorite(p: Project): void {
    this.api
      .setFavorite(p.id, !p.favorite)
      .subscribe({ next: () => this.state.retry(), error: this.notifier.failure });
  }

  protected openMenu(event: Event, p: Project): void {
    const done = { next: () => this.state.retry(), error: this.notifier.failure };
    this.actions.set([
      {
        label: this.i18n.t('projects.edit'),
        icon: 'pi pi-pencil',
        command: () => {
          this.editing.set(p);
          this.open.set(true);
        },
      },
      {
        label: this.i18n.t('action.duplicate'),
        icon: 'pi pi-clone',
        command: () =>
          this.api
            .duplicateProject(p.id, `${p.name} (${this.i18n.t('projects.copy')})`.slice(0, 120))
            .subscribe(done),
      },
      {
        label: this.i18n.t(p.status === 'ARCHIVED' ? 'projects.unarchive' : 'projects.archive'),
        icon: 'pi pi-inbox',
        command: () => this.api.setArchived(p.id, p.status !== 'ARCHIVED').subscribe(done),
      },
      {
        label: this.i18n.t('action.delete'),
        icon: 'pi pi-trash',
        command: () =>
          this.notifier.confirm(
            'action.delete',
            this.i18n.t('projects.confirmDelete', { name: p.name }),
            () => this.api.deleteProject(p.id).subscribe(done),
          ),
      },
    ]);
    this.menu().toggle(event);
  }

  protected async importFile(field: HTMLInputElement): Promise<void> {
    const file = field.files?.[0];
    field.value = '';
    if (file) {
      this.api.import(await file.text()).subscribe({
        next: ({ projectId }) => {
          this.notifier.success('projects.imported');
          this.router.navigate(['/projects', projectId, 'designer']);
        },
        error: this.notifier.failure,
      });
    }
  }
}
