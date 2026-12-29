import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { Indicator, INDICATORS, Indicators } from '../../core/api/models';
import { I18n, TranslatePipe } from '../../core/i18n/i18n';

export const LOWER_IS_BETTER: ReadonlySet<Indicator> = new Set([
  'dependencyRisk',
  'blastRadius',
  'cascadingRisk',
]);

/** The seven indicators, always with the direction that is better. */
@Component({
  selector: 'app-indicators',
  imports: [TranslatePipe],
  template: `
    <dl class="figures">
      @for (i of items(); track i.key) {
        <div>
          <dt>{{ i18n.dynamic('indicator.' + i.key, i.key) }}</dt>
          <dd>
            {{ i18n.number(i.value) }}
            <span class="bar" aria-hidden="true"><span [style.width.%]="i.value"></span></span>
            <small>{{ (i.lower ? 'indicator.lower' : 'indicator.higher') | t }}</small>
          </dd>
        </div>
      }
    </dl>
    <p class="muted">
      {{ 'indicator.confidence' | t: { n: i18n.number(values().confidence) } }}
      {{ 'indicator.notice' | t }}
    </p>
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.5rem;
    }
    p {
      font-size: 0.8125rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class IndicatorFigures {
  readonly values = input.required<Indicators>();
  protected readonly i18n = inject(I18n);
  protected readonly items = computed(() =>
    INDICATORS.map((key) => ({
      key,
      value: this.values()[key],
      lower: LOWER_IS_BETTER.has(key),
    })),
  );
}
