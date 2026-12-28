import { graphlib, layout } from '@dagrejs/dagre';
import type { ArchitectureModel } from '../../core/api/models';
import { NODE_HEIGHT, NODE_WIDTH } from '../../shared/diagram/geometry';

export type LayoutInput = Pick<ArchitectureModel, 'connections' | 'components'>;

/** Layered layout, from callers on the left to dependencies on the right. */
export function computeLayout(model: LayoutInput): [string, { x: number; y: number }][] {
  const graph = new graphlib.Graph({ compound: true, multigraph: true });
  graph.setGraph({ rankdir: 'LR', nodesep: 44, ranksep: 110, marginx: 40, marginy: 40 });
  graph.setDefaultEdgeLabel(() => ({}));
  for (const c of model.components) {
    graph.setNode(c.id, { width: NODE_WIDTH, height: NODE_HEIGHT });
    if (c.groupId) {
      graph.setNode(c.groupId, {});
      graph.setParent(c.id, c.groupId);
    }
  }
  for (const e of model.connections) {
    graph.setEdge(e.sourceId, e.targetId, {}, e.id);
  }
  layout(graph);
  return model.components.map((c) => {
    const node = graph.node(c.id) as { x: number; y: number };
    return [
      c.id,
      {
        x: Math.round((node.x - NODE_WIDTH / 2) / 20) * 20,
        y: Math.round((node.y - NODE_HEIGHT / 2) / 20) * 20,
      },
    ];
  });
}
