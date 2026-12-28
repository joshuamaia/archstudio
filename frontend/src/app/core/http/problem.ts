import { HttpErrorResponse } from '@angular/common/http';

/** Failure reported by the API as Problem Details (RFC 9457), or by the network. */
export class Problem extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    detail: string,
    readonly fields: { field: string; message: string }[] = [],
    readonly correlationId?: string,
  ) {
    super(detail);
  }

  static from(error: unknown): Problem {
    if (error instanceof Problem) {
      return error;
    }
    if (error instanceof HttpErrorResponse) {
      if (error.status === 0) {
        return new Problem(0, 'offline', 'The server is not reachable');
      }
      return Problem.fromBody(error.status, error.error);
    }
    return new Problem(
      -1,
      'internal-error',
      error instanceof Error ? error.message : 'Unexpected error',
    );
  }

  static fromBody(status: number, body: unknown): Problem {
    let content = body;
    if (typeof body === 'string') {
      try {
        content = JSON.parse(body);
      } catch {
        content = null;
      }
    }
    const p = (content ?? {}) as Record<string, unknown>;
    return new Problem(
      status,
      typeof p['code'] === 'string'
        ? p['code']
        : status >= 500
          ? 'internal-error'
          : 'invalid-request',
      typeof p['detail'] === 'string' ? p['detail'] : 'Unexpected error',
      Array.isArray(p['errors']) ? (p['errors'] as Problem['fields']) : [],
      typeof p['correlationId'] === 'string' ? p['correlationId'] : undefined,
    );
  }
}
