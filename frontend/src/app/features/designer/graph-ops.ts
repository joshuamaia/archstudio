import type {
  ArchitectureModel,
  ComponentGroup,
  ComponentNode,
  ComponentType,
  ConnectionEdge,
  Properties,
  Protocol,
} from '../../core/api/models';
import { bounds, NODE_HEIGHT, NODE_WIDTH } from '../../shared/diagram/geometry';

/** Pure operations over the model. Every function returns a new model and never changes its arguments. */

const RELATIONAL = new Set(['POSTGRESQL', 'MYSQL', 'ORACLE', 'SQL_SERVER', 'DATA_WAREHOUSE']);
const REQUEST: ReadonlySet<Protocol> = new Set<Protocol>([
  'HTTP',
  'REST',
  'SOAP',
  'GRPC',
  'WEBSOCKET',
  'SSE',
]);
const ASYNC: ReadonlySet<Protocol> = new Set<Protocol>(['EVENT', 'MESSAGING', 'REPLICATION']);
const GROUP_PADDING = 28;

type Endpoint = Pick<ComponentNode, 'id' | 'type' | 'category'>;

export const isAsync = (protocol: Protocol): boolean => ASYNC.has(protocol);

/** Same rules enforced by the server, applied early so that invalid connections are never drawn. */
export function incompatibility(
  source: Endpoint,
  target: Endpoint,
  protocol: Protocol,
): string | null {
  if (source.id === target.id) {
    return 'self-connection';
  }
  if (source.category === 'CUSTOM' || target.category === 'CUSTOM') {
    return null;
  }
  if (protocol === 'JDBC' && !RELATIONAL.has(target.type)) {
    return 'jdbc-needs-relational-target';
  }
  if (
    (protocol === 'EVENT' || protocol === 'MESSAGING') &&
    source.category !== 'MESSAGING' &&
    target.category !== 'MESSAGING'
  ) {
    return 'messaging-needs-broker';
  }
  if (protocol === 'REPLICATION' && (source.category !== 'DATA' || target.category !== 'DATA')) {
    return 'replication-needs-data-stores';
  }
  if (REQUEST.has(protocol) && source.category === 'DATA') {
    return 'data-store-cannot-call';
  }
  return null;
}

export function suggestProtocol(source: Endpoint, target: Endpoint): Protocol {
  if (source.category === 'DATA' && target.category === 'DATA') {
    return 'REPLICATION';
  }
  if (source.category === 'MESSAGING' || target.category === 'MESSAGING') {
    return target.type === 'APACHE_KAFKA' ||
      source.type === 'APACHE_KAFKA' ||
      target.type === 'EVENT_BUS'
      ? 'EVENT'
      : 'MESSAGING';
  }
  if (RELATIONAL.has(target.type)) {
    return 'JDBC';
  }
  return target.category === 'DATA' || source.category === 'DATA' ? 'TCP' : 'REST';
}

export function createComponent(
  type: ComponentType,
  x: number,
  y: number,
  existing: ComponentNode[],
): ComponentNode {
  const names = new Set(existing.map((c) => c.name));
  let name = type.name;
  for (let i = 2; names.has(name); i++) {
    name = `${type.name} ${i}`;
  }
  return {
    id: crypto.randomUUID(),
    type: type.type,
    category: type.category,
    name,
    description: '',
    x,
    y,
    groupId: null,
    properties: { ...type.defaultProperties },
  };
}

/** Returns the new model, or the code of the rule that forbids the connection. */
export function connect(
  model: ArchitectureModel,
  sourceId: string,
  targetId: string,
  protocol?: Protocol,
): { model: ArchitectureModel; id: string } | { error: string } {
  const source = model.components.find((c) => c.id === sourceId);
  const target = model.components.find((c) => c.id === targetId);
  if (!source || !target) {
    return { error: 'broken-connection' };
  }
  const chosen = protocol ?? suggestProtocol(source, target);
  const error = incompatibility(source, target, chosen);
  if (error) {
    return { error };
  }
  if (
    model.connections.some(
      (e) => e.sourceId === sourceId && e.targetId === targetId && e.protocol === chosen,
    )
  ) {
    return { error: 'duplicate-connection' };
  }
  const edge: ConnectionEdge = {
    id: crypto.randomUUID(),
    sourceId,
    targetId,
    protocol: chosen,
    async: isAsync(chosen),
    label: '',
    properties: {},
  };
  return { model: { ...model, connections: [...model.connections, edge] }, id: edge.id };
}

export function updateComponent(
  model: ArchitectureModel,
  id: string,
  change: Partial<ComponentNode>,
): ArchitectureModel {
  return {
    ...model,
    components: model.components.map((c) => (c.id === id ? { ...c, ...change } : c)),
  };
}

export function updateConnection(
  model: ArchitectureModel,
  id: string,
  change: Partial<ConnectionEdge>,
): ArchitectureModel {
  return {
    ...model,
    connections: model.connections.map((e) => (e.id === id ? { ...e, ...change } : e)),
  };
}

/** An undefined value removes the property: "not informed" is different from zero or false. */
export function withProperty(
  properties: Properties,
  key: string,
  value: Properties[string] | undefined,
): Properties {
  const next = { ...properties };
  if (value === undefined) {
    delete next[key];
  } else {
    next[key] = value;
  }
  return next;
}

export function move(
  model: ArchitectureModel,
  positions: ReadonlyMap<string, { x: number; y: number }>,
): ArchitectureModel {
  const apply = <T extends { id: string; x: number; y: number }>(item: T): T => {
    const p = positions.get(item.id);
    return p ? { ...item, x: Math.round(p.x), y: Math.round(p.y) } : item;
  };
  return { ...model, components: model.components.map(apply), groups: model.groups.map(apply) };
}

/** Removes elements, the connections that would be left without an end, and groups that became empty. */
export function remove(model: ArchitectureModel, ids: ReadonlySet<string>): ArchitectureModel {
  const components = model.components.filter((c) => !ids.has(c.id));
  const left = new Set(components.map((c) => c.id));
  const used = new Set(components.map((c) => c.groupId));
  const groups = model.groups.filter((g) => !ids.has(g.id) && used.has(g.id));
  const kept = new Set(groups.map((g) => g.id));
  return {
    components: components.map((c) =>
      c.groupId && !kept.has(c.groupId) ? { ...c, groupId: null } : c,
    ),
    connections: model.connections.filter(
      (e) => !ids.has(e.id) && left.has(e.sourceId) && left.has(e.targetId),
    ),
    groups,
  };
}

export interface Fragment {
  components: ComponentNode[];
  connections: ConnectionEdge[];
}

/** Selected components and the connections between them. */
export function extract(model: ArchitectureModel, ids: ReadonlySet<string>): Fragment {
  return {
    components: model.components.filter((c) => ids.has(c.id)),
    connections: model.connections.filter((e) => ids.has(e.sourceId) && ids.has(e.targetId)),
  };
}

export function paste(
  model: ArchitectureModel,
  fragment: Fragment,
  offset: number,
): { model: ArchitectureModel; ids: string[] } {
  const identity = new Map(fragment.components.map((c) => [c.id, crypto.randomUUID() as string]));
  const groups = new Set(model.groups.map((g) => g.id));
  const components = fragment.components.map((c) => ({
    ...c,
    id: identity.get(c.id)!,
    x: c.x + offset,
    y: c.y + offset,
    groupId: c.groupId && groups.has(c.groupId) ? c.groupId : null,
    properties: { ...c.properties },
  }));
  const connections = fragment.connections.map((e) => ({
    ...e,
    id: crypto.randomUUID() as string,
    sourceId: identity.get(e.sourceId)!,
    targetId: identity.get(e.targetId)!,
    properties: { ...e.properties },
  }));
  return {
    model: fitGroups({
      ...model,
      components: [...model.components, ...components],
      connections: [...model.connections, ...connections],
    }),
    ids: components.map((c) => c.id),
  };
}

export type Alignment = 'left' | 'center' | 'right' | 'top' | 'middle' | 'bottom';

export function align(
  model: ArchitectureModel,
  ids: ReadonlySet<string>,
  how: Alignment,
): ArchitectureModel {
  const selected = model.components.filter((c) => ids.has(c.id));
  if (selected.length < 2) {
    return model;
  }
  const box = bounds(selected);
  const place = (): Partial<ComponentNode> => {
    switch (how) {
      case 'left':
        return { x: box.x };
      case 'center':
        return { x: Math.round(box.x + (box.width - NODE_WIDTH) / 2) };
      case 'right':
        return { x: box.x + box.width - NODE_WIDTH };
      case 'top':
        return { y: box.y };
      case 'middle':
        return { y: Math.round(box.y + (box.height - NODE_HEIGHT) / 2) };
      case 'bottom':
        return { y: box.y + box.height - NODE_HEIGHT };
    }
  };
  return fitGroups({
    ...model,
    components: model.components.map((c) => (ids.has(c.id) ? { ...c, ...place() } : c)),
  });
}

/** Same gap between neighbours. The first and the last stay where they are. */
export function distribute(
  model: ArchitectureModel,
  ids: ReadonlySet<string>,
  axis: 'x' | 'y',
): ArchitectureModel {
  const selected = model.components.filter((c) => ids.has(c.id)).sort((a, b) => a[axis] - b[axis]);
  if (selected.length < 3) {
    return model;
  }
  const first = selected[0][axis];
  const step = (selected[selected.length - 1][axis] - first) / (selected.length - 1);
  const positions = new Map(selected.map((c, i) => [c.id, Math.round(first + step * i)]));
  return fitGroups({
    ...model,
    components: model.components.map((c) =>
      positions.has(c.id) ? { ...c, [axis]: positions.get(c.id)! } : c,
    ),
  });
}

export function group(
  model: ArchitectureModel,
  ids: ReadonlySet<string>,
  name: string,
): ArchitectureModel {
  if (!model.components.some((c) => ids.has(c.id))) {
    return model;
  }
  const created: ComponentGroup = {
    id: crypto.randomUUID(),
    name,
    color: null,
    x: 0,
    y: 0,
    width: 1,
    height: 1,
  };
  const next = {
    ...model,
    components: model.components.map((c) => (ids.has(c.id) ? { ...c, groupId: created.id } : c)),
    groups: [...model.groups, created],
  };
  return fitGroups(remove(next, new Set()));
}

export function ungroup(
  model: ArchitectureModel,
  groupIds: ReadonlySet<string>,
): ArchitectureModel {
  return {
    ...model,
    components: model.components.map((c) =>
      c.groupId && groupIds.has(c.groupId) ? { ...c, groupId: null } : c,
    ),
    groups: model.groups.filter((g) => !groupIds.has(g.id)),
  };
}

/** Groups always surround their components. */
export function fitGroups(model: ArchitectureModel): ArchitectureModel {
  if (!model.groups.length) {
    return model;
  }
  return {
    ...model,
    groups: model.groups.map((g) => {
      const children = model.components.filter((c) => c.groupId === g.id);
      if (!children.length) {
        return g;
      }
      const b = bounds(children);
      return {
        ...g,
        x: b.x - GROUP_PADDING,
        y: b.y - GROUP_PADDING - 14,
        width: b.width + 2 * GROUP_PADDING,
        height: b.height + 2 * GROUP_PADDING + 14,
      };
    }),
  };
}

export interface Highlight {
  nodes: Set<string>;
  edges: Set<string>;
}

/** Everything that the components depend on, directly or not, and everything that depends on them. */
export function dependencies(model: ArchitectureModel, ids: Iterable<string>): Highlight {
  const nodes = new Set(ids);
  const edges = new Set<string>();
  const walk = (from: 'sourceId' | 'targetId', to: 'sourceId' | 'targetId') => {
    const pending = [...ids];
    const seen = new Set(pending);
    while (pending.length) {
      const current = pending.pop()!;
      for (const e of model.connections) {
        if (e[from] === current) {
          edges.add(e.id);
          nodes.add(e[to]);
          if (!seen.has(e[to])) {
            seen.add(e[to]);
            pending.push(e[to]);
          }
        }
      }
    }
  };
  walk('sourceId', 'targetId');
  walk('targetId', 'sourceId');
  return { nodes, edges };
}

/** Longest synchronous path by latency. Hops break ties when latencies are not informed. Cycles are cut at back edges. */
export function criticalPath(model: ArchitectureModel): Highlight {
  const weight = (p: Properties) => (typeof p['latencyMs'] === 'number' ? p['latencyMs'] : 0);
  const components = new Map(model.components.map((c) => [c.id, c]));
  const outgoing = new Map<string, ConnectionEdge[]>(model.components.map((c) => [c.id, []]));
  model.connections.filter((e) => !e.async).forEach((e) => outgoing.get(e.sourceId)?.push(e));
  const best = new Map<string, { cost: number; edge: ConnectionEdge | null }>();
  const open = new Set<string>();
  // Iterative post-order, so that long chains do not exhaust the call stack.
  for (const root of components.keys()) {
    const stack: { id: string; next: number }[] = best.has(root) ? [] : [{ id: root, next: 0 }];
    open.add(root);
    while (stack.length) {
      const top = stack[stack.length - 1];
      const edges = outgoing.get(top.id)!;
      if (top.next < edges.length) {
        const target = edges[top.next++].targetId;
        if (!best.has(target) && !open.has(target)) {
          open.add(target);
          stack.push({ id: target, next: 0 });
        }
        continue;
      }
      let cost = 0;
      let chosen: ConnectionEdge | null = null;
      for (const e of edges) {
        const child =
          open.has(e.targetId) && !best.has(e.targetId) ? undefined : best.get(e.targetId);
        const total = child ? child.cost + weight(e.properties) + 0.001 : -1;
        if (total > cost) {
          cost = total;
          chosen = e;
        }
      }
      best.set(top.id, { cost: cost + weight(components.get(top.id)!.properties), edge: chosen });
      open.delete(top.id);
      stack.pop();
    }
  }
  const start = [...best].sort((a, b) => b[1].cost - a[1].cost)[0];
  const result: Highlight = { nodes: new Set(), edges: new Set() };
  for (
    let id: string | undefined = start?.[0], hop = start?.[1];
    id && hop && !result.nodes.has(id);
  ) {
    result.nodes.add(id);
    if (!hop.edge) {
      break;
    }
    result.edges.add(hop.edge.id);
    id = hop.edge.targetId;
    hop = best.get(id)!;
  }
  return result;
}
