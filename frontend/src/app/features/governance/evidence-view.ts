import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import type { Evidence } from '../../core/api/models';
import { I18n, TranslatePipe } from '../../core/i18n/i18n';
import { describeRule } from './store';

/** Facts behind an alert or a simulated check, copied by the server when they were observed. */
@Component({
  selector: 'app-evidence',
  imports: [RouterLink, TranslatePipe],
  template: `
    <dl>
      <dt>{{ 'governance.expected' | t }}</dt>
      <dd>{{ expected() }}</dd>
      <dt>{{ 'governance.observed' | t }}</dt>
      <dd>{{ observed() }}</dd>
      @if (where()) {
        <dt>{{ 'governance.where' | t }}</dt>
        <dd>{{ where() }}</dd>
      }
      @if (evidence().referenceVersion) {
        <dt>{{ 'governance.reference' | t }}</dt>
        <dd>v{{ evidence().referenceVersion }}</dd>
      }
      @if (evidence().simulationId; as run) {
        <dt>{{ 'governance.simulationRef' | t }}</dt>
        <dd>
          <a [routerLink]="['/projects', projectId(), 'resilience']" [queryParams]="{ run: run }">{{
            evidence().simulationName
          }}</a>
        </dd>
      }
    </dl>
  `,
  styles: `
    dl {
      display: grid;
      grid-template-columns: minmax(7rem, auto) minmax(0, 1fr);
      gap: 0.3rem 1rem;
      font-size: 0.9rem;
    }
    dt {
      color: var(--ink-2);
    }
    dd {
      overflow-wrap: anywhere;
    }
    a {
      display: inline-block;
      min-height: 1.5rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EvidenceView {
  readonly projectId = input.required<string>();
  readonly evidence = input.required<Evidence>();
  private readonly i18n = inject(I18n);
  protected readonly where = computed(() => Object.values(this.evidence().names).join(', '));
  protected readonly expected = computed(() => describeRule(this.i18n, this.evidence().expected));
  protected readonly observed = computed(() => describeRule(this.i18n, this.evidence().observed));
}
