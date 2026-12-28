import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { FFlowModule } from '@foblex/flow';
import { CATEGORIES, ComponentType } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';

@Component({
  selector: 'app-component-palette',
  imports: [FFlowModule, TranslatePipe, LabelPipe],
  template: `
    <label class="field">
      <span class="sr-only">{{ 'palette.search' | t }}</span>
      <input
        class="input"
        type="search"
        [placeholder]="'palette.search' | t"
        [value]="query()"
        (input)="query.set($any($event.target).value)"
      />
    </label>
    <p class="muted">{{ 'palette.hint' | t }}</p>
    @for (group of groups(); track group.category) {
      <section>
        <h3>{{ group.category | label }}</h3>
        <div class="items">
          @for (item of group.items; track item.type) {
            <button
              type="button"
              fExternalItem
              [fExternalItemId]="item.type"
              [fData]="item.type"
              [title]="item.description"
              [style.--tone]="'var(--cat-' + item.category.toLowerCase() + ')'"
              (click)="picked.emit(item)"
            >
              <i class="pi" [class]="'pi-' + item.icon.replace('pi-', '')" aria-hidden="true"></i
              ><span>{{ item.name }}</span>
            </button>
          }
        </div>
      </section>
    } @empty {
      <p class="muted">{{ 'palette.none' | t }}</p>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.75rem;
      padding: 0.85rem;
      align-content: start;
      overflow: auto;
    }
    p {
      font-size: 0.8125rem;
    }
    h3 {
      font-size: 0.8125rem;
      color: var(--ink-2);
      margin-bottom: 0.35rem;
    }
    .items {
      display: grid;
      gap: 3px;
    }
    button {
      display: flex;
      align-items: center;
      gap: 0.6rem;
      min-height: 2.1rem;
      padding: 0.2rem 0.6rem;
      border: 1px solid var(--line);
      border-left: 4px solid var(--tone);
      border-radius: 3px;
      background: var(--surface);
      color: var(--ink);
      font: 500 0.84rem var(--font-sans);
      text-align: left;
      cursor: grab;
      &:hover {
        border-color: var(--tone);
      }
      .pi {
        color: var(--tone);
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ComponentPalette {
  readonly types = input.required<ComponentType[]>();
  readonly picked = output<ComponentType>();
  protected readonly query = signal('');
  private readonly i18n = inject(I18n);

  protected readonly groups = computed(() => {
    const plain = (s: string) => s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
    const q = plain(this.query().trim());
    const found = this.types().filter(
      (t) => !q || plain(`${t.name} ${t.description} ${this.i18n.label(t.category)}`).includes(q),
    );
    return CATEGORIES.map((category) => ({
      category,
      items: found.filter((t) => t.category === category),
    })).filter((g) => g.items.length);
  });
}
