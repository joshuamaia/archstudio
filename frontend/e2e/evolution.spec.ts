import { APIRequestContext, expect, model, test } from './fixtures';

async function demo(request: APIRequestContext, keep: (id: string) => void, id: string) {
  const response = await request.post(`/api/v1/demo-scenarios/${id}`);
  expect(response.status(), await response.text()).toBe(201);
  const { projectId } = await response.json();
  keep(projectId);
  return projectId as string;
}

test('creates a demonstration from the gallery', async ({ page, keep }) => {
  await page.goto('/templates');
  await page.getByRole('button', { name: /Create project.*Demo 1/ }).click();
  await page.waitForURL(/\/projects\/[0-9a-f-]{36}/);
  keep(/projects\/([0-9a-f-]{36})/.exec(page.url())![1]);
  await expect(page.getByText('Demo 1 · Modular monolith').first()).toBeVisible();
});

test('explains the dependencies of a component', async ({ page, request, keep }) => {
  const id = await demo(request, keep, 'fragile-microservices');
  await page.goto(`/projects/${id}/resilience`);
  await expect(page.getByText('Resilience Score')).toBeVisible();
  await page.locator('[data-node]').filter({ hasText: 'Shared database' }).click();
  await expect(page.getByText('Single point of failure').first()).toBeVisible();
});

test('breaks a component, follows the failure, applies a mechanism and compares', async ({
  page,
  request,
  keep,
}) => {
  const id = await demo(request, keep, 'fragile-microservices');
  await page.goto(`/projects/${id}/resilience?view=failure`);
  // Target chosen on the diagram, with the keyboard.
  await page.getByRole('button', { name: 'Microservice down' }).click();
  const pricing = page.locator('[data-node]').filter({ hasText: 'Pricing' });
  await pricing.focus();
  await page.keyboard.press('Enter');
  await expect(page.getByLabel('Click the component in the diagram or choose it here')).toHaveValue(
    (await pricing.getAttribute('data-node'))!,
  );
  await page.getByLabel('Name of the simulation').fill('Pricing stops');
  await page.getByLabel('Speed').selectOption('30');
  await page.getByRole('button', { name: 'Run simulation' }).click();
  const impact = page.locator('app-impact-panel');
  await expect(impact).toContainText('Pricing');
  await expect(impact).toContainText('Purchase');

  // Step by step and paused.
  await page.getByLabel('Position in the simulation').fill('15');
  const clock = page.locator('.clock');
  await expect(clock).toContainText('15 /');
  await page.getByRole('button', { name: 'One second forward' }).click();
  await expect(clock).toContainText('16 /');
  await expect(pricing).toContainText('Unavailable');

  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Markdown' }).click();
  expect((await download).suggestedFilename()).toBe('pricing-stops.md');

  // Tries the recommendations without touching the diagram.
  const recommendations = page.locator('.recommendations input');
  for (const box of await recommendations.all()) {
    await box.check();
  }
  const before = await model(request, id);
  await page.getByRole('button', { name: 'Compare before and after' }).click();
  await page.getByRole('button', { name: 'Compare', exact: true }).click();
  const answered = page.getByRole('row').filter({ hasText: 'Requests answered' });
  await expect(answered.locator('.tag.good')).toBeVisible();
  expect(await model(request, id)).toEqual(before);
});

test('configures a mechanism in the diagram', async ({ page, request, keep }) => {
  const id = await demo(request, keep, 'fragile-microservices');
  await page.goto(`/projects/${id}/resilience?view=mechanisms`);
  const select = page.getByLabel('Component or connection');
  await select.selectOption({ label: 'Orders → Payment' });
  await page.getByLabel('Timeout', { exact: true }).check();
  await page.getByLabel('Circuit breaker', { exact: true }).check();
  await page.getByRole('button', { name: /^Apply/ }).click();
  await page.getByRole('alertdialog').getByRole('button', { name: 'Apply' }).click();
  await expect(page.getByRole('table')).toContainText('Circuit breaker');
  const saved = await model(request, id);
  const names = new Map(saved.components.map((c: { id: string; name: string }) => [c.id, c.name]));
  const edge = saved.connections.find(
    (e: { sourceId: string; targetId: string }) =>
      names.get(e.sourceId) === 'Orders' && names.get(e.targetId) === 'Payment',
  );
  expect(edge.properties).toMatchObject({ circuitBreaker: true });
  expect(edge.properties.timeoutMs).toBeGreaterThan(0);
});

test('links a decision, configures a trigger and is warned when the diagram diverges', async ({
  page,
  request,
  createProject,
}) => {
  const project = await createProject('traditional-monolith');
  await request.post(`/api/v1/projects/${project.id}/versions`, {
    data: { name: 'First', description: '' },
  });
  const architecture = await model(request, project.id);
  const app = architecture.components.find((c: { type: string }) => c.type === 'MONOLITH');

  await page.goto(`/projects/${project.id}/decisions?for=${app.id}`);
  await page.getByLabel('Title').fill('One instance');
  await expect(page.getByLabel(app.name).first()).toBeChecked();
  await page.getByLabel('Decision', { exact: true }).fill('Run a single instance.');
  await page.getByLabel('Assumptions').fill('Sessions stay in memory');
  await page.getByRole('button', { name: 'Add trigger' }).click();
  const trigger = page.locator('app-trigger-editor fieldset');
  await trigger.getByLabel('Observed component').selectOption({ label: app.name });
  await trigger.getByLabel('Value').fill('1');
  await trigger.getByLabel('Contradicts the decision').check();
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.locator('.markdown')).toContainText('Sessions stay in memory');
  await page.getByRole('button', { name: 'Edit' }).click();
  await page.getByLabel('Status').last().selectOption('ACCEPTED');
  await page.getByLabel('Reason for this change').fill('Approved by the team');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByText('Approved by the team')).toBeVisible();

  app.properties.replicas = 3;
  const saved = await request.put(`/api/v1/projects/${project.id}/architecture`, {
    data: {
      revision: architecture.revision,
      components: architecture.components,
      connections: architecture.connections,
      groups: architecture.groups,
    },
  });
  expect(saved.status(), await saved.text()).toBe(200);
  await expect
    .poll(
      async () =>
        (await (await request.get(`/api/v1/projects/${project.id}/governance/alerts`)).json())
          .length,
    )
    .toBeGreaterThan(0);

  await page.goto(`/projects/${project.id}/governance?view=alerts`);
  const main = page.locator('app-alerts-view');
  await expect(main).toContainText('Contradicts a rule');
  await expect(main).toContainText('greater than 1');
  // The status is a decision of people: the alert did not change it.
  await expect(main).toContainText('Accepted');
  await main.getByRole('button', { name: 'Start review' }).click();
  await expect(main).toContainText('Under review');
  await main.getByLabel('Justification').fill('The sessions moved to a cache');
  await main.getByRole('button', { name: 'Complete review' }).click();
  await expect(main).toContainText('No alert');
  await page.getByRole('button', { name: 'History', exact: true }).click();
  await expect(page.getByRole('table')).toContainText('The sessions moved to a cache');
});

test('goes from decisions to components and back, filters and exports the matrix', async ({
  page,
  request,
  keep,
}) => {
  const id = await demo(request, keep, 'integrated-governance');
  await page.goto(`/projects/${id}/governance?view=trace`);
  const view = page.locator('app-trace-view');
  await view.locator('[data-node]').filter({ hasText: 'Payments DB' }).click();
  await expect(view).toContainText('No decision covers this component');
  await view.locator('[data-node]').filter({ hasText: 'Notifications' }).click();
  await view.getByRole('button', { name: /ADR-0001/ }).click();
  await expect(view.locator('[data-node].primary')).toHaveCount(2);

  await page.getByRole('button', { name: 'Matrix' }).click();
  const rows = page.getByRole('region', { name: 'By decision' }).locator('tbody tr');
  await expect(rows).toContainText(['ADR-0001']);
  await page.getByLabel('Status').selectOption('REJECTED');
  await expect(rows).not.toContainText(['ADR-0001']);
  await page.getByRole('button', { name: 'Clear' }).click();
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Export CSV' }).click();
  expect((await download).suggestedFilename()).toBe('matrix.csv');
});

test('uses a simulation as evidence of a decision', async ({ page, request, keep }) => {
  const id = await demo(request, keep, 'integrated-governance');
  await page.goto(`/projects/${id}/decisions`);
  await expect(page.getByRole('heading', { name: 'Evidence from simulations' })).toBeVisible();
  await page.getByRole('link', { name: 'Notifications down' }).first().click();
  await expect(page).toHaveURL(/resilience\?run=/);
  await expect(page.locator('app-impact-panel')).toContainText('Notifications');
});
