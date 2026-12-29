import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';
import { Architecture, DecisionLink, LINK_TYPES, LinkType, Version } from '../../core/api/models';
import { LabelPipe, TranslatePipe } from '../../core/i18n/i18n';

/** What a decision covers besides components. Connections and versions by identifier, the rest by name. */
@Component({
  selector: 'app-link-editor',
  imports: [TranslatePipe, LabelPipe],
  template: `
    <h3>{{ 'decisions.links' | t }}</h3>
    <p class="muted">{{ 'decisions.linksText' | t }}</p>
    @for (l of links(); track $index) {
      <div class="link">
        <select
          class="input"
          [attr.aria-label]="('field.type' | t) + ' ' + ($index + 1)"
          (change)="put($index, empty($any($event.target).value))"
        >
          @for (x of types; track x) {
            <option [value]="x" [selected]="x === l.type">{{ x | label }}</option>
          }
        </select>
        @if (targets()[l.type]; as options) {
          <select
            class="input"
            [attr.aria-label]="('decisions.linkValue' | t) + ' ' + ($index + 1)"
            (change)="
              put($index, { type: l.type, targetId: $any($event.target).value, value: null })
            "
          >
            @for (o of options; track o.id) {
              <option [value]="o.id" [selected]="o.id === l.targetId">{{ o.name }}</option>
            }
          </select>
        } @else {
          <input
            class="input"
            maxlength="120"
            [attr.list]="'link-' + l.type"
            [attr.aria-label]="('decisions.linkValue' | t) + ' ' + ($index + 1)"
            [value]="l.value ?? ''"
            (input)="
              put($index, { type: l.type, targetId: null, value: $any($event.target).value })
            "
          />
        }
        <button
          type="button"
          class="btn quiet icon"
          [attr.aria-label]="
            ('action.delete' | t) + ' ' + ('decisions.links' | t) + ' ' + ($index + 1)
          "
          (click)="remove($index)"
        >
          <i class="pi pi-trash" aria-hidden="true"></i>
        </button>
      </div>
    }
    @for (s of suggestions(); track s.type) {
      <datalist [id]="'link-' + s.type">
        @for (v of s.values; track v) {
          <option [value]="v"></option>
        }
      </datalist>
    }
    <button type="button" class="btn" [disabled]="links().length >= 50" (click)="add()">
      <i class="pi pi-plus" aria-hidden="true"></i>{{ 'decisions.addLink' | t }}
    </button>
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.6rem;
      justify-items: start;
    }
    .link {
      width: 100%;
      display: grid;
      grid-template-columns: minmax(8rem, 12rem) minmax(0, 1fr) auto;
      gap: 0.5rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LinkEditor {
  readonly links = model.required<DecisionLink[]>();
  readonly architecture = input.required<Architecture | undefined>();
  readonly versions = input.required<Version[] | undefined>();

  /** Types without anything to choose are not offered. */
  protected get types(): LinkType[] {
    return LINK_TYPES.filter((t) => this.targets()[t]?.length !== 0);
  }
  protected readonly targets = computed<Partial<Record<LinkType, { id: string; name: string }[]>>>(
    () => {
      const a = this.architecture();
      const names = new Map(a?.components.map((c) => [c.id, c.name]));
      return {
        CONNECTION: (a?.connections ?? []).map((e) => ({
          id: e.id,
          name: `${names.get(e.sourceId)} → ${names.get(e.targetId)}`,
        })),
        VERSION: (this.versions() ?? []).map((v) => ({
          id: v.id,
          name: `v${v.number} · ${v.name}`,
        })),
      };
    },
  );
  protected readonly suggestions = computed(() => {
    const all = this.architecture()?.components ?? [];
    const of = (key: string) =>
      [
        ...new Set(
          all
            .map((c) => c.properties[key])
            .filter(Boolean)
            .map(String),
        ),
      ].sort();
    return [
      { type: 'TECHNOLOGY', values: of('technology') },
      { type: 'ENVIRONMENT', values: of('environment') },
      { type: 'BOUNDED_CONTEXT', values: of('boundedContext') },
      { type: 'BUSINESS_FLOW', values: of('businessFlow') },
    ];
  });

  protected empty(type: LinkType): DecisionLink {
    return { type, targetId: this.targets()[type]?.[0]?.id ?? null, value: null };
  }
  protected add(): void {
    this.links.update((all) => [...all, this.empty('TECHNOLOGY')]);
  }
  protected put(index: number, link: DecisionLink): void {
    this.links.update((all) => all.map((l, i) => (i === index ? link : l)));
  }
  protected remove(index: number): void {
    this.links.update((all) => all.filter((_, i) => i !== index));
  }
}
