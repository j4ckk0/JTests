import { signal } from '@angular/core';
import { apiErrorMessage } from '@jtools/web';
import { Observable } from 'rxjs';

/**
 * One view's calls to the server: what it is doing — "Running…" while the buttons wait — and why the last call was
 * refused, as a sentence. Every view has one.
 */
export class ViewCall {
  readonly busy = signal<string | undefined>(undefined);
  readonly error = signal<string | undefined>(undefined);

  send<T>(doing: string, request: Observable<T>, then?: (answer: T) => void): void {
    this.busy.set(doing);
    this.error.set(undefined);
    request.subscribe({
      next: (answer) => {
        this.busy.set(undefined);
        then?.(answer);
      },
      error: (error) => this.fail(error),
    });
  }

  fail(error: unknown): void {
    this.busy.set(undefined);
    this.error.set(apiErrorMessage(error));
  }
}

/** What an input, a textarea or a select holds after an event. */
export function valueOf(event: Event): string {
  return (event.target as HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement).value;
}
