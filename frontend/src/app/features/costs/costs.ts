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
import {
  Architecture,
  COST_FIELDS,
  CostComparison,
  CostEstimate,
  CostField,
  CostParameters,
  CostResult,
  Page,
  Project,
  Version,
} from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { axes, Chart, ChartTokens, legend } from '../../shared/charts/chart';
import { Loadable } from '../../shared/loadable';
import { EmptyView, StatusView } from '../../shared/ui/ui';

@Component({
  selector: 'app-costs',
  imports: [RouterLink, TranslatePipe, LabelPipe, Chart, StatusView, EmptyView],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'costs.title' | t }}</h1>
          <p>{{ 'costs.subtitle' | t }}</p>
        </div>
      </div>
      <p class="notice">
        <i class="pi pi-info-circle" aria-hidden="true"></i>{{ 'costs.notice' | t }}
      </p>
      @if (architecture.data() && !architecture.data()!.components.length) {
        <app-empty
          icon="sitemap"
          [heading]="'project.noComponents' | t"
          [text]="'project.noComponentsText' | t"
          ><a class="btn primary" routerLink="../designer">{{ 'tab.designer' | t }}</a></app-empty
        >
      } @else {
        <section class="panel">
          <div class="fields">
            <label class="field"
              ><span>{{ 'costs.currency' | t }}</span
              ><input
                class="input"
                pattern="[A-Za-z]{3}"
                maxlength="3"
                required
                [value]="parameters().currency"
                (input)="setCurrency($any($event.target))"
            /></label>
            <label class="field"
              ><span>{{ 'costs.shared' | t }}</span
              ><input
                class="input"
                type="number"
                min="0"
                step="any"
                [value]="parameters().sharedFixedCost"
                (input)="set('sharedFixedCost', $any($event.target))"
            /></label>
            <label class="field"
              ><span>{{ 'capacity.growth' | t }} <small>(%)</small></span
              ><input
                class="input"
                type="number"
                min="0"
                max="1000"
                step="any"
                [value]="parameters().monthlyGrowthPercent"
                (input)="set('monthlyGrowthPercent', $any($event.target))"
            /></label>
            <label class="field"
              ><span>{{ 'capacity.horizon' | t }}</span
              ><input
                class="input"
                type="number"
                min="1"
                max="60"
                step="1"
                required
                [value]="parameters().horizonMonths"
                (input)="set('horizonMonths', $any($event.target))"
            /></label>
          </div>
        </section>
        <app-status [state]="result" />
        @if (result.data(); as r) {
          <dl class="figures money">
            <div>
              <dt>{{ 'costs.monthly' | t }}</dt>
              <dd>{{ money(r.monthly) }}</dd>
            </div>
            <div>
              <dt>{{ 'costs.annual' | t }}</dt>
              <dd>
                {{ money(r.annual) }}<small>{{ 'costs.annualHint' | t }}</small>
              </dd>
            </div>
            <div>
              <dt>{{ 'costs.unpriced' | t }}</dt>
              <dd>{{ r.unpriced.length }}</dd>
            </div>
            @for (s of r.scaling; track s.factor) {
              @if (s.factor > 1) {
                <div>
                  <dt>{{ 'costs.scale' | t: { n: s.factor } }}</dt>
                  <dd>{{ money(s.monthly) }}</dd>
                </div>
              }
            }
          </dl>
          <section class="panel">
            <h2>{{ 'costs.components' | t }}</h2>
            <p class="muted">{{ 'costs.componentsHint' | t }}</p>
            <div class="table-wrap" tabindex="0">
              <table class="data">
                <thead>
                  <tr>
                    <th scope="col">{{ 'field.component' | t }}</th>
                    <th scope="col">{{ 'field.category' | t }}</th>
                    <th scope="col" class="num">{{ 'capacity.instances' | t }}</th>
                    <th scope="col" class="num">{{ 'costs.monthly' | t }}</th>
                    <th scope="col" class="num">%</th>
                    <th>
                      <span class="sr-only">{{ 'field.actions' | t }}</span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  @for (c of rows(); track c.id) {
                    <tr>
                      <td>{{ c.name }}</td>
                      <td>{{ c.category | label }}</td>
                      <td class="num">{{ c.instances }}</td>
                      <td class="num">{{ money(c.total) }}</td>
                      <td class="num">{{ i18n.number(c.percentage, 1) }}</td>
                      <td>
                        <button
                          type="button"
                          class="btn quiet"
                          [attr.aria-expanded]="editing() === c.id"
                          [attr.aria-label]="('costs.prices' | t) + ' ' + c.name"
                          (click)="editing.set(editing() === c.id ? '' : c.id)"
                        >
                          <i class="pi pi-pencil" aria-hidden="true"></i>{{ 'costs.prices' | t }}
                        </button>
                      </td>
                    </tr>
                    @if (editing() === c.id) {
                      <tr>
                        <td colspan="6">
                          <div class="fields">
                            @for (f of priceFields; track f) {
                              <label class="field"
                                ><span>{{ i18n.dynamic('prop.' + f, f) }}</span
                                ><input
                                  class="input"
                                  type="number"
                                  min="0"
                                  step="any"
                                  [attr.data-price]="f"
                                  [value]="price(c.id, f)"
                                  (input)="setPrice(c.id, f, $any($event.target))"
                              /></label>
                            }
                          </div>
                        </td>
                      </tr>
                    }
                  }
                </tbody>
              </table>
            </div>
          </section>
          <div class="grid-2">
            <section class="panel">
              <app-chart
                [heading]="'costs.byCategory' | t"
                [option]="categories()"
                [table]="categoriesTable()"
              />
            </section>
            <section class="panel">
              <app-chart
                [heading]="'costs.projection' | t"
                [option]="projection()"
                [table]="projectionTable()"
              />
            </section>
          </div>
        }
        <section class="panel">
          <h2>{{ 'costs.saved' | t }}</h2>
          <form class="row" (submit)="save($event)">
            <input
              class="input name"
              maxlength="120"
              [attr.aria-label]="'costs.estimateName' | t"
              [placeholder]="'costs.estimateName' | t"
              [value]="name()"
              (input)="name.set($any($event.target).value)"
            />
            <select
              class="input version"
              [attr.aria-label]="'versions.version' | t"
              (change)="versionId.set($any($event.target).value)"
            >
              <option value="">{{ 'versions.working' | t }}</option>
              @for (v of versions.data(); track v.id) {
                <option [value]="v.id">v{{ v.number }} · {{ v.name }}</option>
              }
            </select>
            <button class="btn primary" [disabled]="!name().trim()">{{ 'action.save' | t }}</button>
          </form>
          @if (estimates.data()?.length) {
            <div class="table-wrap" tabindex="0">
              <table class="data">
                <thead>
                  <tr>
                    <th scope="col">{{ 'field.name' | t }}</th>
                    <th scope="col">{{ 'versions.version' | t }}</th>
                    <th scope="col" class="num">{{ 'costs.monthly' | t }}</th>
                    <th scope="col">{{ 'field.date' | t }}</th>
                    <th>
                      <span class="sr-only">{{ 'field.actions' | t }}</span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  @for (e of estimates.data(); track e.id) {
                    <tr>
                      <td>{{ e.name }}</td>
                      <td>
                        {{ e.versionNumber ? 'v' + e.versionNumber : ('versions.working' | t) }}
                      </td>
                      <td class="num">{{ i18n.money(e.result.monthly, e.result.currency) }}</td>
                      <td>{{ i18n.date(e.createdAt) }}</td>
                      <td class="row">
                        <button
                          type="button"
                          class="btn quiet"
                          (click)="parameters.set(e.parameters)"
                        >
                          {{ 'costs.load' | t }}</button><button
                          type="button"
                          class="btn quiet icon"
                          [attr.aria-label]="('action.delete' | t) + ' ' + e.name"
                          (click)="remove(e)"
                        >
                          <i class="pi pi-trash" aria-hidden="true"></i>
                        </button>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
            <h3>{{ 'costs.compare' | t }}</h3>
            <p class="muted">{{ 'costs.compareHint' | t }}</p>
            <div class="row">
              <select
                class="input version"
                [attr.aria-label]="'costs.first' | t"
                (change)="compare($any($event.target).value, right())"
              >
                <option value="">{{ 'costs.first' | t }}</option>
                @for (e of estimates.data(); track e.id) {
                  <option [value]="e.id">{{ e.name }}</option>
                }
              </select>
              <select
                class="input version"
                [attr.aria-label]="'costs.otherProject' | t"
                (change)="chooseProject($any($event.target).value)"
              >
                @for (p of projects.data()?.items; track p.id) {
                  <option [value]="p.id" [selected]="p.id === projectId()">{{ p.name }}</option>
                }
              </select>
              <select
                class="input version"
                [attr.aria-label]="'costs.second' | t"
                (change)="compare(left(), $any($event.target).value)"
              >
                <option value="">{{ 'costs.second' | t }}</option>
                @for (e of others.data() ?? estimates.data(); track e.id) {
                  <option [value]="e.id">{{ e.name }}</option>
                }
              </select>
            </div>
            @if (comparison.error()) {
              <app-status [state]="comparison" />
            }
            @if (comparison.data(); as c) {
              <p class="notice" role="status">
                <strong>{{ c.left.name }}</strong>
                {{ i18n.money(c.left.result.monthly, c.left.result.currency) }} →
                <strong>{{ c.right.name }}</strong>
                {{ i18n.money(c.right.result.monthly, c.right.result.currency) }}:
                {{ i18n.money(c.monthlyDifference, c.left.result.currency) }} ({{
                  c.percentageDifference === null
                    ? '—'
                    : i18n.number(c.percentageDifference, 1) + '%'
                }})
              </p>
            }
          } @else {
            <p class="muted">{{ 'costs.none' | t }}</p>
          }
        </section>
      }
    </div>
  `,
  styles: `
    .name {
      max-width: 20rem;
    }
    .version {
      width: auto;
    }
    form {
      margin: 0.75rem 0;
    }
    h3 {
      margin-top: 1rem;
    }
    .row + .notice {
      margin-top: 0.75rem;
    }
    td .fields {
      padding: 0.5rem 0;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CostsPage {
  readonly projectId = input.required<string>();
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  protected readonly priceFields = COST_FIELDS;
  protected readonly parameters = signal<CostParameters>({
    currency: 'BRL',
    sharedFixedCost: 0,
    monthlyGrowthPercent: 0,
    horizonMonths: 12,
    items: {},
  });
  protected readonly editing = signal('');
  protected readonly name = signal('');
  protected readonly versionId = signal('');
  protected readonly left = signal('');
  protected readonly right = signal('');
  protected readonly architecture = new Loadable<Architecture>();
  protected readonly result = new Loadable<CostResult>();
  protected readonly estimates = new Loadable<CostEstimate[]>();
  protected readonly others = new Loadable<CostEstimate[]>();
  protected readonly versions = new Loadable<Version[]>();
  protected readonly projects = new Loadable<Page<Project>>();
  protected readonly comparison = new Loadable<CostComparison>();

  constructor() {
    effect(() => {
      const id = this.projectId();
      untracked(() => {
        this.architecture.load(this.api.architecture(id));
        this.estimates.load(this.api.costEstimates(id));
        this.versions.load(this.api.versions(id));
        this.projects.load(this.api.projects({ sort: 'name', desc: false, page: 0, size: 100 }));
      });
    });
    effect((cleanup) => {
      const parameters = this.parameters();
      if (this.architecture.data()?.components.length) {
        const timer = setTimeout(
          () => this.result.load(this.api.previewCosts(this.projectId(), parameters)),
          untracked(this.result.data) ? 250 : 0,
        );
        cleanup(() => clearTimeout(timer));
      }
    });
  }

  protected money(value: number): string {
    return this.i18n.money(value, this.result.data()!.currency);
  }
  protected set(
    key: 'sharedFixedCost' | 'monthlyGrowthPercent' | 'horizonMonths',
    field: HTMLInputElement,
  ): void {
    if (field.validity.valid) {
      this.parameters.update((p) => ({
        ...p,
        [key]: field.value === '' ? 0 : field.valueAsNumber,
      }));
    }
  }
  protected setCurrency(field: HTMLInputElement): void {
    if (field.validity.valid) {
      this.parameters.update((p) => ({ ...p, currency: field.value.toUpperCase() }));
    }
  }
  /** Price of this estimate or, when there is none, the one typed on the component. */
  protected price(id: string, field: CostField): string {
    const value =
      this.parameters().items[id]?.[field] ??
      this.architecture.data()!.components.find((c) => c.id === id)?.properties[field];
    return value === undefined || value === null ? '' : String(value);
  }
  protected setPrice(id: string, key: CostField, field: HTMLInputElement): void {
    if (field.validity.valid) {
      this.parameters.update((p) => ({
        ...p,
        items: {
          ...p.items,
          [id]: { ...p.items[id], [key]: field.value === '' ? null : field.valueAsNumber },
        },
      }));
    }
  }
  protected save(event: Event): void {
    event.preventDefault();
    this.api
      .saveCostEstimate(
        this.projectId(),
        this.name().trim(),
        this.versionId() || null,
        this.parameters(),
      )
      .subscribe({
        next: () => {
          this.name.set('');
          this.notifier.success('costs.estimateSaved');
          this.estimates.retry();
        },
        error: this.notifier.failure,
      });
  }
  protected remove(e: CostEstimate): void {
    this.api
      .deleteCostEstimate(this.projectId(), e.id)
      .subscribe({ next: () => this.estimates.retry(), error: this.notifier.failure });
  }
  protected chooseProject(id: string): void {
    this.right.set('');
    this.others.load(this.api.costEstimates(id));
  }
  protected compare(left: string, right: string): void {
    this.left.set(left);
    this.right.set(right);
    if (left && right) {
      this.comparison.load(this.api.compareCosts(left, right));
    }
  }

  /** Components without a price come last: this table is where the price is typed. */
  protected readonly rows = computed(() => {
    const priced = this.result.data()!.components;
    const known = new Set(priced.map((c) => c.id));
    const others = this.architecture.data()!.components.filter((c) => !known.has(c.id));
    return [
      ...priced,
      ...others.map((c) => ({
        id: c.id,
        name: c.name,
        category: c.category,
        instances: typeof c.properties['replicas'] === 'number' ? c.properties['replicas'] : 1,
        total: 0,
        percentage: 0,
      })),
    ];
  });

  protected readonly categories = computed(() => {
    const r = this.result.data()!;
    return (t: ChartTokens) => ({
      ...axes(
        t,
        r.categories.map((c) => this.i18n.label(c.category)),
        (v) => this.i18n.number(v),
        r.currency,
      ),
      series: [
        {
          type: 'bar',
          name: this.i18n.t('costs.monthly'),
          data: r.categories.map((c) => c.total),
          barMaxWidth: 44,
          itemStyle: { borderRadius: [4, 4, 0, 0] },
        },
      ],
    });
  });
  protected readonly categoriesTable = computed(() => ({
    head: [this.i18n.t('field.category'), this.i18n.t('costs.monthly'), '%'],
    rows: this.result
      .data()!
      .categories.map((c) => [
        this.i18n.label(c.category),
        this.money(c.total),
        this.i18n.number(c.percentage, 1),
      ]),
  }));
  protected readonly projection = computed(() => {
    const r = this.result.data()!;
    return (t: ChartTokens) => ({
      ...legend(t),
      ...axes(
        t,
        r.projection.map((p) => p.month),
        (v) => this.i18n.number(v),
        r.currency,
      ),
      series: [
        {
          type: 'line',
          name: this.i18n.t('costs.monthly'),
          data: r.projection.map((p) => p.monthly),
          symbolSize: 8,
          lineStyle: { width: 2 },
        },
        {
          type: 'line',
          name: this.i18n.t('costs.accumulated'),
          data: r.projection.map((p) => p.accumulated),
          symbolSize: 8,
          lineStyle: { width: 2 },
        },
      ],
    });
  });
  protected readonly projectionTable = computed(() => ({
    head: [
      this.i18n.t('capacity.month'),
      this.i18n.t('costs.monthly'),
      this.i18n.t('costs.accumulated'),
    ],
    rows: this.result
      .data()!
      .projection.map((p) => [p.month, this.money(p.monthly), this.money(p.accumulated)]),
  }));
}
