import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { ApiService, ImportAction, ImportReport } from '../api.service';
import { LocalTime } from '../shared/local-time';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** A JTests file chosen to import: its name, and its text as the browser read it. */
export interface ChosenFile {
  name: string;
  text: string;
}

/**
 * A JTests file imported into the site worked on: first what the server says the import would do — each test new
 * or already on the site, Java written by hand, each suite —, again whenever a choice changes; then the import, and
 * what it did. Java written by hand is imported only once the user says they trust where the file comes from.
 */
@Component({
  selector: 'app-import-panel',
  imports: [LocalTime],
  template: `
    <section class="panel stack" aria-label="Import a JTests file">
      <div class="row">
        <h2>
          {{ done() ? 'Imported' : 'Import' }} {{ file().name }}
          <span class="muted">into {{ selection.site()?.name }}</span>
        </h2>
        <span class="grow"></span>
        <button type="button" class="link" (click)="closed.emit()">Close</button>
      </div>
      @if (report(); as report) {
        <p class="muted">
          Exported from {{ report.fromSite || 'a site' }}
          @if (report.fromUrl) {
            ({{ report.fromUrl }})
          }
          by JTests {{ report.jtests || '?' }}
          @if (report.exportedAt) {
            , {{ report.exportedAt | localTime }}
          }
          . A test JTests wrote comes as its plan: JTests writes its Java for this site's address.
        </p>
        <table class="list">
          <thead>
            <tr>
              <th>Test</th>
              <th>What it is</th>
              <th>This site</th>
              <th>Import</th>
            </tr>
          </thead>
          <tbody>
            @for (test of report.tests; track test.name) {
              <tr>
                <td>{{ test.name }}</td>
                <td>
                  @if (test.handWritten) {
                    <span class="badge failed">Java written by hand</span>
                    <span class="muted">{{ test.note }}</span>
                  } @else {
                    {{ test.request }}
                  }
                </td>
                <td>{{ test.exists ? 'has one' : 'new' }}</td>
                <td>
                  <span class="badge {{ test.action }}">{{ words(test.action) }}</span>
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
                <th>Suite</th>
                <th>Its tests</th>
                <th>This site</th>
                <th>Import</th>
              </tr>
            </thead>
            <tbody>
              @for (suite of report.suites; track suite.name) {
                <tr>
                  <td>
                    {{ suite.name }} <span class="muted">{{ suite.title }}</span>
                  </td>
                  <td>{{ suite.tests.join(', ') }}</td>
                  <td>{{ suite.exists ? 'has one' : 'new' }}</td>
                  <td>
                    <span class="badge {{ suite.action }}">{{ words(suite.action) }}</span>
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
              (change)="choose($any($event.target).checked, trust())"
            />
            replace what this site has under the same names (else it is kept as it is)
          </label>
          @if (report.handWritten) {
            <label class="inline notice">
              <input
                type="checkbox"
                [checked]="trust()"
                (change)="choose(replace(), $any($event.target).checked)"
              />
              It contains code written by hand: it runs on this computer when the test runs — import
              it, I trust where it comes from
            </label>
          }
          <div class="row">
            <button
              type="button"
              (click)="importFile()"
              [disabled]="!!call.busy() || !anythingToImport()"
            >
              Import
            </button>
            <button type="button" class="secondary" (click)="closed.emit()">Cancel</button>
          </div>
        }
      }
      @if (call.busy(); as doing) {
        <p class="busy" role="status">{{ doing }}</p>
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
  readonly closed = output<void>();
  protected readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  protected readonly call = new ViewCall();
  protected readonly report = signal<ImportReport | undefined>(undefined);
  protected readonly replace = signal(false);
  protected readonly trust = signal(false);
  protected readonly done = signal(false);
  /** Whether the server's answer leaves something for the import to do. */
  protected readonly anythingToImport = computed(() =>
    [...(this.report()?.tests ?? []), ...(this.report()?.suites ?? [])].some(
      (item) => item.action !== 'skip',
    ),
  );

  constructor() {
    // a file chosen: its preview, with no name replaced and no code written by hand trusted
    effect(() => {
      this.file();
      untracked(() => {
        this.report.set(undefined);
        this.done.set(false);
        this.choose(false, false);
      });
    });
  }

  /** The user's choices, and the preview the server gives for them. */
  protected choose(replace: boolean, trust: boolean): void {
    this.replace.set(replace);
    this.trust.set(trust);
    this.call.send(
      'Reading the file…',
      this.api.previewImport(this.selection.selectedId(), this.file().text, this.choices()),
      (report) => this.report.set(report),
    );
  }

  protected importFile(): void {
    this.call.send(
      'Importing…',
      this.api.importTests(this.selection.selectedId(), this.file().text, this.choices()),
      (report) => {
        this.report.set(report);
        this.done.set(true);
        this.imported.emit();
      },
    );
  }

  /** What the import does with an item, said before it, or once done. */
  protected words(action: ImportAction): string {
    const done = this.done();
    return {
      add: done ? 'added' : 'add',
      replace: done ? 'replaced' : 'replace',
      skip: done ? 'left out' : 'leave out',
    }[action];
  }

  private choices(): { replace: boolean; trustHandWritten: boolean } {
    return { replace: this.replace(), trustHandWritten: this.trust() };
  }
}
