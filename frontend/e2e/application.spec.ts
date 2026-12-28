import { expect, test } from './fixtures';

test('manages projects from the list', async ({ page, request, createProject, keep }) => {
  const project = await createProject('cqrs');
  await page.goto('/projects');
  await page.getByLabel('Search projects').fill(project.name);
  const card = page.locator('.cards li');
  await expect(card).toHaveCount(1);
  await card.getByRole('button', { name: /^Favourite/ }).click();
  await expect(card.getByRole('button', { name: /^Favourite/ })).toHaveAttribute(
    'aria-pressed',
    'true',
  );
  const menu = async (item: string) => {
    await card
      .first()
      .getByRole('button', { name: /^Actions/ })
      .click();
    await page.getByRole('menuitem', { name: item }).click();
  };
  await menu('Edit details');
  await page.getByRole('dialog').getByLabel('Description').fill('Edited');
  await page.getByRole('dialog').getByRole('button', { name: 'Save' }).click();
  await expect(card).toContainText('Edited');
  await menu('Archive');
  await expect(card).toContainText('Archived');
  await menu('Duplicate');
  await expect(card).toHaveCount(2);
  const { items } = await (
    await request.get('/api/v1/projects', { params: { q: project.name } })
  ).json();
  keep(items.find((p: { id: string }) => p.id !== project.id).id);
  await page
    .locator('.cards li')
    .filter({ hasNotText: '(copy)' })
    .getByRole('button', { name: /^Actions/ })
    .click();
  await page.getByRole('menuitem', { name: 'Delete' }).click();
  await page.getByRole('alertdialog').getByRole('button', { name: 'Delete' }).click();
  await expect(card).toHaveCount(1);
});

test('starts a project from a template', async ({ page, keep }) => {
  await page.goto('/templates');
  await page.getByRole('button', { name: /^CQRS/ }).click();
  await expect(page.locator('app-diagram g.node').first()).toBeVisible();
  await page.getByRole('link', { name: 'Use this template' }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByLabel('Start from')).toHaveValue('cqrs');
  await dialog.getByLabel('Name').fill('E2E from template');
  await dialog.getByLabel('Category').fill('Test');
  await dialog.getByRole('button', { name: 'Create project' }).click();
  await expect(page.locator('.canvas [data-id]').first()).toBeVisible();
  keep(page.url().split('/').at(-2)!);
});

test('creates a custom component and uses it', async ({ page, request, createProject }) => {
  const name = `Mainframe ${Date.now()}`;
  await page.goto('/catalog');
  await page.getByRole('button', { name: 'New component' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Name').fill(name);
  await dialog.getByLabel('Description').fill('Old but gold');
  await dialog.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByText(name)).toBeVisible();
  const project = await createProject();
  await page.goto(`/projects/${project.id}/designer`);
  await page.getByLabel('Search components').fill(name);
  await page.getByRole('button', { name }).click();
  await expect(page.locator('.canvas [data-id]')).toHaveCount(1);
  await expect(page.locator('.toolbar .save')).toHaveText('Saved');
  await request.delete(`/api/v1/projects/${project.id}`);
  await page.goto('/catalog');
  await page.getByRole('button', { name: `Delete ${name}` }).click();
  await page.getByRole('alertdialog').getByRole('button', { name: 'Delete' }).click();
  await expect(page.getByText(name, { exact: true })).toHaveCount(0);
});

test('works completely with the AI turned off', async ({ page, createProject }) => {
  const project = await createProject('traditional-monolith');
  await page.goto(`/projects/${project.id}/advisor`);
  await expect(page.getByText('do not depend on AI')).toBeVisible();
  await expect(page.getByLabel('Ask about this architecture')).toBeDisabled();
  await page.goto('/settings');
  await expect(page.getByText('turned off in the server configuration')).toBeVisible();
});

test('configures rules and weights', async ({ page, request }) => {
  await page.goto('/settings');
  await page.getByRole('button', { name: 'Analysis rules' }).click();
  await page.getByLabel('Search rules').fill('AR040');
  const rule = page.locator('details');
  await expect(rule).toHaveCount(1);
  await rule.locator('summary').click();
  await rule.getByLabel('Use this rule').uncheck();
  await expect(rule).toContainText('Off');
  await rule.getByLabel('Use this rule').check();
  await expect(rule).toContainText('On');
  const { enabled } = (await (await request.get('/api/v1/analysis-rules')).json()).find(
    (r: { id: string }) => r.id === 'AR040',
  );
  expect(enabled).toBe(true);
  await page.getByRole('button', { name: 'Score weights' }).click();
  await expect(page.getByRole('slider')).toHaveCount(8);
});

test('changes language and theme and remembers them', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('button', { name: 'Português' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Visão geral');
  await page.getByRole('button', { name: 'Tema escuro' }).click();
  await page.reload();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Visão geral');
  await expect(page.getByRole('button', { name: 'Tema claro' })).toBeVisible();
});

test('explains when the server is down', async ({ page, noErrors }) => {
  await page.route('**/api/v1/dashboard*', (r) => r.abort());
  await page.goto('/');
  await expect(page.getByText('server is not answering')).toBeVisible();
  await page.unroute('**/api/v1/dashboard*');
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByText('Recent projects')).toBeVisible();
  expect(noErrors).toBeUndefined();
});
