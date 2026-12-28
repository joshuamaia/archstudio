import type { ComponentGroup, ComponentNode } from '../../core/api/models';

export const NODE_WIDTH = 190;
export const NODE_HEIGHT = 64;

export interface Box {
  x: number;
  y: number;
  width: number;
  height: number;
}

export function bounds(
  components: Pick<ComponentNode, 'x' | 'y'>[],
  groups: Pick<ComponentGroup, 'x' | 'y' | 'width' | 'height'>[] = [],
): Box {
  if (!components.length && !groups.length) {
    return { x: 0, y: 0, width: 400, height: 200 };
  }
  const x = Math.min(...components.map((c) => c.x), ...groups.map((g) => g.x));
  const y = Math.min(...components.map((c) => c.y), ...groups.map((g) => g.y));
  const right = Math.max(
    ...components.map((c) => c.x + NODE_WIDTH),
    ...groups.map((g) => g.x + g.width),
  );
  const bottom = Math.max(
    ...components.map((c) => c.y + NODE_HEIGHT),
    ...groups.map((g) => g.y + g.height),
  );
  return { x, y, width: right - x, height: bottom - y };
}

/** Curve between the closest sides of two components. Same rule as the SVG exported by the server. */
export function edgePath(
  s: { x: number; y: number },
  t: { x: number; y: number },
): { path: string; x: number; y: number } {
  const forward = t.x >= s.x + NODE_WIDTH;
  if (forward || s.x >= t.x + NODE_WIDTH) {
    const x1 = forward ? s.x + NODE_WIDTH : s.x;
    const x2 = forward ? t.x : t.x + NODE_WIDTH;
    const y1 = s.y + NODE_HEIGHT / 2;
    const y2 = t.y + NODE_HEIGHT / 2;
    const bend = (x2 - x1) / 2;
    return {
      path: `M${x1} ${y1}C${x1 + bend} ${y1} ${x2 - bend} ${y2} ${x2} ${y2}`,
      x: (x1 + x2) / 2,
      y: (y1 + y2) / 2,
    };
  }
  const down = t.y >= s.y;
  const x1 = s.x + NODE_WIDTH / 2;
  const x2 = t.x + NODE_WIDTH / 2;
  const y1 = down ? s.y + NODE_HEIGHT : s.y;
  const y2 = down ? t.y : t.y + NODE_HEIGHT;
  const bend = (y2 - y1) / 2;
  return {
    path: `M${x1} ${y1}C${x1} ${y1 + bend} ${x2} ${y2 - bend} ${x2} ${y2}`,
    x: (x1 + x2) / 2,
    y: (y1 + y2) / 2,
  };
}
