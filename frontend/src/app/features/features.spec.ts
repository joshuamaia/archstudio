import { ComponentRef, Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService, ConfirmationService } from 'primeng/api';
import { of } from 'rxjs';
import { architecture, edge, model, node } from '../../testing/fixtures';
import { Api } from '../core/api/api';
import type { Frame, Project, PropertyDefinition } from '../core/api/models';
import { I18n } from '../core/i18n/i18n';
import { Diagram } from '../shared/diagram/diagram';
import { fileName } from '../shared/files';
import { renderMarkdown } from './advisor/markdown';
import { EditorStore } from './designer/editor-store';
import { ListView } from './designer/list-view';
import { PropertyFields } from './designer/property-fields';
import { ProjectForm } from './projects/project-form';
import { SimulationPlayer } from './simulation/player';

async function render<T>(
  type: Type<T>,
  inputs: Record<string, unknown> = {},
): Promise<{ fixture: ComponentFixture<T>; host: HTMLElement; ref: ComponentRef<T> }> {
  await TestBed.inject(I18n).use('en-US');
  const fixture = TestBed.createComponent(type);
  Object.entries(inputs).forEach(([key, value]) => fixture.componentRef.setInput(key, value));
  await fixture.whenStable();
  return { fixture, host: fixture.nativeElement, ref: fixture.componentRef };
}
function type(field: HTMLInputElement | HTMLTextAreaElement, value: string): void {
  field.value = value;
  field.dispatchEvent(new Event('input'));
}

describe('Markdown of the advisor', () => {
  it('keeps formatting and removes everything active', () => {
    const html = renderMarkdown(
      '**ok** <img src=x onerror=alert(1)> <script>alert(1)</script> [link](javascript:alert(1)) <a href="https://x.io" style="x">y</a>\n\n| a |\n|---|\n| b |',
    );
    expect(html).toContain('<strong>ok</strong>');
    expect(html).toContain('<table>');
    expect(html).not.toMatch(/<img|<script|<a|onerror|href|style|javascript/);
  });
});

describe('Project form', () => {
  it('does not submit blank names and explains why', async () => {
    const { fixture, host, ref } = await render(ProjectForm);
    const saved = vi.fn();
    ref.instance.saved.subscribe(saved);
    type(host.querySelector('[formcontrolname=name]')!, '   ');
    host.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(saved).not.toHaveBeenCalled();
    expect(host.querySelectorAll('[role=alert]').length).toBe(2);
  });
  it('sends clean values and starts from a template', async () => {
    const { host, ref } = await render(ProjectForm, { template: 'cqrs' });
    const saved = vi.fn();
    ref.instance.saved.subscribe(saved);
    type(host.querySelector('[formcontrolname=name]')!, ' Shop ');
    type(host.querySelector('[formcontrolname=category]')!, 'Retail');
    type(host.querySelector('[formcontrolname=tags]')!, 'a, b,, a');
    host.querySelector('form')!.dispatchEvent(new Event('submit'));
    expect(saved).toHaveBeenCalledWith(
      expect.objectContaining({ name: 'Shop', tags: ['a', 'b'], templateId: 'cqrs' }),
    );
  });
  it('edits an existing project with its revision', async () => {
    const project = {
      id: '1',
      name: 'Shop',
      description: '',
      category: 'Retail',
      tags: ['x'],
      requirements: '',
      status: 'ACTIVE',
      revision: 7,
    } as unknown as Project;
    const { host, ref } = await render(ProjectForm, { project });
    const saved = vi.fn();
    ref.instance.saved.subscribe(saved);
    host.querySelector('form')!.dispatchEvent(new Event('submit'));
    expect(saved).toHaveBeenCalledWith(
      expect.objectContaining({ status: 'ACTIVE', revision: 7, tags: ['x'] }),
    );
    expect(saved.mock.lastCall![0]).not.toHaveProperty('templateId');
  });
});

describe('Property fields', () => {
  const definitions: PropertyDefinition[] = [
    {
      key: 'replicas',
      group: 'capacity',
      kind: 'INTEGER',
      unit: null,
      min: 1,
      max: 1000,
      options: [],
    },
    {
      key: 'healthCheck',
      group: 'resilience',
      kind: 'BOOLEAN',
      unit: null,
      min: null,
      max: null,
      options: [],
    },
    {
      key: 'technology',
      group: 'general',
      kind: 'TEXT',
      unit: null,
      min: null,
      max: null,
      options: [],
    },
  ];
  it('emits typed values and never recreates the field being edited', async () => {
    const { fixture, host, ref } = await render(PropertyFields, { definitions, values: {} });
    const changes: unknown[] = [];
    ref.instance.changed.subscribe((c) => changes.push(c));
    const field = host.querySelector<HTMLInputElement>('[data-property=technology]')!;
    type(field, 'Java');
    ref.setInput('values', { technology: 'Java' });
    await fixture.whenStable();
    expect(host.querySelector('[data-property=technology]')).toBe(field);
    type(host.querySelector('[data-property=replicas]')!, '3');
    type(host.querySelector('[data-property=replicas]')!, '');
    const flag = host.querySelector<HTMLSelectElement>('[data-property=healthCheck]')!;
    flag.value = 'false';
    flag.dispatchEvent(new Event('change'));
    expect(changes).toEqual([
      { key: 'technology', value: 'Java' },
      { key: 'replicas', value: 3 },
      { key: 'replicas', value: undefined },
      { key: 'healthCheck', value: false },
    ]);
  });
  it('does not send numbers out of range', async () => {
    const { host, ref } = await render(PropertyFields, { definitions, values: {} });
    const changed = vi.fn();
    ref.instance.changed.subscribe(changed);
    type(host.querySelector('[data-property=replicas]')!, '5000');
    expect(changed).not.toHaveBeenCalled();
  });
});

describe('List view', () => {
  it('connects components without a mouse and explains invalid connections', async () => {
    TestBed.configureTestingModule({
      providers: [
        EditorStore,
        MessageService,
        ConfirmationService,
        { provide: Api, useValue: { saveArchitecture: () => of() } },
      ],
    });
    const store = TestBed.inject(EditorStore);
    store.open(architecture(model([node('a'), node('b'), node('r', 0, 0, {}, 'DATA', 'REDIS')])));
    const { fixture, host } = await render(ListView);
    const messages = vi.spyOn(TestBed.inject(MessageService), 'add');
    const choose = (index: number, value: string) => {
      const select = host.querySelectorAll('select')[index];
      select.value = value;
      select.dispatchEvent(new Event('change'));
    };
    choose(0, 'a');
    choose(1, 'b');
    host.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(store.model().connections).toHaveLength(1);
    expect(host.textContent).toContain('Service b');
    choose(1, 'r');
    choose(2, 'JDBC');
    host.querySelector('form')!.dispatchEvent(new Event('submit'));
    expect(store.model().connections).toHaveLength(1);
    expect(messages).toHaveBeenCalledWith(
      expect.objectContaining({ detail: 'JDBC only connects to relational databases.' }),
    );
  });
});

describe('Diagram', () => {
  it('draws every element and identifies states by more than colour', async () => {
    const m = model([node('a'), node('b', 400)], [edge('a', 'b')]);
    const { host } = await render(Diagram, {
      model: m,
      marks: { b: { tone: 'bad', glyph: '×', text: 'Unavailable' } },
      edgeMarks: { 'a-b': 'bad' },
      label: 'State',
    });
    expect(host.querySelectorAll('g.node')).toHaveLength(2);
    expect(host.querySelector('path.edge')!.classList).toContain('bad');
    expect(host.querySelector('g.node.bad')!.textContent).toContain('Unavailable');
    expect(host.querySelector('g.node.bad .glyph')!.textContent).toBe('×');
    expect(host.querySelector('svg')!.getAttribute('aria-label')).toBe('State');
  });
});

describe('Simulation player', () => {
  const frames = Array.from({ length: 11 }, (_, i) => ({ second: i }) as Frame);
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('plays, pauses, changes speed and restarts', () => {
    TestBed.configureTestingModule({ providers: [SimulationPlayer] });
    const player = TestBed.inject(SimulationPlayer);
    player.reset(10);
    player.frames.set(frames);
    player.events.set([
      { sequence: 1, second: 2 },
      { sequence: 2, second: 8 },
    ] as never);
    player.speed.set(10);
    player.play();
    vi.advanceTimersByTime(500);
    expect(player.second()).toBeCloseTo(5);
    expect(player.frame().second).toBe(5);
    expect(player.visibleEvents()).toHaveLength(1);
    player.pause();
    vi.advanceTimersByTime(1000);
    expect(player.second()).toBeCloseTo(5);
    player.play();
    vi.advanceTimersByTime(1000);
    expect(player.second()).toBe(10);
    expect(player.playing()).toBe(false);
    player.restart();
    expect(player.second()).toBe(0);
    player.pause();
  });
  it('waits for frames that were not received yet and finds the nearest sampled one', () => {
    TestBed.configureTestingModule({ providers: [SimulationPlayer] });
    const player = TestBed.inject(SimulationPlayer);
    player.reset(100);
    player.frames.set([{ second: 0 }, { second: 4 }, { second: 8 }] as Frame[]);
    player.speed.set(30);
    player.play();
    vi.advanceTimersByTime(2000);
    expect(player.second()).toBe(8);
    expect(player.playing()).toBe(true);
    player.pause();
    player.second.set(7);
    expect(player.frame().second).toBe(4);
  });
});

describe('File names', () => {
  it('are safe on every system', () => {
    expect(fileName('Loja São João: v2/final', 'json')).toBe('loja-sao-joao-v2-final.json');
    expect(fileName('…', 'svg')).toBe('architecture.svg');
  });
});
