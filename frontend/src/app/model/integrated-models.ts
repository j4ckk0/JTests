import { Component, effect, inject, output, signal, untracked } from '@angular/core';
import { ApiService, ImportableFolder, IntegratedModels, ModelState } from '../api.service';
import { ModelStateService } from '../model-state.service';
import { ViewCall, valueOf } from '../shared/view-call';

/**
 * The integrated models: those JTests runs itself with llama.cpp, nothing leaving the computer — imported from a model
 * pack, or a GGUF file of the user's own, or carried by a with-model distribution. Each can be chosen, or removed;
 * "Import a model…" names a file of this computer by its path, typed or found in the folders the server lists — the
 * server reads it from the disk, a model weighs gigabytes —, then shows the import as it goes, which Cancel stops.
 */
@Component({
  selector: 'app-integrated-models',
  template: `
    <section class="panel stack" aria-label="The integrated model">
      <h2>The integrated model</h2>
      <p class="muted">
        A GGUF model JTests runs on this computer with llama.cpp: nothing leaves it. A model pack brings both, with their
        licences (Help ▸ Language models to download…).
        @if (list(); as list) {
          @if (list.server) {
            llama.cpp {{ list.llamaCpp || 'of this JTests' }} is there.
          }
        }
      </p>
      @if (list(); as list) {
        @if (list.models.length) {
          <table class="list">
            <tbody>
              @for (model of list.models; track model.name) {
                <tr>
                  <td>
                    <strong>{{ model.name }}</strong>
                    @if (model.name === list.chosen) {
                      <span class="badge passed">in use</span>
                    }
                  </td>
                  <td class="muted">{{ size(model.size) }}</td>
                  <td class="muted">
                    {{ model.carried ? 'comes with this JTests' : model.licence ? 'its licence: ' + model.licence : 'your own file: check its licence' }}
                  </td>
                  <td class="actions">
                    @if (model.name !== list.chosen) {
                      <button type="button" class="secondary" (click)="use(model.name)" [disabled]="!list.server || !!call.busy()">Use it</button>
                    }
                    @if (!model.carried) {
                      <button type="button" class="link" (click)="remove(model.name)" [disabled]="!!call.busy() || importing()">Remove</button>
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        } @else {
          <p class="muted">None yet: import a model pack, downloaded from JTests' releases page.</p>
        }
        @if (importing()) {
          <div class="stack progress" role="status">
            <div class="row">
              <span>{{ list.importing.step || 'Importing' }} — {{ size(list.importing.done) }} of {{ size(list.importing.total) }}</span>
              <span class="grow"></span>
              <button type="button" class="danger" (click)="cancel()" [disabled]="!!call.busy()">Cancel</button>
            </div>
            <progress [value]="list.importing.done" [max]="list.importing.total || 1"></progress>
          </div>
        } @else if (list.importing.status !== 'idle' && list.importing.message) {
          <p [class]="list.importing.status === 'done' ? 'notice' : 'error'" role="alert">{{ list.importing.message }}</p>
        }
      }
      @if (!opened()) {
        <div class="row">
          <button type="button" (click)="open()" [disabled]="importing()">Import a model…</button>
        </div>
      } @else {
        <div class="stack import">
          <label class="field">
            The file to import: a model pack (.tar.gz, .zip) or a GGUF model (.gguf), by its path on this computer
            <input name="model-file" autocomplete="off" [value]="path()" (input)="path.set(value($event))"
                   placeholder="/home/you/Downloads/jtests-1.2.1-model-qwen3-1.7b-linux.tar.gz" />
          </label>
          <div class="row">
            <button type="button" (click)="start()" [disabled]="!path().trim() || importing() || !!call.busy()">Import</button>
            <button type="button" class="secondary" (click)="browse(folder()?.folder ?? '')" [disabled]="!!browsing.busy()">Browse…</button>
            <button type="button" class="link" (click)="close()">Close</button>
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
        </div>
      }
      @if (call.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
    </section>
  `,
  styles: `
    td.actions {
      text-align: right;
      white-space: nowrap;
    }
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
export class IntegratedModelsPanel {
  private readonly api = inject(ApiService);
  private readonly modelState = inject(ModelStateService);
  /** The model chosen, once the user chose an integrated one here: the view shows it as the provider chosen. */
  readonly chosen = output<ModelState>();
  protected readonly call = new ViewCall();
  protected readonly browsing = new ViewCall();
  protected readonly value = valueOf;
  protected readonly list = signal<IntegratedModels | undefined>(undefined);
  protected readonly opened = signal(false);
  protected readonly path = signal('');
  protected readonly folder = signal<ImportableFolder | undefined>(undefined);

  constructor() {
    this.load();
    // an import under way is polled every second; once it ends, load(true) refreshes the model state, which it may change
    effect((onCleanup) => {
      const list = this.list();
      if (list?.importing.status !== 'running') return;
      const timer = setTimeout(() => untracked(() => this.load(true)), 1000);
      onCleanup(() => clearTimeout(timer));
    });
  }

  protected importing(): boolean {
    return this.list()?.importing.status === 'running';
  }

  private load(following = false): void {
    this.api.integratedModels().subscribe({
      next: (list) => {
        this.list.set(list);
        if (following && list.importing.status !== 'running') this.refreshModelState();
      },
      error: (error) => this.call.fail(error),
    });
  }

  private refreshModelState(): void {
    this.api.model().subscribe((model) => this.modelState.current.set(model));
  }

  protected open(): void {
    this.opened.set(true);
    if (!this.folder()) this.browse('');
  }

  protected close(): void {
    this.opened.set(false);
    this.folder.set(undefined);
  }

  protected browse(folder: string): void {
    this.browsing.send('Reading the folder…', this.api.importableFiles(folder), (listing) => this.folder.set(listing));
  }

  protected start(): void {
    this.call.send('Starting the import…', this.api.importModel(this.path().trim()), (state) => {
      const list = this.list();
      if (list) this.list.set({ ...list, importing: state });
      this.opened.set(false);
      this.folder.set(undefined);
      this.path.set('');
    });
  }

  protected cancel(): void {
    this.call.send('Cancelling…', this.api.cancelModelImport(), () => this.load(true));
  }

  protected use(name: string): void {
    this.call.send('Choosing…', this.api.useModel({ provider: 'embedded', url: '', model: name, apiKey: '' }), (model) => {
      this.modelState.current.set(model);
      this.chosen.emit(model);
      this.load();
    });
  }

  protected remove(name: string): void {
    this.call.send('Removing…', this.api.removeIntegratedModel(name), (list) => {
      this.list.set(list);
      this.refreshModelState();
    });
  }

  /** A size as a person reads it: 1.8 GB, 750 MB. */
  protected size(bytes: number): string {
    if (bytes >= 1e9) return (bytes / 1e9).toFixed(1) + ' GB';
    if (bytes >= 1e6) return Math.round(bytes / 1e6) + ' MB';
    return Math.max(1, Math.round(bytes / 1e3)) + ' kB';
  }
}
