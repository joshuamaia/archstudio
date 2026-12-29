import { ChangeDetectionStrategy, Component, computed, inject, input, model } from '@angular/core';
import {
  ArchitectureModel,
  Catalog,
  IMPACT_LEVELS,
  INDICATORS,
  OPERATORS,
  ReviewTrigger,
  SEVERITIES,
  TRIGGER_TYPES,
  TriggerType,
} from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';

const METRICS: TriggerType[] = ['INSTANCES', 'COUPLING', 'PROPERTY', 'INDICATOR'];
const DATES: TriggerType[] = ['REVIEW_DATE', 'ASSUMPTION_EXPIRED'];

/** Fields that do not belong to a type are emptied, so the server never sees leftovers of another one. */
export function newTrigger(type: TriggerType): ReviewTrigger {
  const metric = METRICS.includes(type);
  return {
    id: null,
    type,
    targetId: null,
    subject: type === 'PROPERTY' ? 'instances' : type === 'INDICATOR' ? 'resilience' : null,
    conditionId: null,
    operator: metric ? (type === 'INDICATOR' ? 'LT' : 'GT') : null,
    value: metric
      ? type === 'INDICATOR'
        ? '60'
        : type === 'COUPLING'
          ? '6'
          : '1'
      : type === 'SIMULATION'
        ? 'DEGRADED'
        : null,
    severity: 'MEDIUM',
    strict: type === 'SIMULATION',
    note: '',
  };
}

/** What is still missing, as the server would refuse it. */
export function isComplete(t: ReviewTrigger): boolean {
  const numeric = t.value !== null && t.value.trim() !== '' && Number.isFinite(Number(t.value));
  if (DATES.includes(t.type)) {
    return !!t.value;
  }
  if (t.type === 'SIMULATION') {
    return !!t.targetId;
  }
  if (!METRICS.includes(t.type)) {
    return true;
  }
  const equality = t.operator === 'EQ' || t.operator === 'NEQ';
  return numeric || (t.type === 'PROPERTY' && equality && !!t.value?.trim());
}

@Component({
  selector: 'app-trigger-editor',
  imports: [TranslatePipe, LabelPipe],
  template: `
    <h3>{{ 'decisions.triggers' | t }}</h3>
    <p class="muted">{{ 'decisions.triggersText' | t }}</p>
    @for (t of triggers(); track $index) {
      <fieldset>
        <legend>{{ 'decisions.triggerType' | t }} {{ $index + 1 }}</legend>
        <div class="fields">
          <label class="field"
            ><span>{{ 'field.type' | t }}</span
            ><select class="input" (change)="retype($index, $any($event.target).value)">
              @for (x of types; track x) {
                <option [value]="x" [selected]="x === t.type">{{ x | label }}</option>
              }
            </select></label
          >
          @if (t.type !== 'INDICATOR' && t.type !== 'REQUIREMENTS_CHANGED' && !dated(t)) {
            <label class="field"
              ><span>{{
                (t.type === 'SIMULATION' ? 'decisions.triggerKeeps' : 'decisions.triggerTarget') | t
              }}</span
              ><select
                class="input"
                (change)="change($index, { targetId: $any($event.target).value || null })"
              >
                <option value="">
                  {{ t.type === 'SIMULATION' ? '—' : ('decisions.triggerAll' | t) }}
                </option>
                @for (c of model()?.components; track c.id) {
                  <option [value]="c.id" [selected]="c.id === t.targetId">{{ c.name }}</option>
                }
              </select>
              @if (t.type === 'SIMULATION' && !t.targetId) {
                <small class="invalid">{{ 'validation.required' | t }}</small>
              }
            </label>
          }
          @if (t.type === 'SIMULATION') {
            <label class="field"
              ><span>{{ 'decisions.triggerWhile' | t }}</span
              ><select
                class="input"
                (change)="change($index, { conditionId: $any($event.target).value || null })"
              >
                <option value="">{{ 'decisions.triggerAny' | t }}</option>
                @for (c of model()?.components; track c.id) {
                  <option [value]="c.id" [selected]="c.id === t.conditionId">{{ c.name }}</option>
                }
              </select></label
            >
            <label class="field"
              ><span>{{ 'decisions.triggerWorst' | t }}</span
              ><select
                class="input"
                (change)="change($index, { value: $any($event.target).value })"
              >
                @for (l of tolerated; track l) {
                  <option [value]="l" [selected]="l === t.value">{{ l | label }}</option>
                }
              </select></label
            >
          }
          @if (t.type === 'PROPERTY' || t.type === 'INDICATOR') {
            <label class="field"
              ><span>{{
                (t.type === 'PROPERTY' ? 'decisions.triggerProperty' : 'decisions.triggerIndicator')
                  | t
              }}</span
              ><select
                class="input"
                (change)="change($index, { subject: $any($event.target).value })"
              >
                @for (s of t.type === 'PROPERTY' ? properties() : indicators(); track s.key) {
                  <option [value]="s.key" [selected]="s.key === t.subject">{{ s.name }}</option>
                }
              </select></label
            >
          }
          @if (t.operator) {
            <label class="field"
              ><span>{{ 'decisions.operator' | t }}</span
              ><select
                class="input"
                (change)="change($index, { operator: $any($event.target).value })"
              >
                @for (o of operators; track o) {
                  <option [value]="o" [selected]="o === t.operator">{{ o | label }}</option>
                }
              </select></label
            >
          }
          @if (t.operator || dated(t)) {
            <label class="field"
              ><span>{{ (dated(t) ? 'decisions.date' : 'decisions.value') | t }}</span
              ><input
                class="input"
                maxlength="120"
                [type]="dated(t) ? 'date' : 'text'"
                [value]="t.value ?? ''"
                (input)="change($index, { value: $any($event.target).value })"
              />
              @if (!complete(t)) {
                <small class="invalid">{{ 'validation.required' | t }}</small>
              }
            </label>
          }
          <label class="field"
            ><span>{{ 'field.severity' | t }}</span
            ><select
              class="input"
              (change)="change($index, { severity: $any($event.target).value })"
            >
              @for (s of severities; track s) {
                <option [value]="s" [selected]="s === t.severity">{{ s | label }}</option>
              }
            </select></label
          >
          <label class="field"
            ><span>{{ 'decisions.triggerNote' | t }}</span
            ><input
              class="input"
              maxlength="1000"
              [value]="t.note"
              (input)="change($index, { note: $any($event.target).value })"
          /></label>
        </div>
        <div class="row ends">
          <label class="check"
            ><input
              type="checkbox"
              [checked]="t.strict"
              (change)="change($index, { strict: $any($event.target).checked })"
            />{{ 'decisions.strict' | t }}</label
          >
          <button
            type="button"
            class="btn quiet icon"
            [attr.aria-label]="('action.delete' | t) + ' ' + ($index + 1)"
            (click)="remove($index)"
          >
            <i class="pi pi-trash" aria-hidden="true"></i>
          </button>
        </div>
      </fieldset>
    } @empty {
      <p class="muted">{{ 'decisions.noTriggers' | t }}</p>
    }
    <button type="button" class="btn" [disabled]="triggers().length >= 50" (click)="add()">
      <i class="pi pi-plus" aria-hidden="true"></i>{{ 'decisions.addTrigger' | t }}
    </button>
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.6rem;
      justify-items: start;
    }
    fieldset {
      width: 100%;
      min-width: 0;
      margin: 0;
      padding: 0.6rem 0.9rem;
      border: 1px solid var(--line);
      border-radius: var(--radius);
      legend {
        font-weight: 600;
        font-size: 0.875rem;
        padding: 0 0.3rem;
      }
    }
    .ends {
      justify-content: space-between;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TriggerEditor {
  readonly triggers = model.required<ReviewTrigger[]>();
  readonly model = input.required<ArchitectureModel | undefined>();
  readonly catalog = input.required<Catalog | undefined>();
  private readonly i18n = inject(I18n);
  protected readonly types = TRIGGER_TYPES;
  protected readonly operators = OPERATORS;
  protected readonly severities = SEVERITIES;
  protected readonly tolerated = IMPACT_LEVELS.slice(0, 3);
  protected readonly complete = isComplete;
  protected readonly dated = (t: ReviewTrigger) => DATES.includes(t.type);
  protected readonly properties = computed(() =>
    (this.catalog()?.properties ?? []).map((p) => ({
      key: p.key,
      name: this.i18n.dynamic(`prop.${p.key}`, p.key),
    })),
  );
  protected readonly indicators = computed(() =>
    INDICATORS.map((key) => ({ key, name: this.i18n.dynamic(`indicator.${key}`, key) })),
  );

  protected add(): void {
    this.triggers.update((all) => [...all, newTrigger('INSTANCES')]);
  }
  protected remove(index: number): void {
    this.triggers.update((all) => all.filter((_, i) => i !== index));
  }
  protected change(index: number, change: Partial<ReviewTrigger>): void {
    this.triggers.update((all) => all.map((t, i) => (i === index ? { ...t, ...change } : t)));
  }
  protected retype(index: number, type: TriggerType): void {
    const { id, severity, note } = this.triggers()[index];
    this.change(index, { ...newTrigger(type), id, severity, note });
  }
}
