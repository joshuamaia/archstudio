import { TestBed } from '@angular/core/testing';
import { Observable, of, Subject, throwError } from 'rxjs';
import { architecture, edge, model, node } from '../../../testing/fixtures';
import { Api } from '../../core/api/api';
import type { Architecture, ArchitectureModel } from '../../core/api/models';
import { Problem } from '../../core/http/problem';
import { EditorStore } from './editor-store';
import { updateComponent } from './graph-ops';

describe('EditorStore', () => {
  const save =
    vi.fn<(id: string, revision: number, m: ArchitectureModel) => Observable<Architecture>>();
  let store: EditorStore;

  beforeEach(() => {
    vi.useFakeTimers();
    save.mockReset().mockImplementation((_, revision, m) => of(architecture(m, revision + 1)));
    TestBed.configureTestingModule({
      providers: [EditorStore, { provide: Api, useValue: { saveArchitecture: save } }],
    });
    store = TestBed.inject(EditorStore);
    store.open(architecture(model([node('a'), node('b', 300)], [edge('a', 'b')])));
  });
  afterEach(() => vi.useRealTimers());

  const rename = (name: string) => store.apply((m) => updateComponent(m, 'a', { name }), 'name:a');
  const nameOfA = () => store.model().components[0].name;

  it('undoes and redoes, and a new change clears what was undone', () => {
    store.select(['a']);
    store.removeSelected();
    expect(store.model().components).toHaveLength(1);
    expect(store.selection().size).toBe(0);
    store.undo();
    expect(store.model().components).toHaveLength(2);
    expect(store.model().connections).toHaveLength(1);
    store.redo();
    expect(store.model().components).toHaveLength(1);
    store.undo();
    rename('X');
    expect(store.canRedo()).toBe(false);
  });

  it('treats typing in one field as a single step', () => {
    for (const text of ['P', 'Pa', 'Pay']) {
      rename(text);
    }
    store.undo();
    expect(nameOfA()).toBe('Service a');
    expect(store.canUndo()).toBe(false);
  });

  it('starts another step after a pause', () => {
    rename('Pay');
    vi.advanceTimersByTime(2000);
    rename('Payments');
    store.undo();
    expect(nameOfA()).toBe('Pay');
  });

  it('saves once after a pause in the changes', () => {
    rename('P');
    vi.advanceTimersByTime(500);
    rename('Pa');
    expect(store.saveState()).toBe('pending');
    vi.advanceTimersByTime(899);
    expect(save).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1);
    expect(save).toHaveBeenCalledTimes(1);
    expect(store.saveState()).toBe('saved');
    expect(store.dirty).toBe(false);
  });

  it('saves again with the new revision when something changes during a save', () => {
    const response = new Subject<Architecture>();
    save.mockReturnValueOnce(response);
    rename('P');
    vi.advanceTimersByTime(900);
    rename('Pa');
    vi.advanceTimersByTime(900);
    expect(save).toHaveBeenCalledTimes(1);
    response.next(architecture(store.model(), 2));
    expect(save).toHaveBeenCalledTimes(2);
    expect(save.mock.lastCall![1]).toBe(2);
    expect(save.mock.lastCall![2].components[0].name).toBe('Pa');
    expect(store.saveState()).toBe('saved');
  });

  it('stops saving after a conflict', () => {
    save.mockReturnValueOnce(throwError(() => new Problem(409, 'stale-revision', 'changed')));
    rename('P');
    vi.advanceTimersByTime(900);
    expect(store.saveState()).toBe('conflict');
    rename('Pa');
    vi.advanceTimersByTime(5000);
    expect(save).toHaveBeenCalledTimes(1);
  });

  it('keeps the change and allows a retry when the server fails', () => {
    save.mockReturnValueOnce(throwError(() => new Problem(0, 'offline', 'down')));
    rename('P');
    vi.advanceTimersByTime(900);
    expect(store.saveState()).toBe('error');
    expect(nameOfA()).toBe('P');
    store.save();
    expect(store.saveState()).toBe('saved');
  });

  it('copies, pastes several times and duplicates', () => {
    store.select(['a', 'b']);
    store.copy();
    store.paste();
    store.paste();
    expect(store.model().components.map((c) => c.x)).toEqual([0, 300, 40, 340, 80, 380]);
    expect(store.model().connections).toHaveLength(3);
    expect(store.selectedComponents().map((c) => c.x)).toEqual([80, 380]);
    store.select(['a']);
    store.duplicate();
    expect(store.model().components).toHaveLength(7);
  });

  it('reports the rule broken by a connection and does not change the model', () => {
    const before = store.model();
    expect(store.connect('a', 'a')).toBe('self-connection');
    expect(store.connect('a', 'b', 'REST')).toBe('duplicate-connection');
    expect(store.model()).toBe(before);
  });
});
