import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Dialog } from 'primeng/dialog';
import { Api } from '../../core/api/api';
import {
  Catalog,
  CATEGORIES,
  ComponentCategory,
  ComponentType,
  Properties,
} from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { Loadable } from '../../shared/loadable';
import { EmptyView, StatusView } from '../../shared/ui/ui';
import { PropertyFields } from '../designer/property-fields';
import { withProperty } from '../designer/graph-ops';

const ICONS = [
  'box',
  'server',
  'database',
  'cloud',
  'cog',
  'bolt',
  'globe',
  'desktop',
  'mobile',
  'inbox',
  'shield',
  'lock',
  'key',
  'sitemap',
  'chart-line',
  'eye',
  'microchip',
  'building',
  'wrench',
  'link',
];

@Component({
  selector: 'app-catalog',
  imports: [
    ReactiveFormsModule,
    TranslatePipe,
    LabelPipe,
    Dialog,
    StatusView,
    EmptyView,
    PropertyFields,
  ],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'catalog.title' | t }}</h1>
          <p>{{ 'catalog.subtitle' | t: { n: state.data()?.components?.length ?? 0 } }}</p>
        </div>
        <button type="button" class="btn primary" (click)="edit(null)">
          <i class="pi pi-plus" aria-hidden="true"></i>{{ 'catalog.new' | t }}
        </button>
      </div>
      <div class="row">
        <input
          class="input search"
          type="search"
          [attr.aria-label]="'palette.search' | t"
          [placeholder]="'palette.search' | t"
          [value]="query()"
          (input)="query.set($any($event.target).value)"
        />
        <select
          class="input"
          [attr.aria-label]="'field.category' | t"
          (change)="category.set($any($event.target).value)"
        >
          <option value="">{{ 'catalog.all' | t }}</option>
          @for (c of categories; track c) {
            <option [value]="c">{{ c | label }}</option>
          }
        </select>
      </div>
      <app-status [state]="state" />
      @for (g of groups(); track g.category) {
        <section>
          <h2>{{ g.category | label }}</h2>
          <ul class="plain">
            @for (c of g.items; track c.type) {
              <li [style.--tone]="'var(--cat-' + c.category.toLowerCase() + ')'">
                <i class="pi" [class]="'pi-' + c.icon.replace('pi-', '')" aria-hidden="true"></i>
                <div>
                  <strong>{{ c.name }}</strong>
                  <p>{{ c.description }}</p>
                </div>
                @if (c.custom) {
                  <div class="row">
                    <button
                      type="button"
                      class="btn quiet icon"
                      [attr.aria-label]="('action.edit' | t) + ' ' + c.name"
                      (click)="edit(c)"
                    >
                      <i class="pi pi-pencil" aria-hidden="true"></i>
                    </button>
                    <button
                      type="button"
                      class="btn quiet icon"
                      [attr.aria-label]="('action.delete' | t) + ' ' + c.name"
                      (click)="remove(c)"
                    >
                      <i class="pi pi-trash" aria-hidden="true"></i>
                    </button>
                  </div>
                }
              </li>
            }
          </ul>
        </section>
      } @empty {
        @if (state.data()) {
          <app-empty icon="search" [heading]="'palette.none' | t" />
        }
      }
    </div>
    <p-dialog
      [visible]="open()"
      (visibleChange)="open.set(false)"
      [modal]="true"
      [draggable]="false"
      [header]="(editing() ? 'catalog.edit' : 'catalog.new') | t"
      [style]="{ width: 'min(42rem, 94vw)' }"
    >
      @if (open() && state.data(); as catalog) {
        <form [formGroup]="form" (ngSubmit)="save()">
          <div class="fields">
            <label class="field"
              ><span>{{ 'field.name' | t }}</span
              ><input class="input" formControlName="name" maxlength="80"
            /></label>
            <label class="field"
              ><span>{{ 'field.category' | t }}</span
              ><select class="input" formControlName="category">
                @for (c of categories; track c) {
                  <option [value]="c">{{ c | label }}</option>
                }
              </select></label
            >
          </div>
          <fieldset>
            <legend>{{ 'catalog.icon' | t }}</legend>
            @for (i of icons; track i) {
              <label class="icon"
                ><input type="radio" formControlName="icon" [value]="i" class="sr-only" /><i
                  class="pi"
                  [class]="'pi-' + i"
                  aria-hidden="true"
                ></i
                ><span class="sr-only">{{ i }}</span></label
              >
            }
          </fieldset>
          <label class="field"
            ><span>{{ 'field.description' | t }}</span
            ><textarea
              class="input"
              formControlName="description"
              rows="2"
              maxlength="400"
            ></textarea>
          </label>
          <h3>{{ 'catalog.defaults' | t }}</h3>
          <app-property-fields
            [definitions]="catalog.properties"
            [values]="defaults()"
            (changed)="defaults.set(with(defaults(), $event.key, $event.value))"
          />
          <div class="row end">
            <button type="button" class="btn quiet" (click)="open.set(false)">
              {{ 'action.cancel' | t }}</button><button
              class="btn primary"
              [disabled]="form.invalid"
            >
              {{ 'action.save' | t }}
            </button>
          </div>
        </form>
      }
    </p-dialog>
  `,
  styles: `
    .search {
      max-width: 24rem;
    }
    select {
      width: auto;
    }
    section h2 {
      margin-bottom: 0.5rem;
    }
    ul {
      display: grid;
      gap: 1px;
      background: var(--line);
      border: 1px solid var(--line);
      border-radius: var(--radius);
      overflow: hidden;
      grid-template-columns: repeat(auto-fill, minmax(min(100%, 19rem), 1fr));
    }
    li {
      display: grid;
      grid-template-columns: 1.5rem minmax(0, 1fr) auto;
      gap: 0.7rem;
      padding: 0.75rem 0.9rem;
      background: var(--surface);
      .pi {
        color: var(--tone);
        margin-top: 0.25rem;
      }
      .btn .pi {
        margin: 0;
        color: inherit;
      }
      p {
        font-size: 0.8125rem;
        color: var(--ink-2);
      }
    }
    form {
      display: grid;
      gap: 0.9rem;
    }
    .end {
      justify-content: flex-end;
    }
    fieldset {
      display: flex;
      flex-wrap: wrap;
      gap: 0.3rem;
      border: 0;
      padding: 0;
      margin: 0;
      legend {
        font-weight: 600;
        font-size: 0.875rem;
        padding-bottom: 0.3rem;
      }
    }
    .icon {
      width: 2.2rem;
      height: 2.2rem;
      display: grid;
      place-content: center;
      border: 1px solid var(--line-strong);
      border-radius: var(--radius);
      cursor: pointer;
      &:has(:checked) {
        background: var(--primary);
        color: var(--primary-ink);
      }
      &:focus-within {
        outline: 2px solid var(--primary);
        outline-offset: 2px;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CatalogPage {
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  private readonly i18n = inject(I18n);
  protected readonly categories = CATEGORIES;
  protected readonly icons = ICONS;
  protected readonly with = withProperty;
  protected readonly state = new Loadable<Catalog>();
  protected readonly query = signal('');
  protected readonly category = signal<ComponentCategory | ''>('');
  protected readonly open = signal(false);
  protected readonly editing = signal<ComponentType | null>(null);
  protected readonly defaults = signal<Properties>({});
  protected readonly form = inject(NonNullableFormBuilder).group({
    name: ['', [Validators.required, Validators.pattern(/\S/)]],
    category: ['CUSTOM' as ComponentCategory],
    icon: ['box'],
    description: [''],
  });
  protected readonly groups = computed(() => {
    const q = this.query().trim().toLowerCase();
    const found = (this.state.data()?.components ?? []).filter(
      (c) =>
        (!this.category() || c.category === this.category()) &&
        (!q || `${c.name} ${c.description}`.toLowerCase().includes(q)),
    );
    return CATEGORIES.map((category) => ({
      category,
      items: found.filter((c) => c.category === category),
    })).filter((g) => g.items.length);
  });

  constructor() {
    this.state.load(this.api.catalog());
  }
  protected edit(c: ComponentType | null): void {
    this.editing.set(c);
    this.form.reset(
      c
        ? {
            name: c.name,
            category: c.category,
            icon: c.icon.replace('pi-', ''),
            description: c.description,
          }
        : undefined,
    );
    this.defaults.set(c?.defaultProperties ?? {});
    this.open.set(true);
  }
  protected save(): void {
    const c = this.editing();
    this.api
      .saveCustomComponent(c?.type ?? null, {
        ...this.form.getRawValue(),
        defaultProperties: this.defaults(),
        revision: c?.revision ?? 0,
      })
      .subscribe({
        next: () => {
          this.open.set(false);
          this.notifier.success('catalog.saved');
          this.state.retry();
        },
        error: this.notifier.failure,
      });
  }
  protected remove(c: ComponentType): void {
    this.notifier.confirm(
      'action.delete',
      this.i18n.t('catalog.confirmDelete', { name: c.name }),
      () =>
        this.api
          .deleteCustomComponent(c.type)
          .subscribe({ next: () => this.state.retry(), error: this.notifier.failure }),
    );
  }
}
