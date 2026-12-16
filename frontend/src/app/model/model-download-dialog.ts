import { Component, computed, inject } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { ApiService } from '../api.service';
import { Dialog } from '../shared/dialog';
import { DialogsService } from '../shared/dialogs.service';
import { ViewCall } from '../shared/view-call';
import { IntegratedModelsService } from './integrated-models.service';

/**
 * File ▸ Download a model…, and Language model's Download a model…: what JTests will fetch, from where, under which
 * licence and how much of the disk it takes, before anything is fetched — then the download as it goes, which Cancel
 * stops. The server fetches the files from their authors and checks them; the page only shows what it says. It goes
 * on when the dialog is closed: Language model shows it too.
 */
@Component({
  selector: 'app-model-download-dialog',
  imports: [Dialog, TextPipe],
  template: `
    <app-dialog [title]="'download.title' | t" [wide]="true" (closed)="dialogs.close()">
      @if (models.list(); as list) {
        @if (models.importing()) {
          <div class="stack progress" role="status">
            <div class="row">
              <span>{{ 'download.progress' | t: (list.importing.step || ('download.downloading' | t)) : models.size(list.importing.done) : models.size(list.importing.total) }}</span>
              <span class="grow"></span>
              <button type="button" class="danger" (click)="cancel()" [disabled]="!!call.busy()">{{ 'common.cancel' | t }}</button>
            </div>
            <progress [value]="list.importing.done" [max]="list.importing.total || 1"></progress>
            <span class="muted">{{ 'download.goesOn' | t }}</span>
          </div>
        } @else {
          @if (list.importing.status !== 'idle' && list.importing.message) {
            <p [class]="list.importing.status === 'done' ? 'notice' : 'error'" role="alert">{{ list.importing.message }}</p>
          }
          @if (model(); as model) {
            <p>{{ 'download.what' | t }}</p>
            <ul class="fetched">
              @if (list.llamaCppToDownload) {
                <li><strong>llama.cpp</strong>{{ 'download.llamaCpp' | t: list.llamaCppArchive : models.size(list.llamaCppToDownload) : list.llamaCppPage }}</li>
              }
              <li><strong>{{ model.name }}</strong>{{ 'download.model' | t: model.file : models.size(model.size) : model.licence : model.source }}</li>
            </ul>
            <p class="muted">{{ 'download.checked' | t: list.folder : models.size(model.needs) }}</p>
          }
        }
      }
      @if (call.error() ?? models.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
      <div class="row end">
        @if (!models.importing() && model()) {
          <button type="button" (click)="start()" [disabled]="!!call.busy()">{{ 'download.download' | t }}</button>
        }
        <button type="button" class="secondary" (click)="dialogs.close()">{{ 'common.close' | t }}</button>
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
  protected readonly models = inject(IntegratedModelsService);
  protected readonly call = new ViewCall();
  /** The model offered: the first the server downloads. */
  protected readonly model = computed(() => this.models.list()?.downloadable[0]);

  constructor() {
    this.models.refresh();
  }

  protected start(): void {
    const model = this.model();
    if (!model) return;
    this.call.send('download.starting', this.api.downloadModel(model.file), (state) => this.models.showImport(state));
  }

  protected cancel(): void {
    this.call.send('download.cancelling', this.api.cancelModelImport(), () => this.models.refresh());
  }
}
