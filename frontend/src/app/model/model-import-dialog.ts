import { Component, inject, signal } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { ApiService, ImportableFolder } from '../api.service';
import { Dialog } from '../shared/dialog';
import { DialogsService } from '../shared/dialogs.service';
import { ViewCall, valueOf } from '../shared/view-call';
import { IntegratedModelsService } from './integrated-models.service';

/**
 * File ▸ Import a model…, and Language model's Import a model…: a file of this computer named by its path, typed or
 * found with Browse in the folders the server lists — from the path typed, else the downloads folder; the server reads
 * the file from the disk, a model weighs gigabytes —, then the import as it goes, which Cancel stops. It goes on when
 * the dialog is closed: Language model shows it too.
 */
@Component({
  selector: 'app-model-import-dialog',
  imports: [Dialog, TextPipe],
  template: `
    <app-dialog [title]="'modelImport.title' | t" [wide]="true" (closed)="dialogs.close()">
      @if (models.list()?.importing; as importing) {
        @if (models.importing()) {
          <div class="stack progress" role="status">
            <div class="row">
              <span>{{ 'modelImport.progress' | t: (importing.step || ('modelImport.importing' | t)) : models.size(importing.done) : models.size(importing.total) }}</span>
              <span class="grow"></span>
              <button type="button" class="danger" (click)="cancel()" [disabled]="!!call.busy()">{{ 'common.cancel' | t }}</button>
            </div>
            <progress [value]="importing.done" [max]="importing.total || 1"></progress>
            <span class="muted">{{ 'modelImport.goesOn' | t }}</span>
          </div>
        } @else if (importing.status !== 'idle' && importing.message) {
          <p [class]="importing.status === 'done' ? 'notice' : 'error'" role="alert">{{ importing.message }}</p>
        }
      }
      @if (!models.importing()) {
        <label class="field">
          {{ 'modelImport.fileLabel' | t }}
          <input name="model-file" autocomplete="off" [value]="path()" (input)="path.set(value($event))"
                 placeholder="/home/you/Downloads/Qwen3-1.7B-Q8_0.gguf" />
        </label>
        <div class="row">
          <button type="button" class="secondary" (click)="browse(path())" [disabled]="!!browsing.busy()">{{ 'modelImport.browse' | t }}</button>
          @if (call.busy() ?? browsing.busy(); as doing) {
            <span class="busy">{{ doing | t }}</span>
          }
        </div>
        @if (folder(); as folder) {
          <div class="chooser stack" [attr.aria-label]="'modelImport.folders' | t">
            <div class="row">
              <strong class="path">{{ folder.folder }}</strong>
              <span class="grow"></span>
              @for (root of folder.roots.length > 1 ? folder.roots : []; track root) {
                <button type="button" class="link" (click)="browse(root)">{{ root }}</button>
              }
            </div>
            <ul>
              @if (folder.parent) {
                <li><button type="button" class="link" (click)="browse(folder.parent)">{{ 'modelImport.folderAbove' | t }}</button></li>
              }
              @for (inside of folder.folders; track inside.path) {
                <li><button type="button" class="link" (click)="browse(inside.path)">{{ inside.name }}/</button></li>
              }
              @for (file of folder.files; track file.path) {
                <li>
                  <button type="button" class="link file" [class.chosen]="file.path === path()" (click)="path.set(file.path)">{{ file.name }}</button>
                  <span class="muted">{{ 'modelImport.fileKind' | t: (kinds[file.kind] | t) : models.size(file.size) }}</span>
                </li>
              }
              @if (!folder.files.length) {
                <li class="muted">{{ 'modelImport.nothingHere' | t }}</li>
              }
            </ul>
          </div>
        }
        @if (browsing.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
        <p class="notice">
          @if (models.list()?.llamaCppArchive; as archive) {
            {{ 'modelImport.noticeLlamaCpp' | t: archive : models.list()?.llamaCppPage }}
          } @else {
            {{ 'modelImport.notice' | t }}
          }
        </p>
      }
      @if (call.error() ?? models.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
      <div class="row end">
        @if (!models.importing()) {
          <button type="button" (click)="start()" [disabled]="!path().trim() || !!call.busy()">{{ 'modelImport.import' | t }}</button>
        }
        <button type="button" class="secondary" (click)="dialogs.close()">{{ 'common.close' | t }}</button>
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
  protected readonly models = inject(IntegratedModelsService);
  protected readonly call = new ViewCall();
  protected readonly browsing = new ViewCall();
  protected readonly value = valueOf;
  /** What each kind of file is, as the chooser names it: a key of the page's texts. */
  protected readonly kinds: Record<'pack' | 'llama_cpp' | 'gguf', string> = {
    pack: 'modelImport.kindPack',
    llama_cpp: 'modelImport.kindLlamaCpp',
    gguf: 'modelImport.kindGguf',
  };
  protected readonly path = signal('');
  protected readonly folder = signal<ImportableFolder | undefined>(undefined);

  constructor() {
    this.models.refresh();
  }

  /** The folders the server lists from that path — a file's folder, the nearest one above a path typed in part. */
  protected browse(folder: string): void {
    this.browsing.send('modelImport.reading', this.api.importableFiles(folder), (listing) => this.folder.set(listing));
  }

  protected start(): void {
    this.call.send('modelImport.starting', this.api.importModel(this.path().trim()), (state) => {
      this.models.showImport(state);
      this.folder.set(undefined);
      this.path.set('');
    });
  }

  protected cancel(): void {
    this.call.send('modelImport.cancelling', this.api.cancelModelImport(), () => this.models.refresh());
  }
}
