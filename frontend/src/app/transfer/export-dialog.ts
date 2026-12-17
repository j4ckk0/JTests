import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TextPipe, TextsService } from '@jtools/web';
import { ApiService, ExportFormat, RunnableExport, SavedTest, TestSuite } from '../api.service';
import { Dialog } from '../shared/dialog';
import { DialogsService } from '../shared/dialogs.service';
import { downloadFrom, saveDownload } from '../shared/download';
import { megabytes } from '../shared/file-size';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** The formats an export offers, each with what it is for: keys of the page's texts. */
const FORMATS: { format: ExportFormat; name: string; what: string }[] = [
  { format: 'jtests', name: 'export.jtests', what: 'export.jtestsWhat' },
  { format: 'maven', name: 'export.maven', what: 'export.mavenWhat' },
  { format: 'gradle', name: 'export.gradle', what: 'export.gradleWhat' },
  { format: 'playwright', name: 'export.playwright', what: 'export.playwrightWhat' },
  { format: 'runnable', name: 'export.runnable', what: 'export.runnableWhat' },
];

/**
 * File ▸ Export tests…, and each view's Export…: the site's suites and tests to export, those the view had chosen
 * ticked, and the format. A JTests file or a project is downloaded at once; a ready-to-run suite is written by the
 * server first — a minute or so, the dialog held open meanwhile —, then the browser downloads it from there.
 */
@Component({
  selector: 'app-export-dialog',
  imports: [Dialog, RouterLink, TextPipe, TextCountPipe],
  template: `
    <app-dialog [title]="'export.title' | t" [wide]="true" [locked]="!!call.busy()" (closed)="dialogs.close()">
      @if (selection.site(); as site) {
        <p class="muted">{{ 'export.from' | t: site.name }}</p>
        <div class="grid">
          <fieldset class="choices">
            <legend>{{ 'export.suites' | t }}</legend>
            @for (suite of suites(); track suite.name) {
              <label class="inline">
                <input type="checkbox" [checked]="chosenSuites().includes(suite.name)" (change)="toggleSuite(suite.name, ticked($event))" />
                <span><strong>{{ suite.name }}</strong> <span class="muted">{{ suite.title }} · {{ 'export.testCount' | tn: suite.tests.length }}</span></span>
              </label>
            } @empty {
              <span class="muted">{{ 'export.noSuite' | t }}</span>
            }
          </fieldset>
          <fieldset class="choices">
            <legend>{{ 'export.tests' | t }}</legend>
            @for (test of tests(); track test.name) {
              <label class="inline">
                <input type="checkbox" [checked]="chosenTests().includes(test.name)" (change)="toggleTest(test.name, ticked($event))" />
                <span><strong>{{ test.name }}</strong> <span class="muted">{{ test.writtenByHand ? ('export.writtenByHand' | t) : test.request }}</span></span>
              </label>
            } @empty {
              <span class="muted">{{ 'export.noTest' | t }}</span>
            }
          </fieldset>
        </div>
        <fieldset class="choices">
          <legend>{{ 'export.as' | t }}</legend>
          @for (one of formats; track one.format) {
            <label class="inline">
              <input type="radio" name="export-format" [value]="one.format" [checked]="format() === one.format" (change)="format.set(one.format)" />
              <span><strong>{{ one.name | t }}</strong> <span class="muted">{{ one.what | t }}</span></span>
            </label>
          }
        </fieldset>
        @if (call.busy(); as doing) {
          <p class="busy" role="status">{{ doing | t }}</p>
        }
        @if (call.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
        @if (written(); as runnable) {
          <p class="muted" role="status">
            {{ 'export.writtenTo' | t }} <code>{{ runnable.file }}</code> {{ 'export.writtenSize' | t: megabytes(runnable.size) }}
            <a [href]="api.exportedFileUrl(runnable.fileName)" [download]="runnable.fileName">{{ 'export.downloadAgain' | t }}</a>
          </p>
        }
        <div class="row end">
          <button type="button" (click)="export()" [disabled]="!!call.busy() || !anything()">{{ exportLabel() }}</button>
          <button type="button" class="secondary" (click)="dialogs.close()" [disabled]="!!call.busy()">{{ 'common.close' | t }}</button>
        </div>
      } @else {
        <p>{{ 'export.addSiteFirst' | t }} <a routerLink="/sites" (click)="dialogs.close()">{{ 'export.sites' | t }}</a>.</p>
      }
    </app-dialog>
  `,
})
export class ExportDialog {
  protected readonly api = inject(ApiService);
  protected readonly dialogs = inject(DialogsService);
  protected readonly selection = inject(SiteSelectionService);
  private readonly texts = inject(TextsService);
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
  /** The button's words, with what it exports: "Export 1 suite and 2 tests", in the page's language. */
  protected readonly exportLabel = computed(() => {
    const suites = this.chosenSuites().length;
    const tests = this.chosenTests().length;
    if (suites && tests) return this.texts.t('export.exportBoth', this.texts.tn('export.suiteCount', suites), this.texts.tn('export.testCount', tests));
    if (suites) return this.texts.t('export.exportWhat', this.texts.tn('export.suiteCount', suites));
    if (tests) return this.texts.t('export.exportWhat', this.texts.tn('export.testCount', tests));
    return this.texts.t('export.export');
  });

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

  protected ticked(event: Event): boolean {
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
        'export.writing',
        this.api.exportRunnable(site, this.chosenTests(), this.chosenSuites()),
        (runnable) => {
          this.written.set(runnable);
          downloadFrom(this.api.exportedFileUrl(runnable.fileName), runnable.fileName);
        },
      );
      return;
    }
    this.call.send('export.exporting', this.api.exportTests(site, this.chosenTests(), this.chosenSuites(), this.format()), saveDownload);
  }

  protected megabytes(bytes: number): string {
    return megabytes(bytes, 0);
  }
}
