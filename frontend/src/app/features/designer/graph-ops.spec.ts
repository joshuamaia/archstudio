import { edge, model, node } from '../../../testing/fixtures';
import * as ops from './graph-ops';

const ids = (...values: string[]) => new Set(values);

describe('graph operations', () => {
  const service = node('a');
  const database = node('db', 0, 0, {}, 'DATA', 'POSTGRESQL');
  const cache = node('r', 0, 0, {}, 'DATA', 'REDIS');
  const queue = node('q', 0, 0, {}, 'MESSAGING', 'RABBITMQ');

  it.each([
    [service, service, 'REST', 'self-connection'],
    [service, cache, 'JDBC', 'jdbc-needs-relational-target'],
    [service, node('b'), 'EVENT', 'messaging-needs-broker'],
    [service, database, 'REPLICATION', 'replication-needs-data-stores'],
    [database, service, 'REST', 'data-store-cannot-call'],
    [service, database, 'JDBC', null],
    [service, queue, 'MESSAGING', null],
    [node('x', 0, 0, {}, 'CUSTOM', 'MINE'), service, 'JDBC', null],
  ] as const)('checks the compatibility of connection %#', (source, target, protocol, expected) => {
    expect(ops.incompatibility(source, target, protocol)).toBe(expected);
  });

  it('suggests a protocol that is always accepted', () => {
    for (const source of [service, database, queue]) {
      for (const target of [node('z'), node('d2', 0, 0, {}, 'DATA', 'MYSQL'), cache, queue]) {
        if (
          source.id !== target.id &&
          !(source.category === 'DATA' && target.category !== 'DATA')
        ) {
          expect(
            ops.incompatibility(source, target, ops.suggestProtocol(source, target)),
          ).toBeNull();
        }
      }
    }
  });

  it('refuses a duplicate connection but accepts another protocol', () => {
    const m = model([service, node('b')], [edge('a', 'b')]);
    expect(ops.connect(m, 'a', 'b', 'REST')).toEqual({ error: 'duplicate-connection' });
    expect(ops.connect(m, 'a', 'b', 'GRPC')).toHaveProperty('model');
  });

  it('removes connections that lose an end and groups that become empty', () => {
    const grouped = ops.group(model([service, node('b', 300)], [edge('a', 'b')]), ids('a'), 'Core');
    const result = ops.remove(grouped, ids('a'));
    expect(result.components.map((c) => c.id)).toEqual(['b']);
    expect(result.connections).toEqual([]);
    expect(result.groups).toEqual([]);
  });

  it('pastes copies with new identities and the connections between them', () => {
    const m = model([service, node('b', 300), node('c', 600)], [edge('a', 'b'), edge('b', 'c')]);
    const { model: result, ids: created } = ops.paste(m, ops.extract(m, ids('a', 'b')), 40);
    expect(result.components).toHaveLength(5);
    expect(result.connections).toHaveLength(3);
    const copy = result.connections[2];
    expect(created).toEqual([copy.sourceId, copy.targetId]);
    expect(result.components[3].x).toBe(40);
    expect(new Set(result.components.map((c) => c.id)).size).toBe(5);
  });

  it('aligns and distributes without changing the original', () => {
    const m = model([node('a', 0, 0), node('b', 500, 90), node('c', 700, 200)]);
    expect(ops.align(m, ids('a', 'b', 'c'), 'left').components.map((c) => c.x)).toEqual([0, 0, 0]);
    expect(ops.align(m, ids('a', 'c'), 'right').components.map((c) => c.x)).toEqual([
      700, 500, 700,
    ]);
    expect(ops.align(m, ids('a', 'b'), 'bottom').components.map((c) => c.y)).toEqual([90, 90, 200]);
    expect(ops.distribute(m, ids('a', 'b', 'c'), 'x').components.map((c) => c.x)).toEqual([
      0, 350, 700,
    ]);
    expect(m.components.map((c) => c.x)).toEqual([0, 500, 700]);
    expect(ops.align(m, ids('a'), 'left')).toBe(m);
  });

  it('keeps groups around their components', () => {
    const grouped = ops.group(
      model([node('a', 100, 100), node('b', 400, 300)]),
      ids('a', 'b'),
      'Core',
    );
    const moved = ops.fitGroups(ops.move(grouped, new Map([['b', { x: 900, y: 300 }]])));
    const [g] = moved.groups;
    for (const c of moved.components) {
      expect(c.groupId).toBe(g.id);
      expect(c.x).toBeGreaterThan(g.x);
      expect(c.x + 190).toBeLessThan(g.x + g.width);
    }
    expect(ops.ungroup(moved, ids(g.id)).components.every((c) => c.groupId === null)).toBe(true);
  });

  it('finds dependencies in both directions, even with cycles', () => {
    const m = model(
      ['a', 'b', 'c', 'd', 'e'].map((id) => node(id)),
      [edge('a', 'b'), edge('b', 'c'), edge('c', 'b'), edge('d', 'e')],
    );
    const h = ops.dependencies(m, ['b']);
    expect([...h.nodes].sort()).toEqual(['a', 'b', 'c']);
    expect(h.edges.size).toBe(3);
  });

  it('follows the slowest synchronous path', () => {
    const m = model(
      [
        node('a', 0, 0, { latencyMs: 5 }),
        node('b', 0, 0, { latencyMs: 10 }),
        node('c', 0, 0, { latencyMs: 200 }),
        node('q', 0, 0, { latencyMs: 999 }),
      ],
      [edge('a', 'b'), edge('a', 'c'), edge('a', 'q', 'EVENT', true)],
    );
    const path = ops.criticalPath({
      ...m,
      components: m.components.filter((c) => c.id !== 'q'),
      connections: m.connections.slice(0, 2),
    });
    expect([...path.nodes]).toEqual(['a', 'c']);
    expect([...path.edges]).toEqual(['a-c']);
  });

  it('survives cycles and very long chains', () => {
    const cycle = model([node('a'), node('b')], [edge('a', 'b'), edge('b', 'a')]);
    expect(ops.criticalPath(cycle).nodes.size).toBe(2);
    const chain = Array.from({ length: 5000 }, (_, i) => node(`n${i}`));
    expect(
      ops.criticalPath(
        model(
          chain,
          chain.slice(1).map((c, i) => edge(`n${i}`, c.id)),
        ),
      ).nodes.size,
    ).toBe(5000);
  });
});
