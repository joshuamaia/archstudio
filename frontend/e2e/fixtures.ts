import { APIRequestContext, expect, Locator, Page, test as base } from '@playwright/test';

export interface TestProject {
  id: string;
  name: string;
}

/** Projects created by a test are deleted when it ends. */
export const test = base.extend<{
  createProject: (template?: string) => Promise<TestProject>;
  keep: (id: string) => void;
  noErrors: void;
}>({
  keep: async ({ request }, use) => {
    const ids: string[] = [];
    await use((id) => void ids.push(id));
    await Promise.all(ids.map((id) => request.delete(`/api/v1/projects/${id}`)));
  },
  createProject: async ({ request, keep }, use, info) => {
    await use(async (template) => {
      const name = `E2E ${info.title.slice(0, 40)} ${crypto.randomUUID().slice(0, 6)}`;
      const response = await request.post('/api/v1/projects', {
        data: {
          name,
          description: '',
          category: 'Test',
          tags: ['e2e'],
          requirements: '',
          templateId: template ?? null,
        },
      });
      expect(response.status(), await response.text()).toBe(201);
      const { id } = await response.json();
      keep(id);
      return { id, name };
    });
  },
  // Any exception in the page fails the test, even when the screen looks right.
  noErrors: [
    async ({ page }, use) => {
      const errors: string[] = [];
      page.on('pageerror', (e) => errors.push(e.message));
      page.on(
        'console',
        (m) =>
          m.type() === 'error' &&
          !m.text().startsWith('Failed to load resource') &&
          errors.push(m.text()),
      );
      await use();
      expect(errors).toEqual([]);
    },
    { auto: true },
  ],
});
export { expect };

export const model = async (request: APIRequestContext, id: string) =>
  (await request.get(`/api/v1/projects/${id}/architecture`)).json();

export async function openDesigner(page: Page, id: string): Promise<Locator> {
  await page.goto(`/projects/${id}/designer`);
  await expect(page.getByRole('toolbar')).toBeVisible();
  return page.locator('.canvas');
}
export const nodes = (page: Page) => page.locator('.canvas [data-id]');
export const saved = (page: Page) => expect(page.locator('.toolbar .save')).toHaveText('Saved');

export async function drag(page: Page, from: Locator, to: { x: number; y: number }): Promise<void> {
  const box = (await from.boundingBox())!;
  await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
  await page.mouse.down();
  await page.mouse.move(box.x + box.width / 2 + 12, box.y + box.height / 2 + 6, { steps: 3 });
  await page.mouse.move(to.x, to.y, { steps: 10 });
  await page.mouse.up();
}
export const centre = async (l: Locator) => {
  const b = (await l.boundingBox())!;
  return { x: b.x + b.width / 2, y: b.y + b.height / 2 };
};
