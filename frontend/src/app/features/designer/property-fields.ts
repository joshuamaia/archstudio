import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import type { Properties, PropertyDefinition, PropertyValue } from '../../core/api/models';
import { I18n, TranslatePipe } from '../../core/i18n/i18n';

/** Inputs generated from the definitions of the catalogue. An empty field means "not informed". */
@Component({
  selector: 'app-property-fields',
  imports: [TranslatePipe],
  template: `
    @for (group of groups(); track group.name) {
      <details [open]="group.name !== 'cost'">
        <summary>
          {{ i18n.dynamic('group.' + group.name, group.name) }}
          <span class="tag">{{ group.filled }}/{{ group.items.length }}</span>
        </summary>
        <div class="list">
          @for (p of group.items; track p.key) {
            <!-- The control is inside the switch, where the rule does not look. -->
            <!-- eslint-disable-next-line @angular-eslint/template/label-has-associated-control -->
            <label class="field">
              <span
                >{{ i18n.dynamic('prop.' + p.key, p.key) }}
                @if (p.unit) {
                  <small> ({{ p.unit }})</small>
                }
              </span>
              @switch (p.kind) {
                @case ('BOOLEAN') {
                  <select
                    class="input"
                    [attr.data-property]="p.key"
                    [value]="text(p.key)"
                    (change)="emitFlag(p.key, $any($event.target).value)"
                  >
                    <option value="" [selected]="text(p.key) === ''">
                      {{ 'prop.unknown' | t }}
                    </option>
                    <option value="true" [selected]="text(p.key) === 'true'">
                      {{ 'prop.yes' | t }}
                    </option>
                    <option value="false" [selected]="text(p.key) === 'false'">
                      {{ 'prop.no' | t }}
                    </option>
                  </select>
                }
                @case ('SELECT') {
                  <select
                    class="input"
                    [attr.data-property]="p.key"
                    (change)="
                      changed.emit({ key: p.key, value: $any($event.target).value || undefined })
                    "
                  >
                    <option value="" [selected]="text(p.key) === ''">
                      {{ 'prop.unknown' | t }}
                    </option>
                    @for (o of p.options; track o) {
                      <option [value]="o" [selected]="text(p.key) === o">
                        {{ i18n.label(o) }}
                      </option>
                    }
                  </select>
                }
                @case ('TEXT') {
                  <input
                    class="input"
                    type="text"
                    maxlength="400"
                    [attr.data-property]="p.key"
                    [value]="text(p.key)"
                    (input)="
                      changed.emit({ key: p.key, value: $any($event.target).value || undefined })
                    "
                  />
                }
                @default {
                  <input
                    class="input"
                    type="number"
                    [attr.data-property]="p.key"
                    [min]="p.min ?? 0"
                    [max]="p.max ?? null"
                    [step]="p.kind === 'INTEGER' ? 1 : 'any'"
                    [value]="text(p.key)"
                    (input)="emitNumber(p, $any($event.target))"
                  />
                }
              }
            </label>
          }
        </div>
      </details>
    }
  `,
  styles: `
    details {
      border-top: 1px solid var(--line);
    }
    summary {
      padding: 0.65rem 0;
      cursor: pointer;
      font-weight: 650;
      font-size: 0.875rem;
    }
    .list {
      display: grid;
      gap: 0.6rem;
      grid-template-columns: repeat(auto-fill, minmax(8.2rem, 1fr));
      padding-bottom: 0.9rem;
      align-items: end;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PropertyFields {
  readonly definitions = input.required<PropertyDefinition[]>();
  readonly values = input.required<Properties>();
  readonly changed = output<{ key: string; value: PropertyValue | undefined }>();
  protected readonly i18n = inject(I18n);

  protected readonly groups = computed(() => {
    const groups = new Map<string, PropertyDefinition[]>();
    for (const d of this.definitions()) {
      groups.set(d.group, [...(groups.get(d.group) ?? []), d]);
    }
    return [...groups].map(([name, items]) => ({
      name,
      items,
      filled: items.filter((p) => p.key in this.values()).length,
    }));
  });

  protected text(key: string): string {
    const value = this.values()[key];
    return value === undefined || value === null ? '' : String(value);
  }

  protected emitFlag(key: string, value: string): void {
    this.changed.emit({ key, value: value === '' ? undefined : value === 'true' });
  }

  /** Values out of range are kept in the field, marked by the browser, and not applied to the model. */
  protected emitNumber(p: PropertyDefinition, field: HTMLInputElement): void {
    if (field.validity.valid) {
      this.changed.emit({
        key: p.key,
        value: field.value === '' ? undefined : field.valueAsNumber,
      });
    }
  }
}
