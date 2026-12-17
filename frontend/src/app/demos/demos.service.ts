import { Injectable, inject, signal } from '@angular/core';
import { ApiService, DemosState, SavedTest } from '../api.service';
import { ViewCall } from '../shared/view-call';

/** What the Demos view's list and the demo chosen beside it share: the movies, the conversion, the site's tests. */
@Injectable({ providedIn: 'root' })
export class DemosService {
  private readonly api = inject(ApiService);
  readonly state = signal<DemosState | undefined>(undefined);
  /** The site's tests: a movie of one of them is marked, and a new demo films one. */
  readonly tests = signal<SavedTest[]>([]);
  readonly call = new ViewCall();

  load(): void {
    this.api.demos().subscribe({ next: (state) => this.state.set(state), error: (error) => this.call.fail(error) });
  }

  loadTests(site: string): void {
    if (!site) {
      this.tests.set([]);
      return;
    }
    this.api.tests(site).subscribe({ next: (tests) => this.tests.set(tests), error: () => this.tests.set([]) });
  }
}
