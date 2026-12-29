import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';
import {
  ArchitectureModel,
  ComponentNode,
  Fault,
  FAULT_TYPES,
  FaultType,
} from '../../core/api/models';
import { LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';

type Target = 'NONE' | 'COMPONENT' | 'CONNECTION' | 'LOCATION' | 'ANY';
const TARGETS: Partial<Record<FaultType, Target>> = {
  TRAFFIC_INCREASE: 'NONE',
  TRAFFIC_SPIKE: 'NONE',
  CONNECTION_TIMEOUT: 'CONNECTION',
  NETWORK_PARTITION: 'ANY',
  ZONE_DOWN: 'LOCATION',
  REGION_DOWN: 'LOCATION',
};
export const targetOf = (type: FaultType): Target => TARGETS[type] ?? 'COMPONENT';

/** Default magnitude and its unit. Types that are missing here do not use a magnitude. */
const MAGNITUDE: Partial<Record<FaultType, { value: number; max: number; label: TextKey }>> = {
  TRAFFIC_INCREASE: { value: 3, max: 1000, label: 'fault.multiplier' },
  TRAFFIC_SPIKE: { value: 5, max: 1000, label: 'fault.multiplier' },
  LATENCY_INCREASE: { value: 10, max: 1000, label: 'fault.multiplier' },
  CPU_SATURATION: { value: 0.7, max: 1, label: 'fault.fraction' },
  MEMORY_SATURATION: { value: 0.8, max: 1, label: 'fault.fraction' },
  MESSAGE_ACCUMULATION: { value: 5000, max: 1e9, label: 'fault.messages' },
  REPLICA_LOSS: { value: 1, max: 1000, label: 'fault.replicas' },
  SCALE_OUT: { value: 2, max: 1000, label: 'fault.replicas' },
  PROCESSING_FAILURE: { value: 0.5, max: 1, label: 'fault.fraction' },
};

/** Zones or regions declared in the diagram. A component may be placed in several, separated by commas. */
export function locations(m: ArchitectureModel, key: 'zone' | 'region'): string[] {
  const all = m.components.flatMap((c) => String(c.properties[key] ?? '').split(','));
  return [...new Set(all.map((x) => x.trim()).filter(Boolean))].sort();
}

const SUPPORT = [
  'CERTIFICATE_AUTHORITY',
  'SECRETS_MANAGER',
  'DNS',
  'KUBERNETES_CLUSTER',
  'SERVICE_MESH',
];
/** Observability and support components are left out of the simulation by the server, so they cannot fail either. */
export const canFail = (c: ComponentNode) =>
  c.category !== 'OBSERVABILITY' && !SUPPORT.includes(c.type);

export function simulable(m: ArchitectureModel): ArchitectureModel {
  const components = m.components.filter(canFail);
  const ids = new Set(components.map((c) => c.id));
  return {
    ...m,
    components,
    connections: m.connections.filter((e) => ids.has(e.sourceId) && ids.has(e.targetId)),
  };
}

/** Fault of a type, pointing at something valid, or at nothing when the diagram has nothing of that kind. */
export function newFault(
  type: FaultType,
  architecture: ArchitectureModel,
  at = 10,
  lasts = 25,
): Fault {
  const m = simulable(architecture);
  const target = targetOf(type);
  const places = locations(m, type === 'REGION_DOWN' ? 'region' : 'zone');
  return {
    type,
    componentId: target === 'COMPONENT' || target === 'ANY' ? (m.components[0]?.id ?? null) : null,
    connectionId: target === 'CONNECTION' ? (m.connections[0]?.id ?? null) : null,
    location: target === 'LOCATION' ? (places[0] ?? null) : null,
    atSecond: at,
    durationSeconds: lasts,
    magnitude: MAGNITUDE[type]?.value ?? 0,
  };
}

/** Editable list of the events of a simulation. */
@Component({
  selector: 'app-fault-list',
  imports: [TranslatePipe, LabelPipe],
  template: `
    @for (f of faults(); track $index) {
      <fieldset>
        <legend class="sr-only">{{ 'simulation.event' | t: { n: $index + 1 } }}</legend>
        <div class="head">
          <select
            class="input"
            [attr.aria-label]="'simulation.eventType' | t"
            (change)="retype($index, $any($event.target).value)"
          >
            @for (type of types; track type) {
              <option [value]="type" [selected]="type === f.type">{{ type | label }}</option>
            }
          </select>
          <button
            type="button"
            class="btn quiet icon"
            [attr.aria-label]="
              ('action.delete' | t) + ' ' + ('simulation.event' | t: { n: $index + 1 })
            "
            (click)="remove($index)"
          >
            <i class="pi pi-trash" aria-hidden="true"></i>
          </button>
        </div>
        @switch (target(f.type)) {
          @case ('NONE') {}
          @case ('COMPONENT') {
            <select
              class="input"
              [attr.aria-label]="'field.component' | t"
              (change)="point($index, 'c:' + $any($event.target).value)"
            >
              @for (c of reachable().components; track c.id) {
                <option [value]="c.id" [selected]="c.id === f.componentId">{{ c.name }}</option>
              }
            </select>
          }
          @default {
            @if (targets(f).length) {
              <select
                class="input"
                [attr.aria-label]="'simulation.target' | t"
                (change)="point($index, $any($event.target).value)"
              >
                @for (g of targets(f); track g.label) {
                  <optgroup [label]="g.label | t">
                    @for (o of g.options; track o.value) {
                      <option [value]="o.value" [selected]="o.value === pointer(f)">
                        {{ o.name }}
                      </option>
                    }
                  </optgroup>
                }
              </select>
            } @else {
              <p class="notice warn">{{ 'simulation.noLocations' | t }}</p>
            }
          }
        }
        <div class="numbers">
          <label class="field"
            ><span>{{ 'simulation.at' | t }}</span
            ><input
              class="input"
              type="number"
              min="0"
              [max]="duration()"
              step="1"
              [value]="f.atSecond"
              (input)="number($index, 'atSecond', $any($event.target))"
          /></label>
          <label class="field"
            ><span>{{ 'simulation.for' | t }}</span
            ><input
              class="input"
              type="number"
              min="0"
              max="1800"
              step="1"
              [value]="f.durationSeconds"
              (input)="number($index, 'durationSeconds', $any($event.target))"
          /></label>
          @if (magnitude(f.type); as m) {
            <label class="field"
              ><span>{{ m.label | t }}</span
              ><input
                class="input"
                type="number"
                min="0"
                [max]="m.max"
                step="any"
                [value]="f.magnitude"
                (input)="number($index, 'magnitude', $any($event.target))"
            /></label>
          }
        </div>
      </fieldset>
    } @empty {
      <p class="muted">{{ 'simulation.noEvents' | t }}</p>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.85rem;
    }
    fieldset {
      margin: 0;
      padding: 0.75rem;
      border: 1px solid var(--line);
      border-radius: var(--radius);
      display: grid;
      gap: 0.5rem;
      min-width: 0;
    }
    .head {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      gap: 0.5rem;
    }
    .numbers {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: 0.5rem;
      align-items: end;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FaultList {
  readonly model = input.required<ArchitectureModel>();
  readonly duration = input.required<number>();
  readonly faults = model.required<Fault[]>();
  protected readonly types = FAULT_TYPES;
  protected readonly target = targetOf;
  private readonly names = computed(
    () => new Map(this.model().components.map((c) => [c.id, c.name])),
  );

  protected magnitude(type: FaultType) {
    return MAGNITUDE[type];
  }
  protected pointer(f: Fault): string {
    return f.location
      ? `l:${f.location}`
      : f.connectionId
        ? `e:${f.connectionId}`
        : `c:${f.componentId}`;
  }
  protected targets(f: Fault) {
    const m = this.model();
    const target = targetOf(f.type);
    const places =
      f.type === 'REGION_DOWN'
        ? locations(m, 'region')
        : f.type === 'ZONE_DOWN'
          ? locations(m, 'zone')
          : [...locations(m, 'zone'), ...locations(m, 'region')];
    const groups: { label: TextKey; options: { value: string; name: string }[] }[] = [
      {
        label: 'list.components',
        options:
          target === 'ANY'
            ? this.reachable().components.map((c) => ({ value: `c:${c.id}`, name: c.name }))
            : [],
      },
      {
        label: 'simulation.connections',
        options:
          target === 'LOCATION'
            ? []
            : this.reachable().connections.map((e) => ({
                value: `e:${e.id}`,
                name: `${this.names().get(e.sourceId)} → ${this.names().get(e.targetId)}`,
              })),
      },
      {
        label: 'simulation.locations',
        options: target === 'CONNECTION' ? [] : places.map((p) => ({ value: `l:${p}`, name: p })),
      },
    ];
    return groups.filter((g) => g.options.length);
  }

  protected readonly reachable = computed(() => simulable(this.model()));

  private change(index: number, change: Partial<Fault>): void {
    this.faults.update((all) => all.map((f, i) => (i === index ? { ...f, ...change } : f)));
  }
  protected retype(index: number, type: FaultType): void {
    const { atSecond, durationSeconds, componentId } = this.faults()[index];
    const next = newFault(type, this.model(), atSecond, durationSeconds);
    this.change(index, {
      ...next,
      componentId: next.componentId ? (componentId ?? next.componentId) : null,
    });
  }
  protected point(index: number, pointer: string): void {
    const value = pointer.slice(2);
    this.change(index, {
      componentId: pointer.startsWith('c:') ? value : null,
      connectionId: pointer.startsWith('e:') ? value : null,
      location: pointer.startsWith('l:') ? value : null,
    });
  }
  protected number(
    index: number,
    key: 'atSecond' | 'durationSeconds' | 'magnitude',
    field: HTMLInputElement,
  ): void {
    if (field.validity.valid && field.value) {
      this.change(index, { [key]: field.valueAsNumber });
    }
  }
  protected remove(index: number): void {
    this.faults.update((all) => all.filter((_, i) => i !== index));
  }
}
