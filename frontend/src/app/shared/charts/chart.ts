import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import type { EChartsCoreOption, EChartsType } from 'echarts/core';
import { TranslatePipe } from '../../core/i18n/i18n';
import { ThemeService } from '../../core/theme';

/** Colors resolved from the current theme. Charts receive them instead of reading the document. */
export interface ChartTokens {
  series: string[];
  ink: string;
  muted: string;
  line: string;
  surface: string;
  good: string;
  warn: string;
  bad: string;
}
export interface ChartTable {
  head: string[];
  rows: (string | number)[][];
}

/** ECharts wrapper: lazy library, theme aware, resizes with its box and always offers the same data as a table. */
@Component({
  selector: 'app-chart',
  imports: [TranslatePipe],
  template: `
    <figure>
      <figcaption>
        <h3>{{ heading() }}</h3>
        <button
          type="button"
          class="btn quiet"
          [attr.aria-pressed]="asTable()"
          (click)="asTable.set(!asTable())"
        >
          <i
            class="pi"
            [class.pi-table]="!asTable()"
            [class.pi-chart-line]="asTable()"
            aria-hidden="true"
          ></i>
          {{ (asTable() ? 'chart.showChart' : 'chart.showTable') | t }}
          <span class="sr-only">: {{ heading() }}</span>
        </button>
      </figcaption>
      <div
        #host
        class="canvas"
        [hidden]="asTable()"
        [style.height.px]="height()"
        role="img"
        [attr.aria-label]="heading()"
      ></div>
      @if (asTable()) {
        <div
          class="table-wrap"
          [style.max-height.px]="height()"
          tabindex="0"
          role="region"
          [attr.aria-label]="heading()"
        >
          <table class="data">
            <thead>
              <tr>
                @for (h of table().head; track $index) {
                  <th scope="col" [class.num]="$index > 0">{{ h }}</th>
                }
              </tr>
            </thead>
            <tbody>
              @for (row of table().rows; track $index) {
                <tr>
                  @for (cell of row; track $index) {
                    <td [class.num]="$index > 0">{{ cell }}</td>
                  }
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
    </figure>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    figcaption {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 0.5rem;
    }
    .btn {
      font-size: 0.8rem;
      font-weight: 500;
      color: var(--ink-2);
    }
    .table-wrap {
      overflow: auto;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Chart {
  readonly heading = input.required<string>();
  readonly option = input.required<(tokens: ChartTokens) => EChartsCoreOption>();
  readonly table = input.required<ChartTable>();
  readonly height = input(260);
  protected readonly asTable = signal(false);

  private readonly theme = inject(ThemeService);
  private readonly host = viewChild.required<ElementRef<HTMLElement>>('host');
  private readonly chart = signal<EChartsType | null>(null);
  private readonly tokens = computed(() => {
    this.theme.theme();
    return readTokens();
  });

  constructor() {
    const destroy = inject(DestroyRef);
    let alive = true;
    let observer: ResizeObserver | undefined;
    destroy.onDestroy(() => {
      alive = false;
      observer?.disconnect();
      this.chart()?.dispose();
    });
    afterNextRender(async () => {
      const { init } = await import('./echarts');
      if (!alive) {
        return;
      }
      const element = this.host().nativeElement;
      const chart = init(element, undefined, { renderer: 'canvas' });
      observer = new ResizeObserver(() => {
        if (element.clientWidth) {
          chart.resize();
        }
      });
      observer.observe(element);
      this.chart.set(chart);
    });
    effect(() =>
      this.chart()?.setOption(
        { ...base(this.tokens()), ...this.option()(this.tokens()) },
        { notMerge: true, lazyUpdate: true },
      ),
    );
  }
}

function readTokens(): ChartTokens {
  const style = getComputedStyle(document.documentElement);
  const v = (name: string) => style.getPropertyValue(name).trim();
  return {
    series: [1, 2, 3, 4, 5].map((i) => v(`--chart-${i}`)),
    ink: v('--ink'),
    muted: v('--ink-2'),
    line: v('--line'),
    surface: v('--surface'),
    good: v('--good'),
    warn: v('--warn'),
    bad: v('--bad'),
  };
}

function base(t: ChartTokens): EChartsCoreOption {
  return {
    color: t.series,
    animationDuration: 250,
    textStyle: { fontFamily: 'Archivo Variable, Segoe UI, sans-serif', color: t.muted },
    grid: { left: 8, right: 16, top: 36, bottom: 8, containLabel: true },
    tooltip: {
      trigger: 'axis',
      backgroundColor: t.surface,
      borderColor: t.line,
      textStyle: { color: t.ink, fontSize: 12 },
    },
  };
}

/** Shared axis style: recessive grid and one value axis. */
export function axes(
  t: ChartTokens,
  categories: (string | number)[],
  format: (v: number) => string,
  unit = '',
): EChartsCoreOption {
  return {
    xAxis: {
      type: 'category',
      data: categories,
      axisLine: { lineStyle: { color: t.line } },
      axisTick: { show: false },
      axisLabel: { color: t.muted, hideOverlap: true },
    },
    yAxis: {
      type: 'value',
      name: unit,
      nameTextStyle: { color: t.muted, align: 'left' },
      splitLine: { lineStyle: { color: t.line, opacity: 0.6 } },
      axisLabel: { color: t.muted, formatter: format },
    },
  };
}

export function legend(t: ChartTokens): EChartsCoreOption {
  return {
    legend: { top: 0, right: 0, itemWidth: 14, itemHeight: 8, textStyle: { color: t.muted } },
  };
}
