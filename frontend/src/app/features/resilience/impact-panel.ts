import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import type { BlastRadius } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { LevelBadge } from '../../shared/ui/ui';

/** Everything the rules concluded about the reach of a failure. */
@Component({
  selector: 'app-impact-panel',
  imports: [TranslatePipe, LabelPipe, LevelBadge],
  template: `
    <dl class="figures">
      <div>
        <dt>{{ 'resilience.origin' | t }}</dt>
        <dd class="text">{{ origin() }}</dd>
      </div>
      <div>
        <dt>{{ 'resilience.impacted' | t }}</dt>
        <dd>{{ i18n.number(impact().impactedShare) }}%</dd>
      </div>
      <div>
        <dt>{{ 'resilience.direct' | t }}</dt>
        <dd>
          {{ impact().directIds.length }}<small>{{ names(impact().directIds) }}</small>
        </dd>
      </div>
      <div>
        <dt>{{ 'resilience.indirect' | t }}</dt>
        <dd>
          {{ impact().indirectIds.length }}<small>{{ names(impact().indirectIds) }}</small>
        </dd>
      </div>
    </dl>
    <div class="grid-2">
      <section>
        <h3>{{ 'resilience.flows' | t }}</h3>
        <ul class="plain">
          @for (f of impact().flows; track f.name) {
            <li>
              <app-level [value]="f.level" /> <strong>{{ f.name }}</strong>
              @if (f.derived) {
                <small class="muted">({{ 'resilience.flowDerived' | t }})</small>
              }
              @if (f.causes.length) {
                <small class="muted">{{ names(f.causes) }}</small>
              }
            </li>
          } @empty {
            <li>—</li>
          }
        </ul>
      </section>
      <section>
        <h3>{{ 'resilience.paths' | t }}</h3>
        <ul class="plain">
          @for (p of impact().paths; track $index) {
            <li>{{ path(p) }}</li>
          } @empty {
            <li class="muted">{{ 'resilience.noPaths' | t }}</li>
          }
        </ul>
      </section>
      <section>
        <h3>{{ 'resilience.protections' | t }}</h3>
        <ul class="plain">
          @for (p of impact().protections; track $index) {
            <li>
              <span class="tag" [class.good]="p.acted">{{
                (p.acted ? 'resilience.acted' : 'resilience.idle') | t
              }}</span>
              {{ p.pattern | label }} — {{ element()(p.targetId) }}
            </li>
          } @empty {
            <li class="muted">{{ 'resilience.noProtections' | t }}</li>
          }
        </ul>
      </section>
      <section>
        <h3>{{ 'resilience.risks' | t }}</h3>
        <ul class="plain">
          @for (r of impact().risks; track r.type) {
            <li>
              <i class="pi pi-exclamation-triangle" aria-hidden="true"></i>
              <strong>{{ r.type | label }}</strong>
              @if (r.value !== null) {
                ({{ i18n.number(r.value) }})
              }
              <small class="muted">{{ names(r.componentIds) }}</small>
            </li>
          } @empty {
            <li class="muted">{{ 'resilience.noRisks' | t }}</li>
          }
        </ul>
      </section>
    </div>
  `,
  styles: `
    :host {
      display: grid;
      gap: 1rem;
    }
    .text {
      font-size: 1.05rem;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      gap: 0.1rem 0.45rem;
      padding: 0.35rem 0;
      border-bottom: 1px solid var(--line);
      font-size: 0.9rem;
      overflow-wrap: anywhere;
      &:last-child {
        border: 0;
      }
    }
    .pi-exclamation-triangle {
      color: var(--risk);
      font-size: 0.8rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ImpactPanel {
  readonly impact = input.required<BlastRadius>();
  /** Name of a component or connection of the current diagram. */
  readonly element = input.required<(id: string) => string>();
  protected readonly i18n = inject(I18n);

  private readonly nameOf = (id: string) => this.impact().names[id] ?? this.element()(id);
  protected readonly origin = computed(() => {
    const i = this.impact();
    return (
      [
        ...i.originIds.map(this.nameOf),
        ...i.originConnections.map((id) => this.element()(id)),
      ].join(', ') || this.i18n.t('resilience.originTraffic')
    );
  });
  protected names(ids: string[]): string {
    return ids.map(this.nameOf).join(', ');
  }
  protected path(ids: string[]): string {
    return ids.map(this.nameOf).join(' → ');
  }
}
