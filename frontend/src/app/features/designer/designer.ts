import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import {
  FCanvasComponent,
  FCreateConnectionEvent,
  FCreateNodeEvent,
  FFlowComponent,
  FFlowModule,
  FMoveNodesEvent,
  FSelectionChangeEvent,
  FZoomDirective,
} from '@foblex/flow';
import type { MenuItem } from 'primeng/api';
import { ContextMenu } from 'primeng/contextmenu';
import { Menu } from 'primeng/menu';
import { Api } from '../../core/api/api';
import type {
  Architecture,
  Catalog,
  ComponentGroup,
  ComponentNode,
  ComponentType,
} from '../../core/api/models';
import { Problem } from '../../core/http/problem';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { Notifier } from '../../core/notifier';
import { NODE_HEIGHT, NODE_WIDTH } from '../../shared/diagram/geometry';
import { Loadable } from '../../shared/loadable';
import { Resizer } from '../../shared/ui/resizer';
import { StatusView } from '../../shared/ui/ui';
import { ComponentPalette } from './component-palette';
import { EditorStore, SaveState } from './editor-store';
import * as ops from './graph-ops';
import { ListView } from './list-view';
import { PropertyPanel } from './property-panel';
import { HasUnsavedChanges } from './unsaved-changes';

const STEP: Record<string, [number, number]> = {
  ArrowLeft: [-1, 0],
  ArrowRight: [1, 0],
  ArrowUp: [0, -1],
  ArrowDown: [0, 1],
};

@Component({
  selector: 'app-designer',
  imports: [
    FFlowModule,
    TranslatePipe,
    LabelPipe,
    Menu,
    ContextMenu,
    StatusView,
    Resizer,
    ComponentPalette,
    PropertyPanel,
    ListView,
  ],
  providers: [EditorStore],
  templateUrl: './designer.html',
  styleUrl: './designer.scss',
  host: {
    '(document:keydown)': 'shortcut($event)',
    '(window:beforeunload)': 'beforeUnload($event)',
  },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DesignerPage implements HasUnsavedChanges {
  readonly projectId = input.required<string>();

  protected readonly store = inject(EditorStore);
  protected readonly notifier = inject(Notifier);
  private readonly api = inject(Api);
  private readonly i18n = inject(I18n);
  private readonly element = inject<ElementRef<HTMLElement>>(ElementRef);

  private readonly flow = viewChild(FFlowComponent);
  private readonly canvas = viewChild(FCanvasComponent);
  protected readonly zoom = viewChild(FZoomDirective);
  private readonly canvasHost = viewChild<ElementRef<HTMLElement>>('canvasHost');
  private readonly contextMenu = viewChild.required<ContextMenu>('contextMenu');

  protected readonly architecture = new Loadable<Architecture>();
  protected readonly catalog = new Loadable<Catalog>();
  protected readonly snap = signal(true);
  protected readonly listView = signal(false);
  protected readonly layingOut = signal(false);
  protected readonly leftWidth = signal(212);
  protected readonly rightWidth = signal(276);
  protected readonly highlightMode = signal<'' | 'dependencies' | 'critical'>('');
  protected readonly columns = computed(
    () => `${this.leftWidth()}px auto minmax(0, 1fr) auto ${this.rightWidth()}px`,
  );

  protected readonly saveIcon: Record<SaveState, string> = {
    saved: 'pi-check',
    pending: 'pi-pencil',
    saving: 'pi-sync',
    error: 'pi-exclamation-triangle',
    conflict: 'pi-exclamation-triangle',
  };
  protected readonly saveLabel = computed<TextKey>(() => `save.${this.store.saveState()}`);

  private readonly types = computed(
    () => new Map(this.catalog.data()?.components.map((t) => [t.type, t])),
  );
  protected readonly nodes = computed(() =>
    this.store.model().components.map((c) => {
      const type = this.types().get(c.type);
      const replicas =
        typeof c.properties['replicas'] === 'number' && c.properties['replicas'] > 1
          ? ` ×${c.properties['replicas']}`
          : '';
      return {
        id: c.id,
        type: c.type,
        name: c.name,
        groupId: c.groupId,
        position: this.position(c),
        icon: `pi-${(type?.icon ?? 'box').replace('pi-', '')}`,
        detail: (type?.name ?? this.i18n.label(c.type)) + replicas,
        tone: `var(--cat-${c.category.toLowerCase()})`,
      };
    }),
  );
  protected readonly edges = computed(() =>
    this.store
      .model()
      .connections.map((e) => ({ ...e, text: e.label || this.i18n.label(e.protocol) })),
  );

  private readonly highlight = computed(() => {
    switch (this.highlightMode()) {
      case 'dependencies':
        return this.store.selectedComponents().length
          ? ops.dependencies(
              this.store.model(),
              this.store.selectedComponents().map((c) => c.id),
            )
          : null;
      case 'critical':
        return ops.criticalPath(this.store.model());
      default:
        return null;
    }
  });

  constructor() {
    effect(() => {
      const id = this.projectId();
      untracked(() => {
        this.catalog.load(this.api.catalog());
        this.architecture.load(this.api.architecture(id), (a) => this.store.open(a));
      });
    });
    // The library keeps its own selection. It follows the store after changes made elsewhere (keyboard, paste, list).
    effect(() => {
      const selection = this.store.selection();
      this.nodes();
      const flow = this.flow();
      if (flow) {
        untracked(() => requestAnimationFrame(() => this.syncSelection(flow, selection)));
      }
    });
  }

  private syncSelection(flow: FFlowComponent, selection: ReadonlySet<string>): void {
    if (this.flow() !== flow || this.store.selection() !== selection) {
      return;
    }
    const shown = flow.getSelection();
    const ids = [...shown.fNodeIds, ...shown.fGroupIds, ...shown.fConnectionIds];
    if (ids.length === selection.size && ids.every((id) => selection.has(id))) {
      return;
    }
    const edges = new Set(this.store.model().connections.map((e) => e.id));
    flow.select(
      [...selection].filter((id) => !edges.has(id)),
      [...selection].filter((id) => edges.has(id)),
      false,
    );
  }

  protected position(item: Pick<ComponentNode, 'x' | 'y'>): { x: number; y: number } {
    return { x: item.x, y: item.y };
  }
  protected size(group: ComponentGroup): { width: number; height: number } {
    return { width: group.width, height: group.height };
  }
  protected lit(id: string): boolean {
    const h = this.highlight();
    return !!h && (h.nodes.has(id) || h.edges.has(id));
  }
  protected faded(id: string): boolean {
    return !!this.highlight() && !this.lit(id);
  }

  protected rendered(): void {
    if (this.store.model().components.length) {
      this.fit(false);
    }
  }
  protected fit(animated = true): void {
    this.canvas()?.fitToScreen({ x: 28, y: 28 }, animated, true, 1);
  }

  protected dropped(event: FCreateNodeEvent<string>): void {
    const type = this.types().get(event.data);
    if (type) {
      const rect = event.externalItemRect;
      this.place(type, rect.x, rect.y);
    }
  }
  protected addAtCentre(type: ComponentType): void {
    const host = this.canvasHost()?.nativeElement.getBoundingClientRect();
    const flow = this.flow();
    if (!host || !flow) {
      const last = this.store.model().components.at(-1);
      this.place(type, (last?.x ?? 0) + (last ? 240 : 40), last?.y ?? 40);
      return;
    }
    const p = flow.getPositionInFlow({ x: host.x + host.width / 2, y: host.y + host.height / 2 });
    // Goes down until it finds a free spot.
    const x = p.x - NODE_WIDTH / 2;
    let y = p.y - NODE_HEIGHT / 2;
    while (
      this.store
        .model()
        .components.some((c) => Math.abs(c.x - x) < NODE_WIDTH && Math.abs(c.y - y) < NODE_HEIGHT)
    ) {
      y += NODE_HEIGHT + 36;
    }
    this.place(type, x, y);
  }
  private place(type: ComponentType, x: number, y: number): void {
    const grid = (v: number) => (this.snap() ? Math.round(v / 20) * 20 : v);
    this.store.add(type, grid(x), grid(y));
  }

  protected connected(event: FCreateConnectionEvent): void {
    if (event.targetId) {
      const error = this.store.connect(
        event.sourceId.replace('out-', ''),
        event.targetId.replace('in-', ''),
      );
      if (error) {
        this.notifier.failure(new Problem(422, error, error));
      }
    }
  }
  protected moved(event: FMoveNodesEvent): void {
    const positions = new Map(event.nodes.map((n) => [n.id, n.position]));
    this.store.apply((m) => ops.fitGroups(ops.move(m, positions)));
  }
  protected selectionChanged(event: FSelectionChangeEvent): void {
    this.store.select([...event.nodeIds, ...event.groupIds, ...event.connectionIds]);
  }
  protected selectFromKeyboard(id: string, event: Event): void {
    event.preventDefault();
    const add = event instanceof KeyboardEvent && (event.ctrlKey || event.shiftKey);
    this.store.select(add ? [...this.store.selection(), id] : [id]);
  }

  protected toggleHighlight(mode: 'dependencies' | 'critical'): void {
    this.highlightMode.update((m) => (m === mode ? '' : mode));
  }
  protected toggleGroup(): void {
    if (this.store.selectedGroups().length) {
      this.store.apply((m) => ops.ungroup(m, this.store.selection()));
    } else {
      this.store.apply((m) =>
        ops.group(m, this.store.selection(), this.i18n.t('designer.newGroup')),
      );
    }
  }

  protected autoLayout(): void {
    this.layingOut.set(true);
    const worker = new Worker(new URL('./layout.worker', import.meta.url), { type: 'module' });
    const finish = () => {
      worker.terminate();
      this.layingOut.set(false);
    };
    worker.onmessage = ({ data }: MessageEvent<[string, { x: number; y: number }][]>) => {
      finish();
      this.store.apply((m) => ops.fitGroups(ops.move(m, new Map(data))));
      requestAnimationFrame(() => this.fit());
    };
    worker.onerror = (error) => {
      finish();
      this.notifier.failure(new Error(error.message));
    };
    worker.postMessage({
      components: this.store.model().components,
      connections: this.store.model().connections,
    });
  }

  protected readonly alignItems = computed<MenuItem[]>(() => {
    const item = (label: TextKey, run: () => void, disabled = false): MenuItem => ({
      label: this.i18n.t(label),
      command: run,
      disabled,
    });
    const align = (how: ops.Alignment) => () =>
      this.store.apply((m) => ops.align(m, this.store.selection(), how));
    const distribute = (axis: 'x' | 'y') => () =>
      this.store.apply((m) => ops.distribute(m, this.store.selection(), axis));
    const few = this.store.selectedComponents().length < 3;
    return [
      item('align.left', align('left')),
      item('align.center', align('center')),
      item('align.right', align('right')),
      item('align.top', align('top')),
      item('align.middle', align('middle')),
      item('align.bottom', align('bottom')),
      { separator: true },
      item('align.horizontal', distribute('x'), few),
      item('align.vertical', distribute('y'), few),
    ];
  });

  protected readonly contextItems = computed<MenuItem[]>(() => {
    const some = this.store.selection().size > 0;
    const nodes = this.store.selectedComponents().length > 0;
    const item = (label: TextKey, icon: string, run: () => void, disabled: boolean): MenuItem => ({
      label: this.i18n.t(label),
      icon: `pi ${icon}`,
      command: run,
      disabled,
    });
    return [
      item('action.copy', 'pi-copy', () => this.store.copy(), !nodes),
      item('action.paste', 'pi-clipboard', () => this.store.paste(), !this.store.hasClipboard()),
      item('action.duplicate', 'pi-clone', () => this.store.duplicate(), !nodes),
      item('designer.group', 'pi-objects-column', () => this.toggleGroup(), !nodes),
      item(
        'designer.dependencies',
        'pi-directions',
        () => this.toggleHighlight('dependencies'),
        !nodes,
      ),
      { separator: true },
      item('action.delete', 'pi-trash', () => this.store.removeSelected(), !some),
    ];
  });

  protected openMenu(event: MouseEvent): void {
    event.preventDefault();
    const node = (event.target as HTMLElement).closest<HTMLElement>('[data-id]');
    const id = node?.dataset['id'];
    if (id && !this.store.selection().has(id)) {
      this.store.select([id]);
    }
    this.contextMenu().show(event);
  }

  protected shortcut(event: KeyboardEvent): void {
    const target = event.target as HTMLElement;
    // Text fields and open dialogs keep their native shortcuts.
    if (
      target.closest(
        'input, textarea, select, [contenteditable], [role="dialog"], [role="menu"], app-resizer',
      ) ||
      !this.architecture.data()
    ) {
      return;
    }
    const control = event.ctrlKey || event.metaKey;
    const key = event.key.length === 1 ? event.key.toLowerCase() : event.key;
    const actions: Record<string, () => void> = control
      ? {
          z: () => (event.shiftKey ? this.store.redo() : this.store.undo()),
          y: () => this.store.redo(),
          c: () => this.store.copy(),
          v: () => this.store.paste(),
          d: () => this.store.duplicate(),
          g: () => this.toggleGroup(),
          s: () => this.store.save(),
          a: () => this.store.select(this.store.model().components.map((c) => c.id)),
        }
      : {
          Delete: () => this.store.removeSelected(),
          Backspace: () => this.store.removeSelected(),
          Escape: () => {
            this.store.select([]);
            this.highlightMode.set('');
          },
        };
    if (control && key === 'c' && getSelection()?.toString()) {
      return;
    }
    const step = STEP[event.key];
    if (step && !control && this.store.selectedComponents().length) {
      actions[event.key] = () => this.nudge(step, event.shiftKey ? 100 : 20);
    }
    if (actions[key]) {
      event.preventDefault();
      actions[key]();
    }
  }

  private nudge([dx, dy]: [number, number], distance: number): void {
    const positions = new Map(
      this.store
        .selectedComponents()
        .map((c) => [c.id, { x: c.x + dx * distance, y: c.y + dy * distance }]),
    );
    this.store.apply((m) => ops.fitGroups(ops.move(m, positions)), 'nudge');
  }

  protected async fullscreen(): Promise<void> {
    if (document.fullscreenElement) {
      await document.exitFullscreen();
    } else {
      await this.element.nativeElement.requestFullscreen();
    }
  }

  protected reload(): void {
    this.architecture.load(this.api.architecture(this.projectId()), (a) => this.store.open(a));
  }

  /** Waits for the pending automatic save, and asks before losing something that could not be saved. */
  async canLeave(): Promise<boolean> {
    this.store.save();
    for (let i = 0; i < 40 && this.store.saveState() === 'saving'; i++) {
      await new Promise((resolve) => setTimeout(resolve, 100));
    }
    return !this.store.dirty || confirm(this.i18n.t('designer.leave'));
  }

  protected beforeUnload(event: BeforeUnloadEvent): void {
    if (this.store.dirty) {
      this.store.save();
      event.preventDefault();
    }
  }
}
