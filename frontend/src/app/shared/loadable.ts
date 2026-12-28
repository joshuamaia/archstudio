import { signal } from '@angular/core';
import { Observable, Subscription } from 'rxjs';
import { Problem } from '../core/http/problem';

/** State of something that comes from the server. A new load cancels the previous one and keeps the old data visible. */
export class Loadable<T> {
  readonly data = signal<T | undefined>(undefined);
  readonly loading = signal(false);
  readonly error = signal<Problem | null>(null);
  private subscription?: Subscription;
  private source?: Observable<T>;

  load(source: Observable<T>, done?: (value: T) => void): void {
    this.source = source;
    this.subscription?.unsubscribe();
    this.loading.set(true);
    this.error.set(null);
    this.subscription = source.subscribe({
      next: (value) => {
        this.data.set(value);
        this.loading.set(false);
        done?.(value);
      },
      error: (error: unknown) => {
        this.error.set(Problem.from(error));
        this.loading.set(false);
      },
    });
  }

  retry(): void {
    if (this.source) {
      this.load(this.source);
    }
  }
}
