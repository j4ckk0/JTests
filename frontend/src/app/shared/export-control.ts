import { Component, inject, input, signal } from '@angular/core';
import { ApiService, ExportFormat, RunnableExport } from '../api.service';
import { SiteSelectionService } from '../site-selection.service';
import { downloadFrom, saveDownload } from './download';
import { ViewCall, valueOf } from './view-call';

/**
 * Export, for tests or a suite of the site worked on: the format chosen — a JTests file, to import into another
 * JTests; a Maven or a Gradle project, to run them elsewhere; a ready-to-run suite, to run them with nothing but a
 * browser installed — and the file the server writes, saved by the browser. A ready-to-run suite takes a while to
 * write: the button says so meanwhile; a line then says where it was written, and the browser downloads it from there.
 */
@Component({
  selector: 'app-export-control',
  template: `
    <select [value]="format()" (change)="format.set($any(value($event)))" aria-label="Export as">
      <option value="jtests">JTests file</option>
      <option value="maven">Maven project</option>
      <option value="gradle">Gradle project</option>
      <option value="runnable">Ready-to-run suite (this computer's platform)</option>
    </select>
    <button
      type="button"
      class="secondary"
      (click)="export()"
      [disabled]="disabled() || !!call.busy()"
    >
      {{ call.busy() ?? label() }}
    </button>
    @if (call.error(); as error) {
      <span class="error" role="alert">{{ error }}</span>
    }
    @if (written(); as runnable) {
      <span class="muted" role="status">
        Written to <code>{{ runnable.file }}</code> ({{ megabytes(runnable.size) }} MB):
        <a [href]="api.exportedFileUrl(runnable.fileName)" [download]="runnable.fileName">download it again</a>
      </span>
    }
  `,
  styles: `
    :host {
      display: inline-flex;
      gap: 0.5rem;
      align-items: center;
      flex-wrap: wrap;
    }
  `,
})
export class ExportControl {
  /** The tests exported; a suite's come with it. */
  readonly tests = input<string[]>([]);
  readonly suites = input<string[]>([]);
  readonly label = input('Export');
  readonly disabled = input(false);
  protected readonly api = inject(ApiService);
  private readonly selection = inject(SiteSelectionService);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;
  protected readonly format = signal<ExportFormat>('jtests');
  /** The last ready-to-run suite written: where it is, to say it and download it again. */
  protected readonly written = signal<RunnableExport | undefined>(undefined);

  protected export(): void {
    const site = this.selection.selectedId();
    if (this.format() === 'runnable') {
      this.written.set(undefined);
      this.call.send(
        'Writing the ready-to-run suite… (a minute or so)',
        this.api.exportRunnable(site, this.tests(), this.suites()),
        (runnable) => {
          this.written.set(runnable);
          downloadFrom(this.api.exportedFileUrl(runnable.fileName), runnable.fileName);
        },
      );
      return;
    }
    this.call.send('Exporting…', this.api.exportTests(site, this.tests(), this.suites(), this.format()), saveDownload);
  }

  protected megabytes(bytes: number): string {
    return (bytes / 1_000_000).toFixed(0);
  }
}
