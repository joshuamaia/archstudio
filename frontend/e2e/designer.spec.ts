import { centre, drag, expect, model, nodes, openDesigner, saved, test } from './fixtures';

test('creates a project and draws an architecture', async ({ page, request, keep }) => {
  await page.goto('/projects');
  await page.getByRole('button', { name: 'New project' }).first().click();
  const dialog = page.getByRole('dialog');
  const name = `E2E drawing ${Date.now()}`;
  await dialog.getByLabel('Name').fill(name);
  await dialog.getByLabel('Category').fill('Test');
  await dialog.getByRole('button', { name: 'Create project' }).click();
  await expect(page).toHaveURL(/\/projects\/[0-9a-f-]+\/designer/);
  const id = page.url().split('/').at(-2)!;
  keep(id);

  // Drag from the library, and click for whoever does not drag.
  const canvas = page.locator('.canvas');
  await expect(canvas).toContainText('Drag the first component here');
  const box = (await canvas.boundingBox())!;
  await drag(page, page.getByRole('button', { name: 'Microservice', exact: true }), {
    x: box.x + 160,
    y: box.y + 160,
  });
  await expect(nodes(page)).toHaveCount(1);
  await page.getByRole('button', { name: 'PostgreSQL', exact: true }).click();
  await expect(nodes(page)).toHaveCount(2);

  // Connection drawn from port to port.
  await drag(
    page,
    nodes(page).nth(0).locator('.port.out'),
    await centre(nodes(page).nth(1).locator('.port.in')),
  );
  await expect(page.locator('f-connection.f-component')).not.toHaveCount(0);
  await expect(page.getByRole('heading', { name: 'Connection' })).toBeVisible();
  await expect(page.getByLabel('Protocol')).toHaveValue('JDBC');

  // Edits a property with real typing: the field keeps the focus.
  await nodes(page).nth(0).click();
  const field = page.locator('[data-property=name]');
  await field.click();
  await field.press('ControlOrMeta+a');
  await field.pressSequentially('Orders API', { delay: 25 });
  await expect(field).toBeFocused();
  await expect(field).toHaveValue('Orders API');
  await page.locator('[data-property=replicas]').fill('3');
  await saved(page);

  await page.reload();
  await expect(nodes(page)).toHaveCount(2);
  await expect(page.locator('.canvas')).toContainText('Orders API');
  const m = await model(request, id);
  expect(m.connections).toHaveLength(1);
  expect(
    m.components.find((c: { name: string }) => c.name === 'Orders API').properties.replicas,
  ).toBe(3);
});

test('refuses an invalid connection and explains why', async ({ page, createProject }) => {
  const project = await createProject();
  await openDesigner(page, project.id);
  await page.getByRole('button', { name: 'Redis', exact: true }).click();
  await page.getByRole('button', { name: 'Microservice', exact: true }).click();
  await expect(nodes(page)).toHaveCount(2);
  await page.getByRole('button', { name: 'List' }).click();
  await page.getByRole('combobox', { name: 'From', exact: true }).selectOption({ index: 1 });
  await page.getByRole('combobox', { name: 'To', exact: true }).selectOption({ index: 2 });
  await page.getByLabel('Protocol').selectOption('REST');
  await page.getByRole('button', { name: 'Connect' }).click();
  await expect(page.getByText('A data store does not start requests')).toBeVisible();
  await expect(page.getByRole('row', { name: /→/ })).toHaveCount(0);
});

test('moves, undoes, copies, groups and deletes with the keyboard', async ({
  page,
  request,
  createProject,
}) => {
  const project = await createProject('traditional-monolith');
  await openDesigner(page, project.id);
  await expect(nodes(page)).toHaveCount(5);
  await saved(page);
  const original = await model(request, project.id);
  const first = original.components[0];
  const node = page.locator(`[data-id="${first.id}"]`);

  const start = await centre(node);
  await drag(page, node, { x: start.x + 10, y: start.y + 150 });
  await expect
    .poll(async () => (await model(request, project.id)).components[0].y)
    .toBeGreaterThan(first.y + 60);
  await page.keyboard.press('Control+z');
  await expect.poll(async () => (await model(request, project.id)).components[0].y).toBe(first.y);

  await page.keyboard.press('Control+a');
  await expect(page.getByRole('heading', { name: '5 items selected' })).toBeVisible();
  await page.keyboard.press('Control+c');
  await page.keyboard.press('Control+v');
  await expect(nodes(page)).toHaveCount(10);
  await page.keyboard.press('Control+g');
  await expect(page.locator('.canvas .group')).toHaveCount(1);
  await page.keyboard.press('Control+z');
  await expect(page.locator('.canvas .group')).toHaveCount(0);
  await page.keyboard.press('Delete');
  await expect(nodes(page)).toHaveCount(5);
  await saved(page);

  // Typing in a field must not trigger the shortcuts of the diagram.
  await node.click();
  const field = page.locator('[data-property=name]');
  await field.press('End');
  await field.press('Backspace');
  await expect(nodes(page)).toHaveCount(5);
  await expect(field).toHaveValue(first.name.slice(0, -1));
});

test('moves a group with its components', async ({ page, request, createProject }) => {
  const project = await createProject('traditional-monolith');
  await openDesigner(page, project.id);
  await page.keyboard.press('Control+a');
  await page.keyboard.press('Control+g');
  const group = page.locator('.canvas .group');
  await expect(group).toHaveCount(1);
  await saved(page);
  const before = await model(request, project.id);
  const box = (await group.boundingBox())!;
  await page.mouse.move(box.x + box.width / 2, box.y + 6);
  await page.mouse.down();
  await page.mouse.move(box.x + box.width / 2, box.y + 30, { steps: 4 });
  await page.mouse.move(box.x + box.width / 2, box.y + 106, { steps: 8 });
  await page.mouse.up();
  await expect
    .poll(async () => (await model(request, project.id)).groups[0].y)
    .toBeGreaterThan(before.groups[0].y + 40);
  const after = await model(request, project.id);
  const delta = after.groups[0].y - before.groups[0].y;
  after.components.forEach((c: { y: number }, i: number) =>
    expect(c.y - before.components[i].y).toBe(delta),
  );
});

test('arranges automatically and highlights the critical path', async ({
  page,
  request,
  createProject,
}) => {
  const project = await createProject('ecommerce');
  await openDesigner(page, project.id);
  const before = await model(request, project.id);
  await page.getByRole('button', { name: 'Auto layout' }).click();
  await expect
    .poll(async () =>
      JSON.stringify(
        (await model(request, project.id)).components.map((c: { x: number; y: number }) => [
          c.x,
          c.y,
        ]),
      ),
    )
    .not.toBe(JSON.stringify(before.components.map((c: { x: number; y: number }) => [c.x, c.y])));
  await page.getByRole('button', { name: 'Critical path' }).click();
  await expect(page.locator('.canvas .node.is-lit').first()).toBeVisible();
  await expect(page.locator('.canvas .node.is-faded').first()).toBeAttached();
  await page.locator('.canvas .node.is-lit').first().click({ button: 'right' });
  await page.getByRole('menuitem', { name: 'Duplicate' }).click();
  await expect(nodes(page)).toHaveCount(before.components.length + 1);
});

test('does not overwrite changes made in another window', async ({
  page,
  request,
  createProject,
}) => {
  const project = await createProject('traditional-monolith');
  await openDesigner(page, project.id);
  const m = await model(request, project.id);
  m.components[0].name = 'Changed elsewhere';
  const other = await request.put(`/api/v1/projects/${project.id}/architecture`, {
    data: {
      revision: m.revision,
      components: m.components,
      connections: m.connections,
      groups: m.groups,
    },
  });
  expect(other.ok()).toBe(true);
  await nodes(page).nth(1).click();
  await page.locator('[data-property=name]').fill('Mine');
  await expect(page.getByRole('alert')).toContainText('changed in another window');
  await page.getByRole('button', { name: 'Load the saved diagram' }).click();
  await expect(page.locator('.canvas')).toContainText('Changed elsewhere');
});
