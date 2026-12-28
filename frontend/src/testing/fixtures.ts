import type {
  Architecture,
  ArchitectureModel,
  ComponentCategory,
  ComponentNode,
  ConnectionEdge,
  Properties,
  Protocol,
} from '../app/core/api/models';

export const node = (
  id: string,
  x = 0,
  y = 0,
  properties: Properties = {},
  category: ComponentCategory = 'APPLICATION',
  type = 'MICROSERVICE',
): ComponentNode => ({
  id,
  type,
  category,
  name: `Service ${id}`,
  description: '',
  x,
  y,
  groupId: null,
  properties,
});
export const edge = (
  sourceId: string,
  targetId: string,
  protocol: Protocol = 'REST',
  async = false,
): ConnectionEdge => ({
  id: `${sourceId}-${targetId}`,
  sourceId,
  targetId,
  protocol,
  async,
  label: '',
  properties: {},
});
export const model = (
  components: ComponentNode[],
  connections: ConnectionEdge[] = [],
): ArchitectureModel => ({ components, connections, groups: [] });
export const architecture = (m: ArchitectureModel, revision = 1): Architecture => ({
  ...m,
  projectId: 'p1',
  revision,
  updatedAt: '2026-01-01T00:00:00Z',
});
