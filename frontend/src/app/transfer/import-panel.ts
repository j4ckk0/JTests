import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { TextPipe, TextsService } from '@jtools/web';
import { ApiService, ImportAction, ImportChoices, ImportReport } from '../api.service';
import { LocalTime } from '../shared/local-time';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** A JTests file chosen to import: its name, and its text as the browser read it. */
export interface ChosenFile {
  name: string;
  text: string;
}

/**
 * What the import does with a test or a suite, said before it or once done: keys of the page's texts, one set for each,
 * for French says them in the gender of the noun (« ajouté », « ajoutée »).
 */
const TEST_TO_DO: Record<ImportAction, string> = { add: 'import.testAdd', replace: 'import.testReplace', skip: 'import.testSkip' };
const TEST_DONE: Record<ImportAction, string> = { add: 'import.testAdded', replace: 'import.testReplaced', skip: 'import.testSkipped' };
const SUITE_TO_DO: Record<ImportAction, string> = { add: 'import.suiteAdd', replace: 'import.suiteReplace', skip: 'import.suiteSkip' };
const SUITE_DONE: Record<ImportAction, string> = { add: 'import.suiteAdded', replace: 'import.suiteReplaced', skip: 'import.suiteSkipped' };

/**
 * A JTests file imported into the site worked on: first what the server says the import would do — each test new
 * or already on the site, Java written by hand, each suite —, again whenever a choice changes; then the import, and
 * what it did. Java written by hand is imported only once the user says they trust where the file comes from. The
 * choices wait while the server answers, so that the preview shown is always the one the import does.
 */
@Component({
  selector: 'app-import-panel',
  imports: [LocalTime, TextPipe],
  template: `
    <section class="stack" [attr.aria-label]="'import.panelLabel' | t">
      <h3>
        {{ (done() ? 'import.headingImported' : 'import.headingImport') | t: file().name }}
        <span class="muted">{{ 'import.into' | t: selection.site()?.name }}</span>
      </h3>
      @if (report(); as report) {
        <p class="muted">
          {{ report.exportedAt ? ('import.exportedFromAt' | t: origin(report) : (report.jtests || '?') : (report.exportedAt | localTime)) : ('import.exportedFrom' | t: origin(report) : (report.jtests || '?')) }}
          {{ 'import.asPlan' | t }}
        </p>
        <table class="list">
          <thead>
            <tr>
              <th>{{ 'import.test' | t }}</th>
              <th>{{ 'import.whatItIs' | t }}</th>
              <th>{{ 'import.thisSite' | t }}</th>
              <th>{{ 'import.import' | t }}</th>
            </tr>
          </thead>
          <tbody>
            @for (test of report.tests; track test.name) {
              <tr>
                <td>{{ test.name }}</td>
                <td>
                  @if (test.handWritten) {
                    <span class="badge failed">{{ 'import.handWritten' | t }}</span>
                    <span class="muted">{{ test.note }}</span>
                  } @else {
                    {{ test.request }}
                  }
                </td>
                <td>{{ (test.exists ? 'import.testExists' : 'import.testNew') | t }}</td>
                <td>
                  <span class="badge {{ test.action }}">{{ (done() ? TEST_DONE : TEST_TO_DO)[test.action] | t }}</span>
                  <span class="muted">{{ test.reason }}</span>
                </td>
              </tr>
            }
          </tbody>
        </table>
        @if (report.suites.length) {
          <table class="list">
            <thead>
              <tr>
                <th>{{ 'import.suite' | t }}</th>
                <th>{{ 'import.itsTests' | t }}</th>
                <th>{{ 'import.thisSite' | t }}</th>
                <th>{{ 'import.import' | t }}</th>
              </tr>
            </thead>
            <tbody>
              @for (suite of report.suites; track suite.name) {
                <tr>
                  <td>
                    {{ suite.name }} <span class="muted">{{ suite.title }}</span>
                  </td>
                  <td>{{ suite.tests.join(', ') }}</td>
                  <td>{{ (suite.exists ? 'import.suiteExists' : 'import.suiteNew') | t }}</td>
                  <td>
                    <span class="badge {{ suite.action }}">{{ (done() ? SUITE_DONE : SUITE_TO_DO)[suite.action] | t }}</span>
                    <span class="muted">{{ suite.reason }}</span>
                  </td>
                </tr>
              }
            </tbody>
          </table>
        }
        @if (!done()) {
          <label class="inline">
            <input
              type="checkbox"
              [checked]="replace()"
              [disabled]="busy()"
              (change)="choose($any($event.target).checked, trust())"
            />
            {{ 'import.replace' | t }}
          </label>
          @if (report.handWritten) {
            <label class="inline notice">
              <input
                type="checkbox"
                [checked]="trust()"
                [disabled]="busy()"
                (change)="choose(replace(), $any($event.target).checked)"
              />
              {{ 'import.trust' | t }}
            </label>
          }
          <div class="row">
            <button type="button" (click)="importFile()" [disabled]="busy() || !importable()">{{ 'import.import' | t }}</button>
          </div>
        }
      }
      @if (call.busy(); as doing) {
        <p class="busy" role="status">{{ doing | t }}</p>
      }
      @if (call.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
    </section>
  `,
  styles: `
    .badge.add {
      background: var(--ok-fill);
      color: var(--ok-text);
    }
    .badge.replace {
      background: var(--accent);
      color: #fff;
    }
  `,
})
export class ImportPanel {
  readonly file = input.required<ChosenFile>();
  /** The import is done: the site's tests are to be read again. */
  readonly imported = output<void>();
  protected readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  private readonly texts = inject(TextsService);
  protected readonly call = new ViewCall();
  protected readonly TEST_TO_DO = TEST_TO_DO;
  protected readonly TEST_DONE = TEST_DONE;
  protected readonly SUITE_TO_DO = SUITE_TO_DO;
  protected readonly SUITE_DONE = SUITE_DONE;
  /** Waiting for the server: a preview, or the import itself, which closing the dialog would lose. */
  readonly busy = computed(() => !!this.call.busy());
  protected readonly report = signal<ImportReport | undefined>(undefined);
  protected readonly replace = signal(false);
  protected readonly trust = signal(false);
  protected readonly done = signal(false);
  /** The choices the preview shown was made for: the import waits until they are the ones ticked. */
  private readonly previewed = signal<ImportChoices | undefined>(undefined);
  /** Whether the preview shown is the one for the choices ticked, and leaves something for the import to do. */
  protected readonly importable = computed(() => {
    const previewed = this.previewed();
    const ticked = this.choices();
    return (
      !!previewed &&
      previewed.replace === ticked.replace &&
      previewed.trustHandWritten === ticked.trustHandWritten &&
      [...(this.report()?.tests ?? []), ...(this.report()?.suites ?? [])].some((item) => item.action !== 'skip')
    );
  });

  constructor() {
    // a file chosen: its preview, with no name replaced and no code written by hand trusted
    effect(() => {
      this.file();
      untracked(() => {
        this.report.set(undefined);
        this.previewed.set(undefined);
        this.done.set(false);
        this.choose(false, false);
      });
    });
  }

  /** The user's choices, and the preview the server gives for them. */
  protected choose(replace: boolean, trust: boolean): void {
    this.replace.set(replace);
    this.trust.set(trust);
    const asked = this.choices();
    this.call.send('import.reading', this.api.previewImport(this.selection.selectedId(), this.file().text, asked), (report) => {
      this.report.set(report);
      this.previewed.set(asked);
    });
  }

  protected importFile(): void {
    this.call.send(
      'import.importing',
      this.api.importTests(this.selection.selectedId(), this.file().text, this.choices()),
      (report) => {
        this.report.set(report);
        this.done.set(true);
        this.imported.emit();
      },
    );
  }

  /** Where the file was exported from: its site's name, else "a site" in the page's language, with its address. */
  protected origin(report: ImportReport): string {
    const site = report.fromSite || this.texts.t('import.aSite');
    return report.fromUrl ? `${site} (${report.fromUrl})` : site;
  }

  private choices(): ImportChoices {
    return { replace: this.replace(), trustHandWritten: this.trust() };
  }
}
