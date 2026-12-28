import { expect, test } from './fixtures';

test('analyses, explains the risks and scores', async ({ page, createProject }) => {
  const project = await createProject('fragile-chain');
  await page.goto(`/projects/${project.id}/analysis`);
  await page.getByRole('button', { name: 'Analyse now' }).click();
  const findings = page.locator('details').filter({ has: page.locator('summary code') });
  await expect(findings.first()).toBeVisible();
  const all = await findings.count();
  await findings.first().locator('summary').click();
  await expect(findings.first()).toContainText('What to do');
  await page.getByLabel('Severity').selectOption('HIGH');
  await expect.poll(() => findings.count()).toBeLessThan(all);

  await page.getByRole('link', { name: 'Score' }).click();
  await expect(page.getByRole('img', { name: /Architecture score: [\d.]+ \/ 100/ })).toBeVisible();
  await expect(page.getByText('It is not a certification')).toBeVisible();
  await expect(page.getByRole('heading', { name: 'What to fix first' })).toBeVisible();
  // Every chart has the same data as a table.
  const radar = page.locator('app-chart').first();
  await expect(radar.locator('canvas')).toBeVisible();
  await radar.getByRole('button', { name: 'Show data' }).click();
  await expect(radar.getByRole('row')).toHaveCount(9);
});

test('simulates a failure with pause, timeline and comparison', async ({ page, createProject }) => {
  const project = await createProject('traditional-monolith');
  await page.goto(`/projects/${project.id}/simulation`);
  await page.getByLabel('Name').fill('Database stops');
  await page.getByLabel(/^Duration/).fill('40');
  await page.getByLabel('Component', { exact: true }).selectOption({ label: 'Main database' });
  await page.getByLabel('At (s)').fill('5');
  await page.getByLabel('For (s)').fill('10');
  await page.getByLabel('Speed').selectOption('10');
  await page.getByRole('button', { name: 'Run simulation' }).click();
  await expect(page.locator('.drawing g.node.bad').first()).toBeVisible();
  await page.getByRole('button', { name: 'Pause' }).click();
  const clock = page.locator('.clock');
  const stopped = await clock.textContent();
  await page.waitForTimeout(400);
  await expect(clock).toHaveText(stopped!);
  await page.getByLabel('Position in the simulation').fill('40');
  await expect(page.locator('.events')).toContainText('Component stops — Main database');
  await expect(page.locator('.events')).toContainText('Recovery completed');
  await expect(page.locator('.figures')).toContainText('Availability');

  // Without the failure, for comparison.
  await page.getByLabel('Name').fill('Normal operation');
  await page.getByRole('button', { name: 'Delete Event 1' }).click();
  await page.getByRole('button', { name: 'Run simulation' }).click();
  await expect(page.locator('.figures')).toContainText('100%');
  await page.getByLabel('Compare with').selectOption({ label: 'Database stops' });
  await expect(page.locator('.figures')).toContainText('in the other');
  await page.reload();
  await expect(page.locator('.history')).toContainText('Database stops');
});

test('cancels a long simulation', async ({ page, createProject }) => {
  const project = await createProject('ecommerce');
  await page.goto(`/projects/${project.id}/simulation`);
  await page.getByLabel(/^Duration/).fill('1800');
  await page.getByRole('button', { name: 'Run simulation' }).click();
  await page.getByRole('button', { name: 'Cancel' }).click();
  await expect(page.getByRole('button', { name: 'Run simulation' })).toBeEnabled();
  await expect(page.locator('.history')).toContainText(/Cancelled|Completed/);
});

test('plans capacity while the parameters change', async ({ page, createProject }) => {
  const project = await createProject('microservices-gateway');
  await page.goto(`/projects/${project.id}/capacity`);
  const received = page.locator('.figures > div').first();
  await expect(received).toContainText('200');
  await page.locator('[data-parameter=requestsPerSecond]').fill('50000');
  await expect(received).toContainText('50,000');
  await expect(page.locator('.tag.bad').first()).toBeVisible();
  await expect(page.getByText('not measurements')).toBeVisible();
  await page.getByLabel('Name of the plan').fill('Black Friday');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await page.reload();
  await page.getByRole('button', { name: 'Black Friday', exact: true }).click();
  await expect(received).toContainText('50,000');
});

test('estimates and compares costs with the prices of the person', async ({
  page,
  createProject,
}) => {
  const project = await createProject('traditional-monolith');
  await page.goto(`/projects/${project.id}/costs`);
  await page.getByLabel('Currency').fill('USD');
  await page.getByRole('button', { name: 'Prices Main database' }).click();
  await page.locator('[data-price=managedServiceCost]').fill('1000');
  const monthly = page.locator('.figures > div').first();
  await expect(monthly).toContainText('$1,');
  const save = async (name: string) => {
    await page.getByLabel('Name of the estimate').fill(name);
    await page.getByRole('button', { name: 'Save', exact: true }).click();
    await expect(page.getByRole('cell', { name, exact: true })).toBeVisible();
  };
  await save('Current');
  await page.locator('[data-price=managedServiceCost]').fill('3000');
  await expect(monthly).toContainText('$3,');
  await save('Bigger');
  await page.getByLabel('First estimate').selectOption({ label: 'Current' });
  await page.getByLabel('Second estimate', { exact: true }).selectOption({ label: 'Bigger' });
  await expect(page.getByRole('status').filter({ hasText: 'Current' })).toContainText('$2,000.00');
});
