import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { Catalog, PROTOCOLS, PropertyValue, Protocol } from '../../core/api/models';
import { LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { Problem } from '../../core/http/problem';
import { CONNECTION_PROPERTIES } from './connection-properties';
import { EditorStore } from './editor-store';
import {
  incompatibility,
  isAsync,
  updateComponent,
  updateConnection,
  withProperty,
} from './graph-ops';
import { ComponentDecisions } from '../governance/component-decisions';
import { PropertyFields } from './property-fields';

/** Edits what is selected. Every keystroke goes to the model, but the field itself is never recreated. */
@Component({
  selector: 'app-property-panel',
  imports: [PropertyFields, ComponentDecisions, TranslatePipe, LabelPipe],
  template: `
    @if (component(); as c) {
      <h2>{{ 'panel.component' | t }}</h2>
      <p class="muted">{{ typeName() }}</p>
      <label class="field"
        ><span>{{ 'field.name' | t }}</span>
        <input
          class="input"
          data-property="name"
          maxlength="120"
          required
          [value]="c.name"
          (input)="rename($any($event.target).value)"
          (blur)="$any($event.target).value = component()?.name ?? ''"
      /></label>
      <label class="field"
        ><span>{{ 'field.description' | t }}</span>
        <textarea
          class="input"
          rows="2"
          maxlength="4000"
          [value]="c.description"
          (input)="describe($any($event.target).value)"
        ></textarea>
      </label>
      <app-component-decisions [projectId]="projectId()" [componentId]="c.id" />
      <app-property-fields
        [definitions]="definitions()"
        [values]="c.properties"
        (changed)="setProperty($event)"
      />
    } @else if (connection(); as e) {
      <h2>{{ 'panel.connection' | t }}</h2>
      <p class="muted">{{ ends() }}</p>
      <label class="field"
        ><span>{{ 'field.protocol' | t }}</span>
        <select class="input" (change)="setProtocol($any($event.target).value)">
          @for (p of allowedProtocols(); track p) {
            <option [value]="p" [selected]="p === e.protocol">{{ p | label }}</option>
          }
        </select></label
      >
      <label class="check"
        ><input
          type="checkbox"
          [checked]="e.async"
          (change)="setAsync($any($event.target).checked)"
        />{{ 'panel.async' | t }}</label
      >
      <label class="field"
        ><span>{{ 'panel.label' | t }}</span>
        <input
          class="input"
          maxlength="120"
          [value]="e.label"
          (input)="setLabel($any($event.target).value)"
      /></label>
      <button type="button" class="btn" (click)="reverse()">
        <i class="pi pi-arrow-right-arrow-left" aria-hidden="true"></i>{{ 'panel.reverse' | t }}
      </button>
      <app-property-fields
        [definitions]="connectionProperties"
        [values]="e.properties"
        (changed)="setProperty($event)"
      />
    } @else if (group(); as g) {
      <h2>{{ 'panel.group' | t }}</h2>
      <label class="field"
        ><span>{{ 'field.name' | t }}</span>
        <input
          class="input"
          maxlength="120"
          [value]="g.name"
          (input)="renameGroup($any($event.target).value)"
      /></label>
    } @else if (store.selection().size > 1) {
      <h2>{{ 'panel.many' | t: { n: store.selection().size } }}</h2>
      <p class="muted">{{ 'panel.manyHint' | t }}</p>
    } @else {
      <h2>{{ 'panel.none' | t }}</h2>
      <p class="muted">{{ 'panel.noneHint' | t }}</p>
      <h3>{{ 'panel.shortcuts' | t }}</h3>
      <dl>
        @for (s of shortcuts; track s[0]) {
          <dt>
            <kbd>{{ s[0] }}</kbd>
          </dt>
          <dd>{{ s[1] | t }}</dd>
        }
      </dl>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.75rem;
      padding: 0.95rem;
      align-content: start;
      overflow: auto;
    }
    dl {
      display: grid;
      grid-template-columns: auto 1fr;
      gap: 0.35rem 0.75rem;
      font-size: 0.84rem;
    }
    kbd {
      font: 500 0.76rem var(--font-mono);
      padding: 0.1rem 0.35rem;
      border: 1px solid var(--line-strong);
      border-radius: 3px;
      white-space: nowrap;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PropertyPanel {
  readonly catalog = input.required<Catalog>();
  readonly projectId = input.required<string>();
  protected readonly store = inject(EditorStore);
  private readonly notifier = inject(Notifier);
  protected readonly connectionProperties = CONNECTION_PROPERTIES;
  protected readonly shortcuts = [
    ['Ctrl+Z / Ctrl+Y', 'shortcut.undo'],
    ['Ctrl+C / Ctrl+V', 'shortcut.copy'],
    ['Ctrl+D', 'shortcut.duplicate'],
    ['Ctrl+A', 'shortcut.all'],
    ['Ctrl+G', 'shortcut.group'],
    ['Delete', 'shortcut.delete'],
    ['← ↑ ↓ →', 'shortcut.move'],
    ['Esc', 'shortcut.clear'],
  ] as const;

  private readonly single = computed(() => this.store.selection().size === 1);
  protected readonly component = computed(() =>
    this.single() ? this.store.selectedComponents()[0] : undefined,
  );
  protected readonly connection = computed(() =>
    this.single() ? this.store.selectedConnections()[0] : undefined,
  );
  protected readonly group = computed(() =>
    this.single() ? this.store.selectedGroups()[0] : undefined,
  );

  private readonly type = computed(() =>
    this.catalog().components.find((t) => t.type === this.component()?.type),
  );
  protected readonly typeName = computed(() => this.type()?.name ?? this.component()?.type);

  protected readonly definitions = computed(() => {
    const keys = new Set(this.type()?.propertyKeys ?? []);
    return this.catalog().properties.filter((p) => keys.has(p.key));
  });
  private readonly endpoints = computed(() => {
    const e = this.connection();
    const find = (id?: string) => this.store.model().components.find((c) => c.id === id);
    return { source: find(e?.sourceId), target: find(e?.targetId) };
  });
  protected readonly ends = computed(
    () => `${this.endpoints().source?.name} → ${this.endpoints().target?.name}`,
  );
  protected readonly allowedProtocols = computed(() => {
    const { source, target } = this.endpoints();
    return source && target ? PROTOCOLS.filter((p) => !incompatibility(source, target, p)) : [];
  });

  protected rename(name: string): void {
    if (name.trim()) {
      const id = this.component()!.id;
      this.store.apply((m) => updateComponent(m, id, { name }), `name:${id}`);
    }
  }
  protected describe(description: string): void {
    const id = this.component()!.id;
    this.store.apply((m) => updateComponent(m, id, { description }), `description:${id}`);
  }
  protected setProperty(change: { key: string; value: PropertyValue | undefined }): void {
    const c = this.component();
    const target = c ?? this.connection()!;
    const properties = withProperty(target.properties, change.key, change.value);
    this.store.apply(
      (m) =>
        c
          ? updateComponent(m, c.id, { properties })
          : updateConnection(m, target.id, { properties }),
      `${change.key}:${target.id}`,
    );
  }
  protected setProtocol(protocol: Protocol): void {
    const id = this.connection()!.id;
    this.store.apply((m) => updateConnection(m, id, { protocol, async: isAsync(protocol) }));
  }
  protected setAsync(async: boolean): void {
    const id = this.connection()!.id;
    this.store.apply((m) => updateConnection(m, id, { async }));
  }
  protected setLabel(label: string): void {
    const id = this.connection()!.id;
    this.store.apply((m) => updateConnection(m, id, { label }), `label:${id}`);
  }
  protected renameGroup(name: string): void {
    const id = this.group()!.id;
    this.store.apply(
      (m) => ({ ...m, groups: m.groups.map((g) => (g.id === id ? { ...g, name } : g)) }),
      `group:${id}`,
    );
  }
  /** Inverts the direction when the protocol still makes sense the other way around. */
  protected reverse(): void {
    const e = this.connection()!;
    const { source, target } = this.endpoints();
    const error =
      source && target ? incompatibility(target, source, e.protocol) : 'broken-connection';
    if (error) {
      this.notifier.failure(new Problem(422, error, error));
    } else {
      this.store.apply((m) =>
        updateConnection(m, e.id, { sourceId: e.targetId, targetId: e.sourceId }),
      );
    }
  }
}
