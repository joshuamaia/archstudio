import { Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { ConfirmationService, MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { architecture, edge, model, node } from '../../testing/fixtures';
import { Api } from '../core/api/api';
import type { Decision, Frame, MatrixRow, ReviewTrigger } from '../core/api/models';
import { I18n } from '../core/i18n/i18n';
import { Diagram } from '../shared/diagram/diagram';
import { isComplete, newTrigger, TriggerEditor } from './decisions/trigger-editor';
import { LinkEditor } from './decisions/link-editor';
import { csvCell, MatrixView } from './governance/matrix-view';
import { describeRule, describeTrigger, GovernanceStore } from './governance/store';
import { TraceView } from './governance/trace-view';
import { FailureView } from './resilience/failure-view';
import { levelOf, LevelStrip } from './resilience/levels';
import { Studio } from './resilience/studio';
import { locations, newFault, targetOf } from './simulation/fault-list';
import { SimulationPlayer } from './simulation/player';
import { SimulationRun } from './simulation/run';

const shop = model(
  [
    node('gateway', 0, 0, {}, 'INFRASTRUCTURE', 'API_GATEWAY'),
    node('orders', 300, 0, { zone: 'b, a' }),
    node('db', 600, 0, { zone: 'a' }, 'DATA', 'POSTGRESQL'),
  ],
  [edge('gateway', 'orders'), edge('orders', 'db', 'JDBC')],
);
const names = (id: string) => `Service ${id}`;

async function render<T>(type: Type<T>, inputs: Record<string, unknown> = {}) {
  await TestBed.inject(I18n).use('en-US');
  const fixture: ComponentFixture<T> = TestBed.createComponent(type);
  Object.entries(inputs).forEach(([key, value]) => fixture.componentRef.setInput(key, value));
  await fixture.whenStable();
  return { fixture, host: fixture.nativeElement as HTMLElement };
}
const click = (host: HTMLElement, text: string) =>
  [...host.querySelectorAll('button')].find((b) => b.textContent!.includes(text))!.click();
function choose(select: HTMLSelectElement, value: string): void {
  select.value = value;
  select.dispatchEvent(new Event('change'));
}

describe('Failure events', () => {
  it('point at something that exists in the diagram', () => {
    expect(targetOf('CONNECTION_TIMEOUT')).toBe('CONNECTION');
    expect(newFault('CONNECTION_TIMEOUT', shop).connectionId).toBe('gateway-orders');
    expect(newFault('COMPONENT_DOWN', shop).componentId).toBe('gateway');
    expect(newFault('ZONE_DOWN', shop)).toMatchObject({ location: 'a', componentId: null });
    expect(newFault('REGION_DOWN', shop).location).toBeNull();
    expect(newFault('TRAFFIC_SPIKE', shop)).toMatchObject({ componentId: null, magnitude: 5 });
  });
  it('never choose what the server does not simulate', () => {
    const m = model(
      [node('logs', 0, 0, {}, 'OBSERVABILITY', 'LOG_AGGREGATOR'), node('a'), node('b')],
      [edge('a', 'logs'), edge('a', 'b')],
    );
    expect(newFault('COMPONENT_DOWN', m).componentId).toBe('a');
    expect(newFault('CONNECTION_TIMEOUT', m).connectionId).toBe('a-b');
  });
  it('separates components placed in several zones', () => {
    expect(locations(shop, 'zone')).toEqual(['a', 'b']);
  });
});

describe('Step by step', () => {
  it('moves by whole seconds and stays inside what was received', () => {
    TestBed.configureTestingModule({ providers: [SimulationPlayer] });
    const player = TestBed.inject(SimulationPlayer);
    player.reset(10);
    player.frames.set(Array.from({ length: 4 }, (_, i) => ({ second: i }) as Frame));
    player.second.set(1.6);
    player.step(1);
    expect(player.second()).toBe(2);
    player.step(5);
    expect(player.second()).toBe(3);
    player.step(-9);
    expect(player.second()).toBe(0);
  });
});

describe('Levels', () => {
  const nodeAt = (state: string, level?: string) => ({ state, level }) as never;
  it('fall back to the state of simulations stored before the levels', () => {
    expect(levelOf(nodeAt('OVERLOADED'))).toBe('HIGH_RISK');
    expect(levelOf(nodeAt('HEALTHY', 'UNDETERMINED'))).toBe('UNDETERMINED');
  });
  it('list only what was reached, in the order of arrival', async () => {
    const frame = (second: number, db: string, orders: string) =>
      ({
        second,
        nodes: {
          gateway: nodeAt('HEALTHY', 'OPERATIONAL'),
          orders: nodeAt('HEALTHY', orders),
          db: nodeAt('HEALTHY', db),
        },
      }) as unknown as Frame;
    const { host } = await render(LevelStrip, {
      frames: [
        frame(0, 'OPERATIONAL', 'OPERATIONAL'),
        frame(1, 'UNAVAILABLE', 'OPERATIONAL'),
        frame(2, 'UNAVAILABLE', 'HIGH_RISK'),
      ],
      duration: 3,
      second: 0,
      names,
    });
    expect([...host.querySelectorAll('.name')].map((n) => n.textContent)).toEqual([
      'Service db',
      'Service orders',
    ]);
    expect(host.querySelector('svg')!.getAttribute('aria-label')).toContain('1–2 s: Unavailable');
  });
});

describe('Diagram selection', () => {
  it('answers to the mouse and to the keyboard', async () => {
    const { fixture, host } = await render(Diagram, {
      model: shop,
      label: 'x',
      selectable: true,
      selection: ['db'],
    });
    const picked: string[] = [];
    fixture.componentInstance.picked.subscribe((id) => picked.push(id));
    const orders = host.querySelector<SVGGElement>('[data-node=orders]')!;
    orders.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    orders.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    expect(picked).toEqual(['orders', 'orders']);
    expect(orders.getAttribute('tabindex')).toBe('0');
    expect(host.querySelector('[data-node=db]')!.getAttribute('aria-pressed')).toBe('true');
  });
});

describe('Failure view', () => {
  async function open() {
    const start = vi.fn(() => of());
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        Studio,
        SimulationRun,
        SimulationPlayer,
        MessageService,
        ConfirmationService,
        {
          provide: Api,
          useValue: { startSimulation: start, aiStatus: () => of({ availability: 'DISABLED' }) },
        },
      ],
    });
    const studio = TestBed.inject(Studio);
    studio.projectId.set('p1');
    studio.architecture.data.set(architecture(shop));
    studio.history.data.set([]);
    return { studio, ...(await render(FailureView)) };
  }

  it('starts with the most common failure and disables what the diagram does not have', async () => {
    const { studio, host } = await open();
    expect(studio.config().faults).toMatchObject([{ type: 'COMPONENT_DOWN', componentId: 'db' }]);
    const button = (text: string) =>
      [...host.querySelectorAll('button')].find((b) => b.textContent!.trim() === text)!;
    const i18n = TestBed.inject(I18n);
    expect(button(i18n.t('resilience.preset.broker')).disabled).toBe(true);
    expect(button(i18n.t('resilience.preset.region')).disabled).toBe(true);
    expect(button(i18n.t('resilience.preset.gateway')).disabled).toBe(false);
  });
  it('chooses targets on the diagram, one or several', async () => {
    const { studio, host, fixture } = await open();
    const pick = async (id: string) => {
      host
        .querySelector(`[data-node=${id}]`)!
        .dispatchEvent(new MouseEvent('click', { bubbles: true }));
      await fixture.whenStable();
    };
    const targets = () => studio.config().faults.map((f) => f.componentId);
    await pick('orders');
    expect(targets()).toEqual(['orders']);
    click(host, TestBed.inject(I18n).t('resilience.preset.multiple'));
    await fixture.whenStable();
    await pick('orders');
    await pick('db');
    expect(targets()).toEqual(['gateway', 'orders', 'db']);
    await pick('gateway');
    expect(targets()).toEqual(['orders', 'db']);
  });
});

describe('Triggers', () => {
  it('only accept conditions that the server can evaluate', () => {
    const t = (change: Partial<ReviewTrigger>) => ({ ...newTrigger(change.type!), ...change });
    expect(isComplete(t({ type: 'INSTANCES' }))).toBe(true);
    expect(isComplete(t({ type: 'INSTANCES', value: 'many' }))).toBe(false);
    expect(isComplete(t({ type: 'PROPERTY', value: 'x', operator: 'GT' }))).toBe(false);
    expect(isComplete(t({ type: 'PROPERTY', value: 'x', operator: 'NEQ' }))).toBe(true);
    expect(isComplete(t({ type: 'REVIEW_DATE' }))).toBe(false);
    expect(isComplete(t({ type: 'SIMULATION' }))).toBe(false);
    expect(isComplete(t({ type: 'SIMULATION', targetId: 'orders' }))).toBe(true);
    expect(isComplete(t({ type: 'COMPONENT_REMOVED' }))).toBe(true);
  });
  it('are described as sentences', async () => {
    const i18n = TestBed.inject(I18n);
    await i18n.use('en-US');
    const text = describeTrigger(
      i18n,
      { ...newTrigger('INSTANCES'), targetId: 'orders' },
      names,
    ).toLowerCase();
    expect(text).toContain('greater than 1 — service orders');
    expect(describeRule(i18n, '≤ 60')).toMatch(/60$/);
    expect(describeRule(i18n, 'latencyMs > 5')).toBe('Latency greater than 5');
    expect(describeRule(i18n, 'provider=cloud, replicas=3')).toBe('Provider: cloud, Instances: 3');
    expect(describeRule(i18n, 'ERP → Tax engine (REST)')).toBe('ERP → Tax engine (REST)');
    expect(describeRule(i18n, null)).toBe('—');
  });
  it('drop the fields of the previous type when it changes', async () => {
    const { fixture, host } = await render(TriggerEditor, {
      triggers: [{ ...newTrigger('INSTANCES'), id: '1', note: 'keep' }],
      model: shop,
      catalog: { components: [], properties: [] },
    });
    choose(host.querySelector('select')!, 'SIMULATION');
    await fixture.whenStable();
    expect(fixture.componentInstance.triggers()[0]).toMatchObject({
      id: '1',
      note: 'keep',
      operator: null,
      value: 'DEGRADED',
      strict: true,
    });
    expect(host.querySelector('.invalid')).not.toBeNull();
  });
});

describe('Links', () => {
  it('use identifiers for elements and names for concepts', async () => {
    const { fixture, host } = await render(LinkEditor, {
      links: [],
      architecture: architecture(shop),
      versions: [],
    });
    host.querySelector<HTMLButtonElement>('button')!.click();
    await fixture.whenStable();
    expect(fixture.componentInstance.links()).toEqual([
      { type: 'TECHNOLOGY', targetId: null, value: null },
    ]);
    const type = host.querySelector('select')!;
    expect([...type.options].map((o) => o.value)).not.toContain('VERSION');
    choose(type, 'CONNECTION');
    expect(fixture.componentInstance.links()[0].targetId).toBe('gateway-orders');
  });
});

describe('Traceability', () => {
  const decision = (id: string, number: number, change: Partial<Decision> = {}): Decision =>
    ({
      id,
      number,
      title: `Decision ${id}`,
      status: 'ACCEPTED',
      reviewState: 'UP_TO_DATE',
      content: { decision: 'Text', requirements: '' },
      governance: { owners: ['Team A'], triggers: [], links: [] },
      ...change,
    }) as unknown as Decision;
  const row = (d: Decision, componentIds: string[], gaps: string[] = []): MatrixRow => ({
    decision: d,
    referenceVersion: 1,
    componentIds,
    connectionIds: [],
    risks: [],
    alerts: [],
    gaps,
  });
  const component = (id: string, decisionIds: string[], critical = false) => ({
    componentId: id,
    name: `Service ${id}`,
    type: 'X',
    technology: id === 'db' ? 'PostgreSQL' : 'Java',
    criticality: critical ? 'HIGH' : 'LOW',
    critical,
    decisionIds,
  });
  function setUp() {
    TestBed.configureTestingModule({
      providers: [GovernanceStore, provideRouter([]), { provide: Api, useValue: {} }],
    });
    const store = TestBed.inject(GovernanceStore);
    store.projectId.set('p1');
    store.architecture.data.set(architecture(shop));
    store.matrix.data.set({
      decisions: [
        row(decision('1', 1), ['orders']),
        row(decision('2', 2, { status: 'PROPOSED' }), [], ['NO_COMPONENTS']),
      ],
      components: [component('gateway', []), component('orders', ['1']), component('db', [], true)],
      conflicts: [],
    });
  }

  it('filters decisions and components together', async () => {
    setUp();
    const { fixture, host } = await render(MatrixView);
    const table = (index: number) => host.querySelectorAll('tbody')[index].textContent!;
    choose(host.querySelectorAll('select')[2], 'Java');
    await fixture.whenStable();
    expect(table(0)).toContain('ADR-0001');
    expect(table(0)).not.toContain('ADR-0002');
    expect(table(1)).not.toContain('Service db');
    click(host, 'Clear');
    host.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    await fixture.whenStable();
    expect(table(0)).toContain('ADR-0002');
    expect(table(0)).not.toContain('ADR-0001');
  });
  it('goes from the component to its decisions and highlights what a decision covers', async () => {
    setUp();
    const { fixture, host } = await render(TraceView, { component: 'orders' });
    expect(host.querySelectorAll('.pick')).toHaveLength(1);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    host.querySelector<HTMLElement>('.pick')!.click();
    expect(navigate).toHaveBeenCalledWith([], {
      queryParams: { view: 'trace', decision: '1' },
    });
    fixture.componentRef.setInput('component', undefined);
    fixture.componentRef.setInput('decision', '1');
    await fixture.whenStable();
    expect(host.querySelector('[data-node=orders]')!.classList).toContain('primary');
    expect(host.querySelector('[data-node=db]')!.classList).toContain('faded');
  });
  it('exports text that a spreadsheet cannot run', () => {
    expect(csvCell('=1+1')).toBe(`"'=1+1"`);
    expect(csvCell('a "b"')).toBe('"a ""b"""');
  });
});
