import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Problem } from '../http/problem';
import { I18n } from '../i18n/i18n';

export interface ServerEvent {
  name: string;
  data: unknown;
}

/** Incremental parser of the text/event-stream format. Chunks may end anywhere, even inside a line. */
export class EventStreamParser {
  private buffer = '';

  push(chunk: string): ServerEvent[] {
    this.buffer += chunk.replace(/\r/g, '');
    const events: ServerEvent[] = [];
    let end: number;
    while ((end = this.buffer.indexOf('\n\n')) >= 0) {
      const event = EventStreamParser.parse(this.buffer.slice(0, end));
      this.buffer = this.buffer.slice(end + 2);
      if (event) {
        events.push(event);
      }
    }
    return events;
  }

  private static parse(block: string): ServerEvent | null {
    let name = 'message';
    const data: string[] = [];
    for (const line of block.split('\n')) {
      if (line.startsWith('event:')) {
        name = line.slice(6).trim();
      } else if (line.startsWith('data:')) {
        data.push(line.slice(5).replace(/^ /, ''));
      }
    }
    return data.length ? { name, data: JSON.parse(data.join('\n')) } : null;
  }
}

/** Server-Sent Events over POST, which the native EventSource does not support. Unsubscribing closes the connection. */
@Injectable({ providedIn: 'root' })
export class EventStream {
  private readonly i18n = inject(I18n);

  post(url: string, body: unknown): Observable<ServerEvent> {
    return new Observable((subscriber) => {
      const controller = new AbortController();
      const read = async () => {
        const response = await fetch(url, {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            Accept: 'text/event-stream',
            'Accept-Language': this.i18n.language(),
          },
          body: JSON.stringify(body ?? {}),
          signal: controller.signal,
        });
        if (!response.ok || !response.body) {
          throw Problem.fromBody(response.status, await response.text());
        }
        const parser = new EventStreamParser();
        const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
        for (;;) {
          const { done, value } = await reader.read();
          if (done) {
            break;
          }
          for (const event of parser.push(value)) {
            if (event.name === 'error') {
              throw Problem.fromBody(500, event.data);
            }
            subscriber.next(event);
          }
        }
        subscriber.complete();
      };
      read().catch((error: unknown) => {
        if (!controller.signal.aborted) {
          subscriber.error(
            error instanceof TypeError
              ? new Problem(0, 'offline', error.message)
              : Problem.from(error),
          );
        }
      });
      return () => controller.abort();
    });
  }
}
