import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import type { Pattern, Policy, PropertyValue } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Diagram, NodeMark } from '../../shared/diagram/diagram';
import { StatusView } from '../../shared/ui/ui';
import { samePolicy, Studio } from './studio';

/** Mechanisms of each component and connection. They are stored in the diagram, so versions include them. */
@Component({
  selector: 'app-mechanism-view',
  imports: [TranslatePipe, LabelPipe, Diagram, StatusView],
  template: `
    <p class="notice">
      <i class="pi pi-info-circle" aria-hidden="true"></i>{{ 'resilience.mechanismsText' | t }}
    </p>
    <app-status [state]="studio.patterns" />
    <div class="board">
      <section class="panel">
        <div class="blueprint drawing tall">
          <app-diagram
            [model]="studio.architecture.data()!"
            [marks]="marks()"
            [selectable]="true"
            [selection]="selected() ? [selected()] : []"
            [label]="'resilience.view.mechanisms' | t"
            (picked)="selected.set($event)"
            (edgePicked)="selected.set($event)"
          />
        </div>
      </section>
      <section class="panel form">
        <label class="field"
          ><span>{{ 'resilience.element' | t }}</span>
          <select class="input" (change)="selected.set($any($event.target).value)">
            <option value="">—</option>
            <optgroup [label]="'list.components' | t">
              @for (c of studio.architecture.data()!.components; track c.id) {
                <option [value]="c.id" [selected]="c.id === selected()">{{ c.name }}</option>
              }
            </optgroup>
            <optgroup [label]="'list.connections' | t">
              @for (e of studio.architecture.data()!.connections; track e.id) {
                <option [value]="e.id" [selected]="e.id === selected()">
                  {{ studio.nameOf(e.id) }}
                </option>
              }
            </optgroup>
          </select></label
        >
        @if (selected()) {
          @for (p of patterns(); track p.pattern) {
            <fieldset>
              <label class="check"
                ><input
                  type="checkbox"
                  [checked]="p.policy.enabled"
                  (change)="toggle(p.policy, $any($event.target).checked)"
                /><strong>{{ p.pattern | label }}</strong></label
              >
              @if (p.policy.enabled && p.numbers.length) {
                <div class="fields">
                  @for (n of p.numbers; track n.key) {
                    <label class="field"
                      ><span>{{ i18n.dynamic('prop.' + n.key, n.key) }}</span
                      ><input
                        class="input"
                        type="number"
                        min="0"
                        step="any"
                        required
                        [value]="n.value"
                        (input)="parameter(p.policy, n.key, $any($event.target))"
                    /></label>
                  }
                </div>
              }
              @if (p.policy.enabled && p.pattern === 'FAILOVER') {
                <label class="field"
                  ><span>{{ 'prop.recoveryStrategy' | t }}</span
                  ><select
                    class="input"
                    (change)="change(p.policy, 'recoveryStrategy', $any($event.target).value)"
                  >
                    @for (o of ['FAILOVER', 'MULTI_ZONE']; track o) {
                      <option
                        [value]="o"
                        [selected]="o === p.policy.parameters['recoveryStrategy']"
                      >
                        {{ o | label }}
                      </option>
                    }
                  </select></label
                >
              }
            </fieldset>
          } @empty {
            <p class="muted">{{ 'resilience.noPattern' | t }}</p>
          }
        } @else {
          <p class="muted">{{ 'resilience.noElement' | t }}</p>
        }
        @if (changes().length) {
          <p class="muted" role="status">
            {{ 'resilience.pending' | t: { n: changes().length } }}
          </p>
          <div class="row">
            <button type="button" class="btn primary" (click)="save()">
              {{ 'resilience.applySelected' | t }}
            </button>
            <button type="button" class="btn quiet" (click)="changes.set([])">
              {{ 'action.cancel' | t }}
            </button>
          </div>
        }
      </section>
    </div>
    <section class="panel">
      <h2>{{ 'resilience.inUse' | t }}</h2>
      <div class="table-wrap" tabindex="0" role="region" [attr.aria-label]="'resilience.inUse' | t">
        <table class="data">
          <thead>
            <tr>
              <th scope="col">{{ 'resilience.view.mechanisms' | t }}</th>
              <th scope="col">{{ 'resilience.element' | t }}</th>
              <th scope="col">{{ 'decisions.value' | t }}</th>
            </tr>
          </thead>
          <tbody>
            @for (p of studio.overview.data()!.policies; track $index) {
              <tr>
                <td>{{ p.pattern | label }}</td>
                <td>
                  <button type="button" class="btn quiet" (click)="selected.set(p.targetId)">
                    {{ studio.nameOf(p.targetId) }}
                  </button>
                </td>
                <td>{{ studio.describe(p) || '—' }}</td>
              </tr>
            } @empty {
              <tr>
                <td colspan="3" class="muted">{{ 'resilience.noneInUse' | t }}</td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    </section>
  `,
  styles: `
    :host {
      display: grid;
      gap: 1.25rem;
      min-width: 0;
    }
    .board {
      display: grid;
      gap: 1.25rem;
      grid-template-columns: minmax(0, 1fr) minmax(17rem, 22rem);
      align-items: start;
    }
    @media (max-width: 62rem) {
      .board {
        grid-template-columns: minmax(0, 1fr);
      }
    }
    .form {
      display: grid;
      gap: 0.75rem;
    }
    fieldset {
      margin: 0;
      padding: 0.5rem 0.75rem;
      border: 1px solid var(--line);
      border-radius: var(--radius);
      min-width: 0;
    }
    td .btn {
      text-align: left;
      font-weight: 500;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MechanismView {
  protected readonly studio = inject(Studio);
  protected readonly i18n = inject(I18n);
  protected readonly selected = signal('');
  /** Edited here and not saved yet. */
  protected readonly changes = signal<Policy[]>([]);

  protected readonly patterns = computed(() => {
    const id = this.selected();
    return this.studio.applicable(id).map((pattern) => {
      const policy = this.policy(pattern, id);
      return {
        pattern,
        policy,
        numbers: Object.entries({ ...this.defaults(pattern), ...policy.parameters })
          .filter(([, v]) => typeof v === 'number')
          .map(([key, value]) => ({ key, value })),
      };
    });
  });
  protected readonly marks = computed<Record<string, NodeMark>>(() => {
    const count = new Map<string, number>();
    this.studio.overview
      .data()!
      .policies.forEach((p) => count.set(p.targetId, (count.get(p.targetId) ?? 0) + 1));
    return Object.fromEntries(
      [...count].map(([id, n]) => [
        id,
        {
          tone: 'primary',
          glyph: String(n),
          text: `${this.i18n.t('resilience.view.mechanisms')}: ${n}`,
        },
      ]),
    );
  });

  private defaults(pattern: Pattern) {
    return this.studio.patterns.data()?.find((p) => p.pattern === pattern)?.defaults ?? {};
  }
  private policy(pattern: Pattern, targetId: string): Policy {
    const wanted = { pattern, targetId, enabled: false, parameters: {} };
    return (
      this.changes().find((p) => samePolicy(p, wanted)) ??
      this.studio.overview.data()!.policies.find((p) => samePolicy(p, wanted)) ??
      wanted
    );
  }
  private put(policy: Policy): void {
    this.changes.update((all) => [...all.filter((p) => !samePolicy(p, policy)), policy]);
  }
  protected toggle(policy: Policy, enabled: boolean): void {
    this.put({
      ...policy,
      enabled,
      parameters: enabled ? { ...this.defaults(policy.pattern), ...policy.parameters } : {},
    });
  }
  protected change(policy: Policy, key: string, value: PropertyValue): void {
    this.put({
      ...policy,
      parameters: { ...this.defaults(policy.pattern), ...policy.parameters, [key]: value },
    });
  }
  protected parameter(policy: Policy, key: string, field: HTMLInputElement): void {
    if (field.validity.valid && field.value) {
      this.change(policy, key, field.valueAsNumber);
    }
  }
  protected save(): void {
    this.studio.apply(this.changes(), () => this.changes.set([]));
  }
}
