import { computed, DestroyRef, inject, Injectable, signal } from '@angular/core';
import { Api } from '../../core/api/api';
import type {
  Architecture,
  ArchitectureModel,
  ComponentType,
  Protocol,
} from '../../core/api/models';
import { Problem } from '../../core/http/problem';
import * as ops from './graph-ops';

export type SaveState = 'saved' | 'pending' | 'saving' | 'error' | 'conflict';
const EMPTY: ArchitectureModel = { components: [], connections: [], groups: [] };
const HISTORY_LIMIT = 100;
const AUTOSAVE_MS = 900;
const COALESCE_MS = 1200;

/** State of the open drawing: model, selection, history and persistence. */
@Injectable()
export class EditorStore {
  private readonly api = inject(Api);
  private projectId = '';
  private revision = 0;
  private timer?: ReturnType<typeof setTimeout>;
  private lastKey = '';
  private lastChange = 0;
  private savedModel: ArchitectureModel = EMPTY;
  private clipboard: ops.Fragment | null = null;
  private pastes = 0;

  private readonly current = signal<ArchitectureModel>(EMPTY);
  private readonly past = signal<ArchitectureModel[]>([]);
  private readonly future = signal<ArchitectureModel[]>([]);
  private readonly selected = signal<ReadonlySet<string>>(new Set());

  readonly model = this.current.asReadonly();
  readonly selection = this.selected.asReadonly();
  readonly canUndo = computed(() => this.past().length > 0);
  readonly canRedo = computed(() => this.future().length > 0);
  readonly saveState = signal<SaveState>('saved');
  readonly problem = signal<Problem | null>(null);
  readonly hasClipboard = signal(false);

  readonly selectedComponents = computed(() =>
    this.model().components.filter((c) => this.selected().has(c.id)),
  );
  readonly selectedConnections = computed(() =>
    this.model().connections.filter((e) => this.selected().has(e.id)),
  );
  readonly selectedGroups = computed(() =>
    this.model().groups.filter((g) => this.selected().has(g.id)),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
  }

  open(architecture: Architecture): void {
    clearTimeout(this.timer);
    this.projectId = architecture.projectId;
    this.revision = architecture.revision;
    const { components, connections, groups } = architecture;
    this.savedModel = { components, connections, groups };
    this.current.set(this.savedModel);
    this.past.set([]);
    this.future.set([]);
    this.selected.set(new Set());
    this.saveState.set('saved');
    this.problem.set(null);
  }

  /** @param key consecutive changes with the same key (typing in one field) become a single history step */
  apply(change: (model: ArchitectureModel) => ArchitectureModel, key = ''): void {
    const before = this.current();
    const after = change(before);
    if (after === before) {
      return;
    }
    const now = Date.now();
    if (!key || key !== this.lastKey || now - this.lastChange > COALESCE_MS) {
      this.past.update((p) => [...p.slice(-HISTORY_LIMIT + 1), before]);
    }
    this.lastKey = key;
    this.lastChange = now;
    this.future.set([]);
    this.commit(after);
  }

  undo(): void {
    this.travel(this.past, this.future);
  }

  redo(): void {
    this.travel(this.future, this.past);
  }

  private travel(from: typeof this.past, to: typeof this.past): void {
    const target = from().at(-1);
    if (target) {
      from.update((s) => s.slice(0, -1));
      to.update((s) => [...s, this.current()]);
      this.lastKey = '';
      this.commit(target);
    }
  }

  private commit(model: ArchitectureModel): void {
    this.current.set(model);
    const alive = new Set(
      [...model.components, ...model.connections, ...model.groups].map((x) => x.id),
    );
    if ([...this.selected()].some((id) => !alive.has(id))) {
      this.selected.update((s) => new Set([...s].filter((id) => alive.has(id))));
    }
    if (this.saveState() !== 'conflict') {
      if (this.saveState() !== 'saving') {
        this.saveState.set('pending');
      }
      clearTimeout(this.timer);
      this.timer = setTimeout(() => this.save(), AUTOSAVE_MS);
    }
  }

  get dirty(): boolean {
    return this.current() !== this.savedModel;
  }

  save(): void {
    clearTimeout(this.timer);
    // A save already in progress starts another one when it ends, if there is something new.
    if (this.saveState() === 'saving' || this.saveState() === 'conflict' || !this.dirty) {
      return;
    }
    const model = this.current();
    this.saveState.set('saving');
    this.api.saveArchitecture(this.projectId, this.revision, model).subscribe({
      next: (saved) => {
        this.revision = saved.revision;
        this.savedModel = model;
        this.problem.set(null);
        this.saveState.set(this.dirty ? 'pending' : 'saved');
        this.save();
      },
      error: (error: unknown) => {
        const problem = Problem.from(error);
        this.problem.set(problem);
        this.saveState.set(problem.code === 'stale-revision' ? 'conflict' : 'error');
      },
    });
  }

  select(ids: Iterable<string>): void {
    this.selected.set(new Set(ids));
  }

  add(type: ComponentType, x: number, y: number): string {
    const component = ops.createComponent(
      type,
      Math.round(x),
      Math.round(y),
      this.current().components,
    );
    this.apply((m) => ({ ...m, components: [...m.components, component] }));
    this.select([component.id]);
    return component.id;
  }

  /** Returns the code of the broken rule, if any. */
  connect(sourceId: string, targetId: string, protocol?: Protocol): string | null {
    const result = ops.connect(this.current(), sourceId, targetId, protocol);
    if ('error' in result) {
      return result.error;
    }
    this.apply(() => result.model);
    this.select([result.id]);
    return null;
  }

  removeSelected(): void {
    if (this.selected().size) {
      this.apply((m) => ops.remove(m, this.selected()));
    }
  }

  copy(): void {
    const fragment = ops.extract(this.current(), this.selected());
    if (fragment.components.length) {
      this.clipboard = fragment;
      this.pastes = 0;
      this.hasClipboard.set(true);
    }
  }

  paste(): void {
    if (this.clipboard) {
      this.insert(this.clipboard, ++this.pastes * 40);
    }
  }

  duplicate(): void {
    const fragment = ops.extract(this.current(), this.selected());
    if (fragment.components.length) {
      this.insert(fragment, 40);
    }
  }

  private insert(fragment: ops.Fragment, offset: number): void {
    const result = ops.paste(this.current(), fragment, offset);
    this.apply(() => result.model);
    this.select(result.ids);
  }
}
