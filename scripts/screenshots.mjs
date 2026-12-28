// Takes the images of docs/screenshots from the running application with its example projects:
//   docker compose up -d && node scripts/screenshots.mjs [name...]
// Needs "npm ci" and "npx playwright install chromium" in frontend/.
import { mkdirSync } from 'node:fs';
import { createRequire } from 'node:module';
import path from 'node:path';

const { chromium } = createRequire(path.join(import.meta.dirname, '../frontend/package.json'))('@playwright/test');
const base = process.env.BASE_URL ?? 'http://127.0.0.1:8090';
const out = path.join(import.meta.dirname, '../docs/screenshots');
const only = process.argv.slice(2);
mkdirSync(out, { recursive: true });

const { items } = await (await fetch(`${base}/api/v1/projects?size=100`)).json();
const store = items.find((p) => p.name === 'Aurora Store').id;
const legacy = items.find((p) => p.name === 'Legacy Orders').id;

const shots = {
  dashboard: { url: '/' },
  'dashboard-pt-dark': { url: '/', theme: 'dark', language: 'pt-BR' },
  projects: { url: '/projects' },
  templates: { url: '/templates' },
  catalog: { url: '/catalog' },
  designer: {
    width: 1680,
    height: 950,
    url: `/projects/${store}/designer`,
    act: async (page) => {
      await page.locator('.canvas [data-id]').filter({ hasText: 'Orders' }).first().click();
      await page.waitForTimeout(600);
    },
  },
  'designer-dark': { url: `/projects/${store}/designer`, theme: 'dark', width: 1680, height: 950 },
  analysis: { url: `/projects/${legacy}/analysis` },
  score: { url: `/projects/${legacy}/score` },
  simulation: {
    url: `/projects/${store}/simulation`,
    theme: 'dark',
    act: async (page) => {
      await page.getByLabel('Name').fill('Orders database stops');
      await page.getByLabel(/^Duration/).fill('60');
      await page.getByLabel('Component', { exact: true }).selectOption({ label: 'Orders DB' });
      await page.getByLabel('At (s)').fill('10');
      await page.getByLabel('For (s)').fill('20');
      await page.getByLabel('Speed').selectOption('10');
      await page.getByRole('button', { name: 'Run simulation' }).click();
      await page.locator('.figures').first().waitFor();
      await page.waitForTimeout(500);
      const position = page.getByLabel('Position in the simulation');
      await position.waitFor();
      await page.waitForTimeout(7000);
      await position.fill('22');
      await page.waitForTimeout(500);
    },
  },
  capacity: { url: `/projects/${store}/capacity` },
  costs: { url: `/projects/${store}/costs` },
  versions: { url: `/projects/${legacy}/versions` },
  decisions: { url: `/projects/${legacy}/decisions`, act: (page) => page.locator('.list button, .list a').first().click() },
  code: { url: `/projects/${store}/code` },
  // Asks the real model when the AI is on; otherwise shows how the page explains that it is off.
  advisor: {
    url: `/projects/${legacy}/advisor`,
    act: async (page) => {
      const question = page.getByRole('button', { name: /main risks/ });
      if (!(await question.isVisible())) return;
      const done = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/advisor'));
      await question.click();
      const send = page.getByRole('button', { name: 'Send' });
      if (await send.isEnabled()) await send.click();
      await (await done).finished();
      await page.waitForTimeout(800);
    },
  },
  settings: { url: '/settings' },
  mobile: { url: '/', width: 390, height: 844 },
};

const browser = await chromium.launch();
const errors = [];
const queue = Object.entries(shots).filter(([name]) => !only.length || only.includes(name));
const work = async () => {
  for (let next = queue.shift(); next; next = queue.shift()) {
    const [name, shot] = next;
    const context = await browser.newContext({
      viewport: { width: shot.width ?? 1440, height: shot.height ?? 900 },
      locale: 'en-US',
    });
    await context.addInitScript(
      ([theme, language]) => {
        localStorage.setItem('archstudio.theme', theme);
        localStorage.setItem('archstudio.language', language);
      },
      [shot.theme ?? 'light', shot.language ?? 'en-US'],
    );
    const page = await context.newPage();
    page.on('pageerror', (e) => errors.push(`${name}: ${e.message}`));
    page.on('console', (m) => m.type() === 'error' && errors.push(`${name}: ${m.text()}`));
    try {
      await page.goto(base + shot.url, { waitUntil: 'networkidle' });
      await page.waitForTimeout(800);
      await shot.act?.(page);
      await page.screenshot({ path: path.join(out, `${name}.png`) });
      console.log(name);
    } catch (e) {
      errors.push(`${name}: ${e.message.slice(0, 400)}`);
    }
    await context.close();
  }
};
await Promise.all([work(), work(), work(), work()]);
await browser.close();
if (errors.length) console.error(errors.join('\n'));
process.exitCode = errors.length ? 1 : 0;
