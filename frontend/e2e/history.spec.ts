import { readFile } from 'node:fs/promises';
import { expect, model, nodes, openDesigner, saved, test } from './fixtures';

test('publishes, compares and restores versions', async ({ page, request, createProject }) => {
  const project = await createProject('traditional-monolith');
  const publish = async (name: string) => {
    await page.goto(`/projects/${project.id}/versions`);
    await page.getByRole('button', { name: 'Publish version' }).click();
    await page.getByRole('dialog').getByLabel('Name').fill(name);
    await page.getByRole('dialog').getByRole('button', { name: 'Publish version' }).click();
    await expect(page.getByRole('cell', { name, exact: true })).toBeVisible();
  };
  await publish('Baseline');
  await openDesigner(page, project.id);
  await page.getByRole('button', { name: 'Redis', exact: true }).click();
  await expect(nodes(page)).toHaveCount(6);
  await nodes(page).nth(0).click();
  await page.keyboard.press('Delete');
  await expect(nodes(page)).toHaveCount(5);
  await saved(page);
  await publish('With cache');

  const changes = page.locator('.changes');
  await expect(changes).toContainText('Added');
  await expect(changes).toContainText('Redis');
  await expect(changes).toContainText('Removed');
  await expect(page.locator('.drawing g.node.good')).toHaveCount(1);
  await expect(page.locator('.drawing g.node.bad')).toHaveCount(1);
  await expect(page.locator('.numbers')).toContainText('Monthly cost');

  await page.getByRole('button', { name: 'Restore v1' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Restore' }).click();
  await expect(page.getByRole('cell', { name: 'v3', exact: true })).toBeVisible();
  await expect(page.getByText('from v1')).toBeVisible();
  const m = await model(request, project.id);
  expect(m.components.some((c: { type: string }) => c.type === 'REDIS')).toBe(false);
  expect(m.components).toHaveLength(5);
});

test('records, accepts, searches and exports a decision', async ({ page, createProject }) => {
  const project = await createProject('traditional-monolith');
  await page.goto(`/projects/${project.id}/decisions`);
  await page.getByRole('button', { name: 'New decision' }).first().click();
  await page.getByLabel('Title').fill('Keep a single database');
  await page.getByLabel('Context').fill('Small team, **one** domain.');
  await page.getByLabel('Name 1').fill('One database per module');
  await page
    .getByRole('textbox', { name: 'Decision', exact: true })
    .fill('One PostgreSQL instance.');
  await page.getByLabel('Positive consequences').fill('Simple operation\nTransactions');
  await page.getByLabel('Main database').check();
  await page.getByRole('button', { name: 'Save' }).click();
  await expect(page.locator('.markdown')).toContainText('One PostgreSQL instance.');
  await page.getByRole('button', { name: 'Edit' }).click();
  await page
    .locator('form')
    .getByRole('combobox', { name: 'Status', exact: true })
    .selectOption('ACCEPTED');
  await page.getByRole('button', { name: 'Save' }).click();
  await expect(page.locator('.list')).toContainText('Accepted');
  await expect(page.getByRole('button', { name: 'Delete' })).toHaveCount(0);
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Markdown' }).click();
  const file = await download;
  expect(file.suggestedFilename()).toBe('adr-0001-keep-a-single-database.md');
  expect(await readFile(await file.path(), 'utf8')).toContain('Keep a single database');
  await page.getByLabel('Search decisions').fill('nothing like this');
  await expect(page.getByText('No decision found.')).toBeVisible();
});

test('exports every format and imports the JSON again', async ({
  page,
  request,
  createProject,
  keep,
}) => {
  const project = await createProject('event-driven');
  await page.goto(`/projects/${project.id}/code`);
  await expect(page.locator('pre')).toContainText('"schemaVersion"');
  const download = async (button: string) => {
    const event = page.waitForEvent('download');
    await page.getByRole('button', { name: button, exact: true }).click();
    return (await event).path();
  };
  const json = await readFile(await download('Download'));
  for (const [format, content] of [
    ['Mermaid', 'flowchart'],
    ['PlantUML', '@startuml'],
    ['Markdown', '# '],
  ] as const) {
    await page.getByRole('button', { name: format, exact: true }).click();
    await expect(page.locator('pre')).toContainText(content);
  }
  await page.getByRole('button', { name: 'Copy' }).click();
  expect(await page.evaluate(() => navigator.clipboard.readText())).toContain('# ');
  await page.getByRole('button', { name: 'SVG', exact: true }).click();
  await expect(page.locator('.preview img')).toBeVisible();
  const png = await readFile(await download('Download PNG'));
  expect(png.subarray(1, 4).toString()).toBe('PNG');
  expect(png.length).toBeGreaterThan(10_000);

  await page.goto('/projects');
  const input = page.locator('input[type=file]');
  await input.setInputFiles({
    name: 'broken.json',
    mimeType: 'application/json',
    buffer: Buffer.from('{"schemaVersion":"1.0"}'),
  });
  await expect(page.getByText('does not follow the ArchStudio architecture format')).toBeVisible();
  await input.setInputFiles({
    name: 'architecture.json',
    mimeType: 'application/json',
    buffer: json,
  });
  await expect(page).toHaveURL(/designer/);
  const id = page.url().split('/').at(-2)!;
  keep(id);
  const shape = (m: { components: { name: string; type: string }[]; connections: unknown[] }) => [
    m.components.map((c) => `${c.type} ${c.name}`).sort(),
    m.connections.length,
  ];
  expect(shape(await model(request, id))).toEqual(shape(await model(request, project.id)));
});
