import { Component, inject, output } from '@angular/core';
import { ApiService, ModelState } from '../api.service';
import { ModelStateService } from '../model-state.service';
import { DeleteButton } from '../shared/delete-button';
import { DialogsService } from '../shared/dialogs.service';
import { ViewCall } from '../shared/view-call';
import { ModelImportService, shownSize } from './model-import.service';

/**
 * The integrated models: those JTests runs itself with llama.cpp, nothing leaving the computer — imported from a model
 * pack, or a GGUF file of the user's own, or carried beside the program. Each can be chosen, or removed; an import
 * under way shows how far it is, and Import a model… opens its dialog (File ▸ Import a model… too).
 */
@Component({
  selector: 'app-integrated-models',
  imports: [DeleteButton],
  template: `
    <section class="panel stack" aria-label="The integrated model">
      <h2>The integrated model</h2>
      <p class="muted">
        A GGUF model JTests runs on this computer with llama.cpp: nothing leaves it. Download a model… fetches both from
        their authors; without the internet, import llama.cpp's release archive, then the model (Help ▸ Language models
        to download…).
        @if (models.list(); as list) {
          @if (list.server) {
            llama.cpp {{ list.llamaCpp || 'of this JTests' }} is there.
          }
        }
      </p>
      @if (models.list(); as list) {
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
                      <button type="button" class="secondary" (click)="use(model.name)" [disabled]="!list.runnable || !!call.busy()">Use it</button>
                    }
                    @if (!model.carried) {
                      <app-delete-button [what]="'the model ' + model.name" consequence="Its file and its licence go." [disabled]="!!call.busy() || models.importing()"
                                         (confirmed)="remove(model.name)" />
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        } @else {
          <p class="muted">None yet: download one, or import llama.cpp and a GGUF model you downloaded.</p>
        }
        @if (models.importing()) {
          <p class="busy" role="status">
            Importing {{ list.importing.file }}: {{ list.importing.step || 'starting' }} — {{ size(list.importing.done) }} of {{ size(list.importing.total) }}.
            <button type="button" class="link" (click)="dialogs.importModel()">Show it</button>
          </p>
        } @else if (list.importing.status !== 'idle' && list.importing.message) {
          <p [class]="list.importing.status === 'done' ? 'notice' : 'error'" role="alert">{{ list.importing.message }}</p>
        }
      }
      <div class="row">
        <button type="button" (click)="dialogs.downloadModel()" [disabled]="models.importing()">Download a model…</button>
        <button type="button" class="secondary" (click)="dialogs.importModel()" [disabled]="models.importing()">Import a model…</button>
      </div>
      @if (call.error() ?? models.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
    </section>
  `,
  styles: `
    td.actions {
      text-align: right;
      white-space: nowrap;
    }
  `,
})
export class IntegratedModelsPanel {
  private readonly api = inject(ApiService);
  private readonly modelState = inject(ModelStateService);
  protected readonly models = inject(ModelImportService);
  protected readonly dialogs = inject(DialogsService);
  /** The model in use after Use it or Delete here: the view shows it as the provider chosen. */
  readonly changed = output<ModelState>();
  protected readonly call = new ViewCall();
  protected readonly size = shownSize;

  constructor() {
    this.models.refresh();
  }

  protected use(name: string): void {
    this.call.send('Choosing…', this.api.useModel({ provider: 'embedded', url: '', model: name, apiKey: '' }), (model) => {
      this.modelState.current.set(model);
      this.changed.emit(model);
      this.models.refresh();
    });
  }

  /** Deletes a model's file and its licence; the server may choose another model with it, which the view then shows. */
  protected remove(name: string): void {
    this.call.send('Removing…', this.api.removeIntegratedModel(name), (list) => {
      this.models.show(list);
      this.api.model().subscribe((model) => {
        this.modelState.current.set(model);
        this.changed.emit(model);
      });
    });
  }
}
