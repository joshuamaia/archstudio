// Measures the running containers: node scripts/measure.mjs [base url]
// Creates one project, deletes it at the end and prints Markdown. Takes about a minute.
import { execFileSync } from 'node:child_process';

const base = process.argv[2] ?? 'http://127.0.0.1:8090';
const headers = { 'content-type': 'application/json' };
const docker = (...args) => execFileSync('docker', args, { encoding: 'utf8' }).trim();
const api = async (method, path, body) => {
  const r = await fetch(`${base}/api/v1${path}`, { method, headers, body: body && JSON.stringify(body) });
  const text = await r.text();
  if (!r.ok) throw new Error(`${method} ${path}: ${r.status} ${text.slice(0, 300)}`);
  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
};
const memory = (when) => {
  const lines = docker('stats', '--no-stream', '--format', '{{.Name}}|{{.MemUsage}}|{{.CPUPerc}}').split('\n');
  for (const line of lines.filter((l) => /^archstudio-(backend|frontend|postgres)-/.test(l)).sort())
    console.log(`| ${when} | ${line.replaceAll('|', ' | ')} |`);
};
const rows = [];
async function time(name, runs, work) {
  await work(); // Not counted: the first call loads classes and fills caches.
  const ms = [];
  for (let i = 0; i < runs; i++) {
    const start = performance.now();
    await work();
    ms.push(performance.now() - start);
  }
  ms.sort((a, b) => a - b);
  const at = (q) => ms[Math.min(ms.length - 1, Math.ceil(q * ms.length) - 1)].toFixed(1);
  rows.push(`| ${name} | ${runs} | ${at(0.5)} | ${at(0.95)} | ${ms.at(-1).toFixed(1)} |`);
}

/** A layered model: every service calls two of the next layer. */
function model(components) {
  const id = (n) => `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`;
  const width = 10;
  const nodes = Array.from({ length: components }, (_, i) => ({
    id: id(i + 1), type: 'MICROSERVICE', name: `Service ${i + 1}`, description: '', groupId: null,
    x: (i % width) * 240, y: Math.floor(i / width) * 140,
    properties: { replicas: 2, capacityRps: 500, latencyMs: 10 },
  }));
  const edges = [];
  for (let i = 0; i + width < components; i++)
    for (const step of [0, 1])
      edges.push({
        id: id(10_000 + edges.length), sourceId: id(i + 1),
        targetId: id(Math.floor(i / width + 1) * width + ((i + step) % width) + 1 > components ? components : Math.floor(i / width + 1) * width + ((i + step) % width) + 1),
        protocol: 'REST', async: false, label: '', properties: { timeoutMs: 1000 },
      });
  return { components: nodes, connections: edges, groups: [] };
}

console.log('| Moment | Container | Memory / limit | CPU |\n|---|---|---|---|');
memory('idle');
const { id } = await api('POST', '/projects', {
  name: 'Measurement', description: '', category: 'Test', tags: [], requirements: '', templateId: 'ecommerce',
});
try {
  const simulate = (seconds) => () =>
    api('POST', `/projects/${id}/simulations`, {
      name: 'm',
      config: { durationSeconds: seconds, baseRps: 200, seed: 1, jitterPercent: 5, retriesEnabled: true, circuitBreakersEnabled: true, fallbacksEnabled: true, faults: [] },
    }).then((r) => {
      if (!String(r).includes('completed')) throw new Error(String(r).slice(-300));
    });
  const capacity = () =>
    api('POST', `/projects/${id}/capacity-plans/preview`, { parameters: { requestsPerSecond: 300, processingTimeMs: 50, consumerRate: 50, targetUtilization: 0.7, horizonMonths: 12 } });
  const small = await api('GET', `/projects/${id}/architecture`);
  const suite = async (label) => {
    await time(`Load architecture, ${label}`, 100, () => api('GET', `/projects/${id}/architecture`));
    await time(`Analysis and score, ${label}`, 60, () => api('POST', `/projects/${id}/analysis`));
    await time(`Capacity preview, ${label}`, 100, capacity);
    await time(`Simulation of 60 s with all frames, ${label}`, 30, simulate(60));
    await time(`Dependencies and indicators, ${label}`, 60, () => api('GET', `/projects/${id}/resilience`));
    const { components } = await api('GET', `/projects/${id}/architecture`);
    const fault = { type: 'COMPONENT_DOWN', componentId: (components.find((c) => c.type === 'POSTGRESQL') ?? components.at(-1)).id, atSecond: 10, durationSeconds: 25, magnitude: 0 };
    const config = { durationSeconds: 60, baseRps: 200, seed: 1, jitterPercent: 5, retriesEnabled: true, circuitBreakersEnabled: true, fallbacksEnabled: true, explicitPatterns: true, faults: [fault] };
    const side = (withoutMechanisms) => ({ versionId: null, withoutMechanisms, policies: [] });
    await time(`Comparison under the same failure, ${label}`, 20, () =>
      api('POST', `/projects/${id}/resilience/comparisons`, { name: 'm', config, left: side(true), right: side(false) }));
    await time(`Evaluation of the decisions, ${label}`, 30, () => api('POST', `/projects/${id}/governance/evaluations`));
    await time(`Traceability matrix, ${label}`, 60, () => api('GET', `/projects/${id}/governance/matrix`));
    await time(`Simulation of 1800 s with all frames, ${label}`, 5, simulate(1800));
  };
  for (let i = 0; i < 20; i++)
    await api('POST', `/projects/${id}/decisions`, {
      title: `Decision ${i}`, status: 'PROPOSED', decision: 'Measured', componentIds: [small.components[i % small.components.length].id],
      relatedIds: [], alternatives: [], revision: 0, aiSuggested: false, links: [], owners: [],
      triggers: [{ type: 'INSTANCES', operator: 'GT', value: '5', severity: 'LOW', strict: false, note: '' }],
    });
  await suite(`${small.components.length} components`);
  const large = model(300);
  await api('PUT', `/projects/${id}/architecture`, { revision: small.revision, ...large });
  await suite(`300 components, ${large.connections.length} connections`);
  memory('after the requests');
} finally {
  await api('DELETE', `/projects/${id}`);
}
console.log('\n| Operation | Samples | Median ms | p95 ms | Max ms |\n|---|---|---|---|---|');
console.log(rows.join('\n'));
console.log('\n| Image | Size |\n|---|---|');
for (const image of ['archstudio-frontend', 'archstudio-backend', 'postgres:18-alpine'])
  console.log(`| ${image} | ${docker('images', '--format', '{{.Size}}', image)} |`);
