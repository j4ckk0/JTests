import { Injectable, inject, signal } from '@angular/core';
import { ApiService, SavedTest } from '../api.service';
import { ViewCall } from '../shared/view-call';

/** The site's tests as Tests lists them, and the test shown beside the list: what File ▸ Export tests… starts with. */
@Injectable()
export class TestsState {
  private readonly api = inject(ApiService);
  readonly tests = signal<SavedTest[]>([]);
  /** The test shown beside the list, while one is. */
  readonly shown = signal<string | undefined>(undefined);
  readonly call = new ViewCall();

  load(site: string): void {
    this.call.send('common.loading', this.api.tests(site), (tests) => this.tests.set(tests));
  }
}
