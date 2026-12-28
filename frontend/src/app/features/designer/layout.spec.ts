import { edge, model, node } from '../../../testing/fixtures';
import { computeLayout } from './layout';

describe('automatic layout', () => {
  it('puts callers on the left and never overlaps', () => {
    const m = model(
      ['a', 'b', 'c', 'd'].map((id) => node(id)),
      [edge('a', 'b'), edge('a', 'c'), edge('b', 'd'), edge('c', 'd'), edge('d', 'a')],
    );
    const positions = new Map(computeLayout(m));
    expect(positions.get('a')!.x).toBeLessThan(positions.get('b')!.x);
    expect(positions.get('b')!.x).toBeLessThan(positions.get('d')!.x);
    const list = [...positions.values()];
    list.forEach((p, i) =>
      list
        .slice(i + 1)
        .forEach((q) => expect(Math.abs(p.x - q.x) >= 190 || Math.abs(p.y - q.y) >= 64).toBe(true)),
    );
  });
});
