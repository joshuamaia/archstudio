import AxeBuilder from '@axe-core/playwright';
import { expect, test } from './fixtures';

const general = ['/', '/projects', '/templates', '/catalog', '/settings'];
const project = [
  'designer',
  'analysis',
  'score',
  'simulation',
  'capacity',
  'costs',
  'versions',
  'decisions',
  'advisor',
  'code',
];
/** Projects with decisions, alerts, evidence and simulations, so that no section is checked while empty. */
const evolution = [
  'resilience',
  'resilience?view=failure',
  'resilience?view=mechanisms',
  'resilience?view=comparison',
  'governance',
  'governance?view=alerts',
  'governance?view=trace',
  'governance?view=matrix',
  'governance?view=drift',
  'governance?view=history',
  'decisions?demo',
];

/** WCAG 2.2 A and AA, in both themes, on a desktop and on a phone. */
for (const path of [...general, ...project, ...evolution]) {
  test(`accessible: ${path}`, async ({ page, request, keep, createProject }) => {
    let url = path;
    if (evolution.includes(path)) {
      const demo = await request.post('/api/v1/demo-scenarios/architecture-drift');
      const { projectId } = await demo.json();
      keep(projectId);
      const [run] = await (await request.get(`/api/v1/projects/${projectId}/simulations`)).json();
      url = `/projects/${projectId}/${path}${path.endsWith('=failure') ? `&run=${run.id}` : ''}`;
    } else if (!path.startsWith('/')) {
      url = `/projects/${(await createProject('ecommerce')).id}/${path}`;
    }
    for (const theme of ['light', 'dark']) {
      for (const width of [1440, 390]) {
        await page.setViewportSize({ width, height: 900 });
        await page.goto(url);
        await page.evaluate((t) => localStorage.setItem('archstudio.theme', t), theme);
        await page.reload();
        await expect(page.locator('main h1, main h2').first()).toBeVisible();
        await expect(page.locator('app-status:not(:empty)')).toHaveCount(0);
        const { violations } = await new AxeBuilder({ page })
          .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
          .analyze();
        const found = violations.map(
          (v) =>
            `${v.id}: ${v.nodes.length} ${v.nodes
              .slice(0, 2)
              .map((n) => n.target.join(' '))
              .join(' | ')}`,
        );
        expect.soft(found, `${path} ${theme} ${width}px`).toEqual([]);
        expect
          .soft(
            await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
            `${path} overflows at ${width}px`,
          )
          .toBeLessThanOrEqual(0);
      }
    }
  });
}
