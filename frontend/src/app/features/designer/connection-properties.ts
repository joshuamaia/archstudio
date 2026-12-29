import type { PropertyDefinition } from '../../core/api/models';

const definition = (
  key: string,
  kind: PropertyDefinition['kind'],
  unit: string | null = null,
  max: number | null = null,
): PropertyDefinition => ({
  key,
  group: 'connection',
  kind,
  unit,
  min: kind === 'BOOLEAN' ? null : 0,
  max,
  options: [],
});

/** Properties of a connection that the engines understand. */
export const CONNECTION_PROPERTIES: PropertyDefinition[] = [
  definition('latencyMs', 'NUMBER', 'ms', 3_600_000),
  definition('timeoutMs', 'NUMBER', 'ms', 3_600_000),
  definition('retryAttempts', 'INTEGER', null, 20),
  definition('backoffMs', 'NUMBER', 'ms', 600_000),
  definition('backoffJitter', 'BOOLEAN'),
  definition('circuitBreaker', 'BOOLEAN'),
  definition('fallback', 'BOOLEAN'),
  definition('bulkhead', 'BOOLEAN'),
  definition('bulkheadShare', 'NUMBER', '0-1', 1),
  definition('deadLetterQueue', 'BOOLEAN'),
  definition('encrypted', 'BOOLEAN'),
  definition('callsPerRequest', 'NUMBER', null, 1000),
  definition('trafficRps', 'NUMBER', 'req/s', 100_000_000),
];
