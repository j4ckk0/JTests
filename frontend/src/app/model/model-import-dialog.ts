import { Component, inject, signal } from '@angular/core';
import { ApiService, ImportableFolder } from '../api.service';
import { Dialog } from '../shared/dialog';
import { DialogsService } from '../shared/dialogs.service';
import { ViewCall, valueOf } from '../shared/view-call';
import { ModelImportService, shownSize } from './model-import.service';

/**
 * File ▸ Import a model…, and Language model's Import a model…: a file of this computer named by its path, typed or
 * found in the folders the server lists — the server reads it from the disk, a model weighs gigabytes —, then the
 * import as it goes, which Cancel stops. It goes on when the dialog is closed: Language model shows it too.
 */
@Component({
  selector: 'app-model-import-dialog',
  imports: [Dialog],
  template: `
    <app-dialog title="Import a model" [wide]="true" (closed)="dialogs.close()">
      @if (models.list()?.importing; as importing) {
        @if (models.importing()) {
          <div class="stack progress" role="status">
            <div class="row">
              <span>{{ importing.step || 'Importing' }} — {{ size(importing.done) }} of {{ size(importing.total) }}</span>
              <span class="grow"></span>
              <button type="button" class="danger" (click)="cancel()" [disabled]="!!call.busy()">Cancel</button>
            </div>
            <progress [value]="importing.done" [max]="importing.total || 1"></progress>
            <span class="muted">It goes on if you close this: Language model shows it too.</span>
          </div>
        } @else if (importing.status !== 'idle' && importing.message) {
          <p [class]="importing.status === 'done' ? 'notice' : 'error'" role="alert">{{ importing.message }}</p>
        }
      }
      @if (!models.importing()) {
        <label class="field">
          The file to import: a model pack (.tar.gz, .zip) or a GGUF model (.gguf), by its path on this computer
          <input name="model-file" autocomplete="off" [value]="path()" (input)="path.set(value($event))"
                 placeholder="/home/you/Downloads/jtests-…-model-qwen3-1.7b-linux.tar.gz" />
        </label>
        <div class="row">
          <button type="button" class="secondary" (click)="browse(folder()?.folder ?? '')" [disabled]="!!browsing.busy()">Browse…</button>
          @if (call.busy() ?? browsing.busy(); as doing) {
            <span class="busy">{{ doing }}</span>
          }
        </div>
        @if (folder(); as folder) {
          <div class="chooser stack" aria-label="Folders of this computer">
            <div class="row">
              <strong class="path">{{ folder.folder }}</strong>
              <span class="grow"></span>
              @for (root of folder.roots.length > 1 ? folder.roots : []; track root) {
                <button type="button" class="link" (click)="browse(root)">{{ root }}</button>
              }
            </div>
            <ul>
              @if (folder.parent) {
                <li><button type="button" class="link" (click)="browse(folder.parent)">↑ the folder above</button></li>
              }
              @for (inside of folder.folders; track inside.path) {
                <li><button type="button" class="link" (click)="browse(inside.path)">{{ inside.name }}/</button></li>
              }
              @for (file of folder.files; track file.path) {
                <li>
                  <button type="button" class="link file" [class.chosen]="file.path === path()" (click)="path.set(file.path)">{{ file.name }}</button>
                  <span class="muted">{{ file.kind === 'pack' ? 'model pack' : 'GGUF model' }}, {{ size(file.size) }}</span>
                </li>
              }
              @if (!folder.files.length) {
                <li class="muted">No model pack nor GGUF model in this folder.</li>
              }
            </ul>
          </div>
        }
        @if (browsing.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
        <p class="notice">
          A GGUF model of your own: use only one whose licence allows your use — JTests does not check it. A model pack
          carries its own licences, which JTests keeps beside the model.
        </p>
      }
      @if (call.error() ?? models.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
      <div class="row end">
        @if (!models.importing()) {
          <button type="button" (click)="start()" [disabled]="!path().trim() || !!call.busy()">Import</button>
        }
        <button type="button" class="secondary" (click)="dialogs.close()">Close</button>
      </div>
    </app-dialog>
  `,
  styles: `
    progress {
      width: 100%;
    }
    .chooser {
      border: 1px solid var(--border);
      border-radius: 6px;
      padding: 0.5rem 0.75rem;
      max-height: 18rem;
      overflow: auto;
    }
    .chooser ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    .chooser li {
      padding: 0.1rem 0;
    }
    .path {
      overflow-wrap: anywhere;
    }
    button.file.chosen {
      font-weight: bold;
    }
  `,
})
export class ModelImportDialog {
  private readonly api = inject(ApiService);
  protected readonly dialogs = inject(DialogsService);
  protected readonly models = inject(ModelImportService);
  protected readonly call = new ViewCall();
  protected readonly browsing = new ViewCall();
  protected readonly value = valueOf;
  protected readonly size = shownSize;
  protected readonly path = signal('');
  protected readonly folder = signal<ImportableFolder | undefined>(undefined);

  constructor() {
    this.models.refresh();
    this.browse('');
  }

  protected browse(folder: string): void {
    this.browsing.send('Reading the folder…', this.api.importableFiles(folder), (listing) => this.folder.set(listing));
  }

  protected start(): void {
    this.call.send('Starting the import…', this.api.importModel(this.path().trim()), (state) => {
      this.models.showImport(state);
      this.folder.set(undefined);
      this.path.set('');
    });
  }

  protected cancel(): void {
    this.call.send('Cancelling…', this.api.cancelModelImport(), () => this.models.refresh());
  }
}
