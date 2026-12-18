import { Injectable, computed, inject, signal } from '@angular/core';
import { ApiService, BuildState, DemosState, SavedTest } from '../api.service';
import { ViewCall } from '../shared/view-call';

/**
 * What the Demos view's list and the demo chosen beside it share: the movies, the conversion, the site's tests, and
 * the demo being filmed — played by Build's session, whose state says how far it is and how its movie goes.
 */
@Injectable({ providedIn: 'root' })
export class DemosService {
  private readonly api = inject(ApiService);
  readonly state = signal<DemosState | undefined>(undefined);
  /** The site's tests: a movie of one of them is marked, and a new demo films one. */
  readonly tests = signal<SavedTest[]>([]);
  readonly call = new ViewCall();
  /** Build's session as last read: its demo and that demo's movie. */
  readonly session = signal<BuildState | undefined>(undefined);
  /** A demo filmed now, or its movie being written: the session is read again until it is written. */
  readonly filming = computed(() => ['filming', 'writing'].includes(this.session()?.movie?.status ?? ''));
  /** The movie a demo filmed here has just written: the new demo's page opens it. */
  readonly written = signal('');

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

  /** Reads Build's session again: how far the demo filmed is. */
  readSession(): void {
    this.api.buildState().subscribe({ next: (state) => this.showSession(state), error: () => undefined });
  }

  /**
   * Build's session as it is now. A movie written comes into the list, and its line is put away from the session:
   * the list holds it from then on.
   */
  showSession(state: BuildState): void {
    this.session.set(state);
    const movie = state.movie;
    if (movie?.status !== 'written') return;
    this.written.set(movie.fileName);
    this.load();
    this.api.forgetMovie().subscribe({ next: (now) => this.session.set(now), error: () => undefined });
  }
}
