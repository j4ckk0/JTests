import { Component, computed, inject } from '@angular/core';
import { ApiService } from '../api.service';
import { Dialog } from '../shared/dialog';
import { DialogsService } from '../shared/dialogs.service';
import { ViewCall } from '../shared/view-call';
import { ModelImportService, shownSize } from './model-import.service';

/**
 * File ▸ Download a model…, and Language model's Download a model…: what JTests will fetch, from where, under which
 * licence and how much of the disk it takes, before anything is fetched — then the download as it goes, which Cancel
 * stops. The server fetches the files from their authors and checks them; the page only shows what it says. It goes
 * on when the dialog is closed: Language model shows it too.
 */
@Component({
  selector: 'app-model-download-dialog',
  imports: [Dialog],
  template: `
    <app-dialog title="Download a model" [wide]="true" (closed)="dialogs.close()">
      @if (models.list(); as list) {
        @if (models.importing()) {
          <div class="stack progress" role="status">
            <div class="row">
              <span>{{ list.importing.step || 'Downloading' }} — {{ size(list.importing.done) }} of {{ size(list.importing.total) }}</span>
              <span class="grow"></span>
              <button type="button" class="danger" (click)="cancel()" [disabled]="!!call.busy()">Cancel</button>
            </div>
            <progress [value]="list.importing.done" [max]="list.importing.total || 1"></progress>
            <span class="muted">It goes on if you close this: Language model shows it too.</span>
          </div>
        } @else {
          @if (list.importing.status !== 'idle' && list.importing.message) {
            <p [class]="list.importing.status === 'done' ? 'notice' : 'error'" role="alert">{{ list.importing.message }}</p>
          }
          @if (model(); as model) {
            <p>JTests downloads, from their authors, for this computer:</p>
            <ul class="fetched">
              @if (list.llamaCppToDownload) {
                <li>
                  <strong>llama.cpp</strong>, which runs the model: {{ list.llamaCppArchive }}, {{ size(list.llamaCppToDownload) }}, MIT License —
                  from {{ list.llamaCppPage }}
                </li>
              }
              <li>
                <strong>{{ model.name }}</strong>: {{ model.file }}, {{ size(model.size) }}, {{ model.licence }} — from {{ model.source }}
              </li>
            </ul>
            <p class="muted">
              Each file is checked against the SHA-256 of the one JTests was tried with, and kept with its licence in
              {{ list.folder }}: {{ size(model.needs) }} of the disk. On Linux, llama.cpp also needs OpenSSL 3 and libgomp
              from the system. Without the internet, download them yourself and use Import a model….
            </p>
          }
        }
      }
      @if (call.error() ?? models.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
      <div class="row end">
        @if (!models.importing() && model()) {
          <button type="button" (click)="start()" [disabled]="!!call.busy()">Download</button>
        }
        <button type="button" class="secondary" (click)="dialogs.close()">Close</button>
      </div>
    </app-dialog>
  `,
  styles: `
    progress {
      width: 100%;
    }
    .fetched li {
      overflow-wrap: anywhere;
      padding: 0.1rem 0;
    }
  `,
})
export class ModelDownloadDialog {
  private readonly api = inject(ApiService);
  protected readonly dialogs = inject(DialogsService);
  protected readonly models = inject(ModelImportService);
  protected readonly call = new ViewCall();
  protected readonly size = shownSize;
  /** The model offered: the first the server downloads. */
  protected readonly model = computed(() => this.models.list()?.downloadable[0]);

  constructor() {
    this.models.refresh();
  }

  protected start(): void {
    const model = this.model();
    if (!model) return;
    this.call.send('Starting the download…', this.api.downloadModel(model.file), (state) => this.models.showImport(state));
  }

  protected cancel(): void {
    this.call.send('Cancelling…', this.api.cancelModelImport(), () => this.models.refresh());
  }
}
