import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiService, ExportFormat, RunnableExport, SavedTest, TestSuite } from '../api.service';
import { Dialog } from '../shared/dialog';
import { DialogsService } from '../shared/dialogs.service';
import { downloadFrom, saveDownload } from '../shared/download';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** The formats an export offers, each with what it is for. */
const FORMATS: { format: ExportFormat; name: string; what: string }[] = [
  { format: 'jtests', name: 'JTests file', what: 'to import into another JTests: readable JSON, never a login' },
  { format: 'maven', name: 'Maven project', what: 'to open in IntelliJ IDEA or Eclipse, or run with mvn test' },
  { format: 'gradle', name: 'Gradle project', what: 'the same, run with gradle test' },
  {
    format: 'playwright',
    name: 'Playwright Test project (TypeScript)',
    what: 'run with npx playwright test: the tests JTests wrote from their plan, not Java written or edited by hand',
  },
  {
    format: 'runnable',
    name: "Ready-to-run suite (this computer's platform)",
    what: 'compiled, with a Java runtime and Node.js: runs where nothing is installed but Chrome or Edge',
  },
];

/**
 * File ▸ Export tests…, and each view's Export…: the site's suites and tests to export, those the view had chosen
 * ticked, and the format. A JTests file or a project is downloaded at once; a ready-to-run suite is written by the
 * server first — a minute or so, the dialog held open meanwhile —, then the browser downloads it from there.
 */
@Component({
  selector: 'app-export-dialog',
  imports: [Dialog, RouterLink],
  template: `
    <app-dialog title="Export tests" [wide]="true" [locked]="!!call.busy()" (closed)="dialogs.close()">
      @if (selection.site(); as site) {
        <p class="muted">From {{ site.name }}. A suite's tests go with it.</p>
        <div class="grid">
          <fieldset class="choices">
            <legend>Suites</legend>
            @for (suite of suites(); track suite.name) {
              <label class="inline">
                <input type="checkbox" [checked]="chosenSuites().includes(suite.name)" (change)="toggleSuite(suite.name, checked($event))" />
                <span><strong>{{ suite.name }}</strong> <span class="muted">{{ suite.title }} · {{ suite.tests.length }} test{{ suite.tests.length === 1 ? '' : 's' }}</span></span>
              </label>
            } @empty {
              <span class="muted">No suite.</span>
            }
          </fieldset>
          <fieldset class="choices">
            <legend>Tests</legend>
            @for (test of tests(); track test.name) {
              <label class="inline">
                <input type="checkbox" [checked]="chosenTests().includes(test.name)" (change)="toggleTest(test.name, checked($event))" />
                <span><strong>{{ test.name }}</strong> <span class="muted">{{ test.writtenByHand ? 'written by hand' : test.request }}</span></span>
              </label>
            } @empty {
              <span class="muted">No test yet.</span>
            }
          </fieldset>
        </div>
        <fieldset class="choices">
          <legend>As</legend>
          @for (one of formats; track one.format) {
            <label class="inline">
              <input type="radio" name="export-format" [value]="one.format" [checked]="format() === one.format" (change)="format.set(one.format)" />
              <span><strong>{{ one.name }}</strong> <span class="muted">{{ one.what }}</span></span>
            </label>
          }
        </fieldset>
        @if (call.busy(); as doing) {
          <p class="busy" role="status">{{ doing }}</p>
        }
        @if (call.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
        @if (written(); as runnable) {
          <p class="muted" role="status">
            Written to <code>{{ runnable.file }}</code> ({{ megabytes(runnable.size) }} MB):
            <a [href]="api.exportedFileUrl(runnable.fileName)" [download]="runnable.fileName">download it again</a>
          </p>
        }
        <div class="row end">
          <button type="button" (click)="export()" [disabled]="!!call.busy() || !anything()">Export {{ what() }}</button>
          <button type="button" class="secondary" (click)="dialogs.close()" [disabled]="!!call.busy()">Close</button>
        </div>
      } @else {
        <p>Add the site to test first, in <a routerLink="/sites" (click)="dialogs.close()">Sites</a>.</p>
      }
    </app-dialog>
  `,
})
export class ExportDialog {
  protected readonly api = inject(ApiService);
  protected readonly dialogs = inject(DialogsService);
  protected readonly selection = inject(SiteSelectionService);
  protected readonly call = new ViewCall();
  protected readonly formats = FORMATS;
  protected readonly tests = signal<SavedTest[]>([]);
  protected readonly suites = signal<TestSuite[]>([]);
  protected readonly chosenTests = signal<string[]>([]);
  protected readonly chosenSuites = signal<string[]>([]);
  protected readonly format = signal<ExportFormat>('jtests');
  /** The ready-to-run suite written: where it is, to say it and download it again. */
  protected readonly written = signal<RunnableExport | undefined>(undefined);
  protected readonly anything = computed(() => this.chosenTests().length + this.chosenSuites().length > 0);
  /** What the button exports: "1 suite and 2 tests". */
  protected readonly what = computed(() =>
    [count(this.chosenSuites().length, 'suite'), count(this.chosenTests().length, 'test')].filter((part) => part).join(' and '),
  );

  constructor() {
    const open = this.dialogs.open();
    const asked = open?.kind === 'export' ? open.chosen : { tests: [], suites: [] };
    const site = this.selection.selectedId();
    if (!site) return;
    // what the view had chosen, of what the site has
    this.api.tests(site).subscribe({
      next: (tests) => {
        this.tests.set(tests);
        this.chosenTests.set(asked.tests.filter((name) => tests.some((test) => test.name === name)));
      },
      error: (error) => this.call.fail(error),
    });
    this.api.suites(site).subscribe({
      next: (suites) => {
        this.suites.set(suites);
        this.chosenSuites.set(asked.suites.filter((name) => suites.some((suite) => suite.name === name)));
      },
      error: (error) => this.call.fail(error),
    });
  }

  protected checked(event: Event): boolean {
    return (event.target as HTMLInputElement).checked;
  }

  protected toggleTest(name: string, on: boolean): void {
    this.chosenTests.update((names) => (on ? [...names, name] : names.filter((n) => n !== name)));
  }

  protected toggleSuite(name: string, on: boolean): void {
    this.chosenSuites.update((names) => (on ? [...names, name] : names.filter((n) => n !== name)));
  }

  protected export(): void {
    const site = this.selection.selectedId();
    this.written.set(undefined);
    if (this.format() === 'runnable') {
      this.call.send(
        'Writing the ready-to-run suite… (a minute or so)',
        this.api.exportRunnable(site, this.chosenTests(), this.chosenSuites()),
        (runnable) => {
          this.written.set(runnable);
          downloadFrom(this.api.exportedFileUrl(runnable.fileName), runnable.fileName);
        },
      );
      return;
    }
    this.call.send('Exporting…', this.api.exportTests(site, this.chosenTests(), this.chosenSuites(), this.format()), saveDownload);
  }

  protected megabytes(bytes: number): string {
    return (bytes / 1_000_000).toFixed(0);
  }
}

function count(n: number, what: string): string {
  return n === 0 ? '' : `${n} ${what}${n === 1 ? '' : 's'}`;
}
