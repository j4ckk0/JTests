import { Component, inject, input } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ApiService, SavedTest } from '../api.service';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { ChatDraftService } from './chat-draft.service';

/**
 * The chat's Test mode: a saved test chosen among the site's and run as its JUnit test, in a JVM of its own; the run
 * opens, with each step's result and its bug report.
 */
@Component({
  selector: 'app-test-pane',
  imports: [RouterLink],
  template: `
    <div class="stack">
      <p class="muted">
        Runs a saved test as its JUnit test, in a JVM of its own, as CI would: a result for each step, the step that failed with a
        screenshot of the page, and a bug report to hand over.
      </p>
      <label class="field">
        The test to run
        <select [value]="chosenTest()" (change)="chosenTest.set(value($event))">
          <option value="">Choose a test…</option>
          @for (test of tests(); track test.name) {
            <option [value]="test.name">{{ test.name }}{{ test.lastStatus ? ' (last: ' + test.lastStatus + ')' : '' }}</option>
          }
        </select>
      </label>
      <label class="inline"><input type="checkbox" [checked]="watchRun()" (change)="watchRun.set($any($event.target).checked)" /> watch the browser, slowed down</label>
      <div class="row">
        <button type="button" (click)="runTest()" [disabled]="!!call.busy() || !chosenTest()">Run the test</button>
        <a routerLink="/runs">The runs</a>
      </div>
      @if (call.busy(); as doing) {
        <p class="busy" role="status">{{ doing }}</p>
      }
      @if (call.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
    </div>  `,
  styleUrl: './panes.css',
})
export class TestPane {
  /** The site's tests, to choose from. */
  readonly tests = input<SavedTest[]>([]);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly selection = inject(SiteSelectionService);
  private readonly draft = inject(ChatDraftService);
  protected readonly chosenTest = this.draft.chosenTest;
  protected readonly watchRun = this.draft.watchRun;
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;

  /** Runs the test chosen, and opens the run: a result for each step, the report. */
  protected runTest(): void {
    this.call.send('Starting the run…', this.api.startRun(this.selection.selectedId(), [this.chosenTest()], '', this.watchRun()), (run) =>
      void this.router.navigate(['/runs', run.id]),
    );
  }
}
