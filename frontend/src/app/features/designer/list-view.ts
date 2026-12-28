import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { PROTOCOLS, Protocol } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { Problem } from '../../core/http/problem';
import { EditorStore } from './editor-store';

/** The same drawing as tables. Everything that needs a mouse on the canvas can be done here with the keyboard. */
@Component({
  selector: 'app-list-view',
  imports: [TranslatePipe, LabelPipe],
  template: `
    <section class="panel">
      <header>
        <h2>{{ 'list.components' | t }}</h2>
      </header>
      <div class="table-wrap" tabindex="0">
        <table class="data">
          <thead>
            <tr>
              <th scope="col">{{ 'field.name' | t }}</th>
              <th scope="col">{{ 'field.type' | t }}</th>
              <th scope="col">{{ 'list.calls' | t }}</th>
              <th scope="col">{{ 'list.calledBy' | t }}</th>
              <th>
                <span class="sr-only">{{ 'field.actions' | t }}</span>
              </th>
            </tr>
          </thead>
          <tbody>
            @for (c of rows(); track c.id) {
              <tr [class.selected]="store.selection().has(c.id)">
                <td>
                  <button
                    type="button"
                    class="btn quiet"
                    [attr.aria-pressed]="store.selection().has(c.id)"
                    (click)="store.select([c.id])"
                  >
                    {{ c.name }}
                  </button>
                </td>
                <td>{{ c.type }}</td>
                <td>{{ c.calls || '—' }}</td>
                <td>{{ c.calledBy || '—' }}</td>
                <td>
                  <button
                    type="button"
                    class="btn quiet icon"
                    [attr.aria-label]="('action.delete' | t) + ' ' + c.name"
                    (click)="remove(c.id)"
                  >
                    <i class="pi pi-trash" aria-hidden="true"></i>
                  </button>
                </td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    </section>
    <section class="panel">
      <header>
        <h2>{{ 'list.connections' | t }}</h2>
      </header>
      <form class="fields" (submit)="connect($event)">
        <label class="field"
          ><span>{{ 'field.source' | t }}</span>
          <select class="input" (change)="source.set($any($event.target).value)">
            <option value=""></option>
            @for (c of store.model().components; track c.id) {
              <option [value]="c.id">{{ c.name }}</option>
            }
          </select></label
        >
        <label class="field"
          ><span>{{ 'field.target' | t }}</span>
          <select class="input" (change)="target.set($any($event.target).value)">
            <option value=""></option>
            @for (c of store.model().components; track c.id) {
              <option [value]="c.id">{{ c.name }}</option>
            }
          </select></label
        >
        <label class="field"
          ><span>{{ 'field.protocol' | t }}</span>
          <select class="input" (change)="protocol.set($any($event.target).value)">
            <option value="">{{ 'list.suggested' | t }}</option>
            @for (p of protocols; track p) {
              <option [value]="p">{{ p | label }}</option>
            }
          </select></label
        >
        <button class="btn primary" [disabled]="!source() || !target()">
          {{ 'list.connect' | t }}
        </button>
      </form>
      <div class="table-wrap" tabindex="0">
        <table class="data">
          <thead>
            <tr>
              <th scope="col">{{ 'field.source' | t }}</th>
              <th scope="col">{{ 'field.target' | t }}</th>
              <th scope="col">{{ 'field.protocol' | t }}</th>
              <th scope="col">{{ 'field.mode' | t }}</th>
              <th>
                <span class="sr-only">{{ 'field.actions' | t }}</span>
              </th>
            </tr>
          </thead>
          <tbody>
            @for (e of edges(); track e.id) {
              <tr [class.selected]="store.selection().has(e.id)">
                <td>{{ e.source }}</td>
                <td>{{ e.target }}</td>
                <td>
                  <button
                    type="button"
                    class="btn quiet"
                    [attr.aria-pressed]="store.selection().has(e.id)"
                    [attr.aria-label]="e.protocol + ' ' + e.source + ' → ' + e.target"
                    (click)="store.select([e.id])"
                  >
                    {{ e.protocol | label }}
                  </button>
                </td>
                <td>{{ (e.async ? 'mode.async' : 'mode.sync') | t }}</td>
                <td>
                  <button
                    type="button"
                    class="btn quiet icon"
                    [attr.aria-label]="('action.delete' | t) + ' ' + e.source + ' → ' + e.target"
                    (click)="remove(e.id)"
                  >
                    <i class="pi pi-trash" aria-hidden="true"></i>
                  </button>
                </td>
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
      gap: 1rem;
      padding: 1rem;
      overflow: auto;
      align-content: start;
    }
    form {
      align-items: end;
      margin-bottom: 1rem;
    }
    .selected {
      background: var(--primary-soft);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ListView {
  protected readonly store = inject(EditorStore);
  private readonly notifier = inject(Notifier);
  private readonly i18n = inject(I18n);
  protected readonly protocols = PROTOCOLS;
  protected readonly source = signal('');
  protected readonly target = signal('');
  protected readonly protocol = signal<Protocol | ''>('');

  private readonly names = computed(
    () => new Map(this.store.model().components.map((c) => [c.id, c.name])),
  );
  protected readonly edges = computed(() =>
    this.store.model().connections.map((e) => ({
      ...e,
      source: this.names().get(e.sourceId)!,
      target: this.names().get(e.targetId)!,
    })),
  );
  protected readonly rows = computed(() =>
    this.store.model().components.map((c) => ({
      id: c.id,
      name: c.name,
      type: this.i18n.label(c.type),
      calls: this.edges()
        .filter((e) => e.sourceId === c.id)
        .map((e) => e.target)
        .join(', '),
      calledBy: this.edges()
        .filter((e) => e.targetId === c.id)
        .map((e) => e.source)
        .join(', '),
    })),
  );

  protected remove(id: string): void {
    this.store.select([id]);
    this.store.removeSelected();
  }

  protected connect(event: Event): void {
    event.preventDefault();
    const error = this.store.connect(this.source(), this.target(), this.protocol() || undefined);
    if (error) {
      this.notifier.failure(new Problem(422, error, error));
    }
  }
}
