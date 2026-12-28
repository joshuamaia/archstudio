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
import type {
  Architecture,
  CapacityParameters,
  CapacityPlan,
  CapacityResult,
} from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { Notifier } from '../../core/notifier';
import { axes, Chart, ChartTokens, legend } from '../../shared/charts/chart';
import { Loadable } from '../../shared/loadable';
import { EmptyView, StatusView } from '../../shared/ui/ui';

type NumericKey = Exclude<keyof CapacityParameters, 'overrides'>;
interface Field {
  key: NumericKey;
  label: TextKey;
  unit: string;
  min: number;
  max: number;
  step: number | 'any';
  optional?: boolean;
}

const DEFAULTS: CapacityParameters = {
  requestsPerSecond: 200,
  concurrentUsers: 1000,
  thinkTimeSeconds: 5,
  processingTimeMs: 40,
  capacityPerInstance: null,
  cacheHitRatio: null,
  requestSizeKb: 4,
  responseSizeKb: 24,
  messageSizeKb: 2,
  dailyDataGb: 5,
  monthlyGrowthPercent: 5,
  consumerRate: 50,
  storageCapacityGb: 1000,
  targetUtilization: 0.7,
  errorRate: 0,
  horizonMonths: 12,
  overrides: {},
};
const FIELDS: { title: TextKey; items: Field[] }[] = [
  {
    title: 'capacity.demand',
    items: [
      {
        key: 'requestsPerSecond',
        label: 'capacity.rps',
        unit: 'req/s',
        min: 0,
        max: 1e8,
        step: 'any',
        optional: true,
      },
      { key: 'concurrentUsers', label: 'capacity.users', unit: '', min: 0, max: 1e9, step: 1 },
      {
        key: 'thinkTimeSeconds',
        label: 'capacity.think',
        unit: 's',
        min: 0,
        max: 86400,
        step: 'any',
      },
      { key: 'errorRate', label: 'capacity.errors', unit: '0–0.9', min: 0, max: 0.9, step: 'any' },
    ],
  },
  {
    title: 'capacity.processing',
    items: [
      {
        key: 'processingTimeMs',
        label: 'capacity.processingTime',
        unit: 'ms',
        min: 0.01,
        max: 3.6e6,
        step: 'any',
      },
      {
        key: 'capacityPerInstance',
        label: 'capacity.perInstance',
        unit: 'req/s',
        min: 0.001,
        max: 1e8,
        step: 'any',
        optional: true,
      },
      {
        key: 'targetUtilization',
        label: 'capacity.target',
        unit: '0.05–0.99',
        min: 0.05,
        max: 0.99,
        step: 'any',
      },
      {
        key: 'cacheHitRatio',
        label: 'capacity.cache',
        unit: '0–1',
        min: 0,
        max: 1,
        step: 'any',
        optional: true,
      },
      {
        key: 'consumerRate',
        label: 'capacity.consumer',
        unit: 'msg/s',
        min: 0.001,
        max: 1e8,
        step: 'any',
      },
    ],
  },
  {
    title: 'capacity.data',
    items: [
      {
        key: 'requestSizeKb',
        label: 'capacity.requestSize',
        unit: 'KB',
        min: 0,
        max: 1e7,
        step: 'any',
      },
      {
        key: 'responseSizeKb',
        label: 'capacity.responseSize',
        unit: 'KB',
        min: 0,
        max: 1e7,
        step: 'any',
      },
      {
        key: 'messageSizeKb',
        label: 'capacity.messageSize',
        unit: 'KB',
        min: 0,
        max: 1e7,
        step: 'any',
      },
      { key: 'dailyDataGb', label: 'capacity.daily', unit: 'GB', min: 0, max: 1e9, step: 'any' },
      {
        key: 'monthlyGrowthPercent',
        label: 'capacity.growth',
        unit: '%',
        min: 0,
        max: 1000,
        step: 'any',
      },
      {
        key: 'storageCapacityGb',
        label: 'capacity.storageCapacity',
        unit: 'GB',
        min: 0,
        max: 1e12,
        step: 'any',
      },
      { key: 'horizonMonths', label: 'capacity.horizon', unit: '', min: 1, max: 60, step: 1 },
    ],
  },
];

@Component({
  selector: 'app-capacity',
  imports: [RouterLink, TranslatePipe, LabelPipe, Chart, StatusView, EmptyView],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'capacity.title' | t }}</h1>
          <p>{{ 'capacity.subtitle' | t }}</p>
        </div>
      </div>
      <p class="notice">
        <i class="pi pi-info-circle" aria-hidden="true"></i>{{ 'capacity.notice' | t }}
      </p>
      <div class="split">
        <form class="panel stack" (submit)="$event.preventDefault()">
          @for (group of fields; track group.title) {
            <fieldset>
              <legend>{{ group.title | t }}</legend>
              @for (f of group.items; track f.key) {
                <label class="field"
                  ><span
                    >{{ f.label | t }}
                    @if (f.unit) {
                      <small> ({{ f.unit }})</small>
                    }
                  </span>
                  <input
                    class="input"
                    type="number"
                    [attr.data-parameter]="f.key"
                    [min]="f.min"
                    [max]="f.max"
                    [step]="f.step"
                    [required]="!f.optional"
                    [value]="parameters()[f.key] ?? ''"
                    [placeholder]="f.optional ? ('capacity.automatic' | t) : ''"
                    (input)="set(f, $any($event.target))"
                /></label>
              }
            </fieldset>
          }
          <div class="row">
            <input
              class="input name"
              maxlength="120"
              [attr.aria-label]="'capacity.planName' | t"
              [placeholder]="'capacity.planName' | t"
              [value]="name()"
              (input)="name.set($any($event.target).value)"
            /><button
              type="button"
              class="btn"
              [disabled]="!name().trim() || !result.data()"
              (click)="save()"
            >
              {{ 'action.save' | t }}
            </button>
          </div>
          @if (plans.data()?.length) {
            <div>
              <h3>{{ 'capacity.saved' | t }}</h3>
              <ul class="plain">
                @for (p of plans.data(); track p.id) {
                  <li class="row">
                    <button type="button" class="btn quiet" (click)="restore(p)">
                      {{ p.name }}</button><span class="muted">{{
                      i18n.date(p.createdAt, false)
                    }}</span
                    ><button
                      type="button"
                      class="btn quiet icon"
                      [attr.aria-label]="('action.delete' | t) + ' ' + p.name"
                      (click)="remove(p)"
                    >
                      <i class="pi pi-trash" aria-hidden="true"></i>
                    </button>
                  </li>
                }
              </ul>
            </div>
          }
        </form>
        <div class="stack">
          @if (architecture.data() && !architecture.data()!.components.length) {
            <app-empty
              icon="sitemap"
              [heading]="'project.noComponents' | t"
              [text]="'project.noComponentsText' | t"
              ><a class="btn primary" routerLink="../designer">{{
                'tab.designer' | t
              }}</a></app-empty
            >
          } @else {
            <app-status [state]="result" />
            @if (result.data(); as r) {
              <dl class="figures">
                <div>
                  <dt>{{ 'capacity.entry' | t }}</dt>
                  <dd>{{ i18n.number(r.offeredRps, 1) }}<small>req/s</small></dd>
                </div>
                <div>
                  <dt>{{ 'capacity.sustainable' | t }}</dt>
                  <dd>{{ i18n.number(r.maxSustainableRps, 1) }}<small>req/s</small></dd>
                </div>
                <div>
                  <dt>{{ 'capacity.bottleneck' | t }}</dt>
                  <dd class="small">{{ bottleneck() }}</dd>
                </div>
                <div>
                  <dt>{{ 'capacity.egress' | t }}</dt>
                  <dd>
                    {{ i18n.number(r.network.egressMbps, 1)
                    }}<small
                      >Mbps · {{ i18n.number(r.network.monthlyTransferGb) }} GB/{{
                        'capacity.month' | t
                      }}</small
                    >
                  </dd>
                </div>
                <div>
                  <dt>{{ 'capacity.storageFull' | t }}</dt>
                  <dd>
                    {{ r.storage.monthsUntilFull ?? '—' }}<small>{{ 'capacity.months' | t }}</small>
                  </dd>
                </div>
              </dl>
              <section class="panel">
                <app-chart
                  [heading]="'capacity.utilization' | t"
                  [option]="utilization()"
                  [table]="utilizationTable()"
                  [height]="chartHeight()"
                />
              </section>
              <section class="panel">
                <h2>{{ 'capacity.scenario' | t }}</h2>
                <p class="muted">{{ 'capacity.scenarioText' | t }}</p>
                <div class="table-wrap" tabindex="0">
                  <table class="data">
                    <thead>
                      <tr>
                        <th scope="col">{{ 'field.component' | t }}</th>
                        <th scope="col" class="num">{{ 'capacity.arrival' | t }}</th>
                        <th scope="col" class="num">{{ 'capacity.instances' | t }}</th>
                        <th scope="col" class="num">{{ 'capacity.utilizationShort' | t }}</th>
                        <th scope="col" class="num">{{ 'capacity.recommended' | t }}</th>
                        <th scope="col" class="num">{{ 'capacity.response' | t }}</th>
                        <th scope="col">{{ 'capacity.source' | t }}</th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (c of r.components; track c.id) {
                        <tr>
                          <td>{{ c.name }}</td>
                          <td class="num">{{ i18n.number(c.arrivalRps, 1) }}</td>
                          <td class="num">
                            <input
                              class="input replicas"
                              type="number"
                              min="1"
                              max="100000"
                              step="1"
                              [attr.aria-label]="('capacity.instances' | t) + ' ' + c.name"
                              [value]="c.replicas"
                              (input)="scale(c.id, $any($event.target))"
                            />
                          </td>
                          <td class="num">
                            <span
                              class="tag"
                              [class.bad]="c.utilization >= 1"
                              [class.warn]="
                                c.utilization < 1 && c.utilization > parameters().targetUtilization
                              "
                              >{{ i18n.percent(c.utilization) }}</span
                            >
                          </td>
                          <td class="num">{{ c.recommendedReplicas }}</td>
                          <td class="num">
                            {{
                              c.queueModel === 'UNSTABLE'
                                ? ('capacity.unstable' | t)
                                : i18n.number(c.responseMs, 1) + ' ms'
                            }}
                          </td>
                          <td>{{ c.source | label }}</td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              </section>
              <div class="grid-2">
                @if (r.scaling.length) {
                  <section class="panel">
                    <app-chart
                      [heading]="'capacity.scaling' | t"
                      [option]="scaling()"
                      [table]="scalingTable()"
                    />
                  </section>
                }
                <section class="panel">
                  <app-chart
                    [heading]="'capacity.storageGrowth' | t"
                    [option]="storage()"
                    [table]="storageTable()"
                  />
                </section>
              </div>
              @if (r.queues.length) {
                <section class="panel">
                  <h2>{{ 'capacity.queues' | t }}</h2>
                  <div class="table-wrap" tabindex="0">
                    <table class="data">
                      <thead>
                        <tr>
                          <th scope="col">{{ 'capacity.queue' | t }}</th>
                          <th scope="col">{{ 'capacity.consumerName' | t }}</th>
                          <th scope="col" class="num">{{ 'capacity.arrival' | t }}</th>
                          <th scope="col" class="num">{{ 'capacity.service' | t }}</th>
                          <th scope="col" class="num">{{ 'capacity.backlog' | t }}</th>
                          <th scope="col" class="num">{{ 'capacity.consumers' | t }}</th>
                        </tr>
                      </thead>
                      <tbody>
                        @for (q of r.queues; track $index) {
                          <tr>
                            <td>{{ q.queue }}</td>
                            <td>{{ q.consumer ?? '—' }}</td>
                            <td class="num">{{ i18n.number(q.arrivalRate, 1) }}</td>
                            <td class="num">{{ i18n.number(q.serviceRate, 1) }}</td>
                            <td class="num">
                              <span
                                class="tag"
                                [class.bad]="q.growthPerSecond > 0"
                                [class.good]="q.growthPerSecond === 0"
                                >{{ i18n.number(q.backlogPerHour) }}</span
                              >
                            </td>
                            <td class="num">{{ q.recommendedConsumers }}</td>
                          </tr>
                        }
                      </tbody>
                    </table>
                  </div>
                </section>
              }
              <details class="panel">
                <summary>{{ 'capacity.formulas' | t }}</summary>
                <ul class="formulas">
                  <li><code>L = λ × W</code> {{ 'formula.little' | t }}</li>
                  <li><code>ρ = λ / (c × μ)</code> {{ 'formula.utilization' | t }}</li>
                  <li><code>n = ⌈λ / (μ × ρ*)⌉</code> {{ 'formula.instances' | t }}</li>
                  <li><code>Δ = max(0, λ − μ)</code> {{ 'formula.backlog' | t }}</li>
                  <li><code>Wq = C(c, a) / (c × μ − λ)</code> {{ 'formula.erlang' | t }}</li>
                </ul>
              </details>
            }
          }
        </div>
      </div>
    </div>
  `,
  styles: `
    fieldset {
      border: 0;
      padding: 0;
      margin: 0;
      display: grid;
      gap: 0.6rem;
      grid-template-columns: 1fr 1fr;
      align-items: end;
      legend {
        font-weight: 700;
        padding-bottom: 0.5rem;
      }
    }
    .name {
      flex: 1;
      min-width: 8rem;
    }
    .replicas {
      width: 5.5rem;
      text-align: right;
    }
    .small {
      font-size: 1rem !important;
    }
    summary {
      cursor: pointer;
      font-weight: 650;
    }
    .formulas {
      margin-top: 0.75rem;
      display: grid;
      gap: 0.4rem;
      padding-left: 1.1rem;
      code {
        background: var(--surface-2);
        padding: 0.1rem 0.35rem;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CapacityPage {
  readonly projectId = input.required<string>();
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  protected readonly fields = FIELDS;
  protected readonly parameters = signal<CapacityParameters>(DEFAULTS);
  protected readonly name = signal('');
  protected readonly architecture = new Loadable<Architecture>();
  protected readonly result = new Loadable<CapacityResult>();
  protected readonly plans = new Loadable<CapacityPlan[]>();

  constructor() {
    effect(() => {
      const id = this.projectId();
      untracked(() => {
        this.architecture.load(this.api.architecture(id));
        this.plans.load(this.api.capacityPlans(id));
      });
    });
    // Charts follow the parameters with a small delay, so that typing does not send one request per key.
    effect((cleanup) => {
      const parameters = this.parameters();
      if (this.architecture.data()?.components.length) {
        const timer = setTimeout(
          () => this.result.load(this.api.previewCapacity(this.projectId(), parameters)),
          untracked(this.result.data) ? 250 : 0,
        );
        cleanup(() => clearTimeout(timer));
      }
    });
  }

  protected set(f: Field, field: HTMLInputElement): void {
    if (field.validity.valid) {
      this.parameters.update((p) => ({
        ...p,
        [f.key]: field.value === '' ? null : field.valueAsNumber,
      }));
    }
  }
  protected scale(id: string, field: HTMLInputElement): void {
    if (field.validity.valid && field.value) {
      this.parameters.update((p) => ({
        ...p,
        overrides: {
          ...p.overrides,
          [id]: {
            replicas: field.valueAsNumber,
            capacityRps: p.overrides[id]?.capacityRps ?? null,
          },
        },
      }));
    }
  }
  protected save(): void {
    this.api.saveCapacityPlan(this.projectId(), this.name().trim(), this.parameters()).subscribe({
      next: () => {
        this.name.set('');
        this.notifier.success('capacity.planSaved');
        this.plans.retry();
      },
      error: this.notifier.failure,
    });
  }
  protected restore(plan: CapacityPlan): void {
    this.parameters.set(plan.parameters);
  }
  protected remove(plan: CapacityPlan): void {
    this.api
      .deleteCapacityPlan(this.projectId(), plan.id)
      .subscribe({ next: () => this.plans.retry(), error: this.notifier.failure });
  }

  protected readonly bottleneck = computed(
    () =>
      this.result.data()?.components.find((c) => c.id === this.result.data()!.bottleneckId)?.name ??
      '—',
  );
  private readonly busiest = computed(() =>
    [...this.result.data()!.components].sort((a, b) => b.utilization - a.utilization).slice(0, 12),
  );
  protected readonly chartHeight = computed(() => 60 + this.busiest().length * 28);
  protected readonly utilization = computed(() => {
    const items = [...this.busiest()].reverse();
    const target = this.parameters().targetUtilization * 100;
    return (t: ChartTokens) => ({
      grid: { left: 8, right: 56, top: 24, bottom: 8, containLabel: true },
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        backgroundColor: t.surface,
        borderColor: t.line,
        textStyle: { color: t.ink },
        valueFormatter: (v: number) => `${this.i18n.number(v, 1)}%`,
      },
      yAxis: {
        type: 'category',
        data: items.map((c) => c.name),
        axisLabel: { color: t.muted },
        axisLine: { lineStyle: { color: t.line } },
        axisTick: { show: false },
      },
      xAxis: {
        type: 'value',
        axisLabel: { color: t.muted, formatter: '{value}%' },
        splitLine: { lineStyle: { color: t.line, opacity: 0.6 } },
      },
      series: [
        {
          type: 'bar',
          name: this.i18n.t('capacity.utilizationShort'),
          barMaxWidth: 16,
          itemStyle: { borderRadius: [0, 4, 4, 0] },
          data: items.map((c) => ({
            value: c.utilization * 100,
            itemStyle: c.utilization >= 1 ? { color: t.bad } : {},
          })),
          label: {
            show: true,
            position: 'right',
            color: t.ink,
            formatter: (p: { value: number }) => `${this.i18n.number(p.value)}%`,
          },
          markLine: {
            symbol: 'none',
            lineStyle: { color: t.muted, type: 'dashed' },
            label: { color: t.muted, formatter: this.i18n.t('capacity.targetLine') },
            data: [{ xAxis: target }],
          },
        },
      ],
    });
  });
  protected readonly utilizationTable = computed(() => ({
    head: [this.i18n.t('field.component'), this.i18n.t('capacity.utilizationShort')],
    rows: this.busiest().map((c) => [c.name, this.i18n.percent(c.utilization, 1)]),
  }));
  protected readonly scaling = computed(() => {
    const items = this.result.data()!.scaling;
    return (t: ChartTokens) => ({
      ...axes(
        t,
        items.map((s) => s.replicas),
        (v) => `${this.i18n.number(v)}%`,
        this.i18n.t('capacity.utilizationShort'),
      ),
      series: [
        {
          type: 'line',
          name: this.i18n.t('capacity.utilizationShort'),
          data: items.map((s) => Math.round(s.utilization * 1000) / 10),
          symbolSize: 8,
          lineStyle: { width: 2 },
          markLine: {
            symbol: 'none',
            lineStyle: { color: t.muted, type: 'dashed' },
            label: { show: false },
            data: [{ yAxis: 100 }],
          },
        },
      ],
    });
  });
  protected readonly scalingTable = computed(() => ({
    head: [
      this.i18n.t('capacity.instances'),
      this.i18n.t('capacity.utilizationShort'),
      this.i18n.t('capacity.response'),
    ],
    rows: this.result
      .data()!
      .scaling.map((s) => [
        s.replicas,
        this.i18n.percent(s.utilization, 1),
        s.responseMs === null
          ? this.i18n.t('capacity.unstable')
          : `${this.i18n.number(s.responseMs, 1)} ms`,
      ]),
  }));
  protected readonly storage = computed(() => {
    const items = this.result.data()!.storage.projection;
    const capacity = this.parameters().storageCapacityGb;
    return (t: ChartTokens) => ({
      ...legend(t),
      ...axes(
        t,
        items.map((s) => s.month),
        (v) => this.i18n.number(v),
        'GB',
      ),
      series: [
        {
          type: 'line',
          name: this.i18n.t('capacity.stored'),
          data: items.map((s) => s.totalGb),
          symbolSize: 8,
          lineStyle: { width: 2 },
          areaStyle: { opacity: 0.1 },
        },
        ...(capacity
          ? [
              {
                type: 'line',
                name: this.i18n.t('capacity.storageCapacity'),
                data: items.map(() => capacity),
                symbol: 'none',
                lineStyle: { width: 2, type: 'dashed' },
              },
            ]
          : []),
      ],
    });
  });
  protected readonly storageTable = computed(() => ({
    head: [this.i18n.t('capacity.month'), 'GB'],
    rows: this.result
      .data()!
      .storage.projection.map((s) => [s.month, this.i18n.number(s.totalGb, 1)]),
  }));
}
