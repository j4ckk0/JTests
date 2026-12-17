import { Component, inject, output } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { ApiService, ModelState } from '../api.service';
import { ModelStateService } from '../model-state.service';
import { DeleteButton } from '../shared/delete-button';
import { DialogsService } from '../shared/dialogs.service';
import { ViewCall } from '../shared/view-call';
import { IntegratedModelsService } from './integrated-models.service';

/**
 * The integrated models: those JTests runs itself with llama.cpp, nothing leaving the computer — downloaded from their
 * authors, imported from a model pack or a GGUF file of the user's own, or carried beside the program. Each can be
 * chosen, or removed; a download or an import under way shows how far it is, and Download a model… and Import a
 * model… open their dialogs (File ▸ too).
 */
@Component({
  selector: 'app-integrated-models',
  imports: [DeleteButton, TextPipe],
  template: `
    <section class="panel stack" [attr.aria-label]="'model.integratedTitle' | t">
      <h2>{{ 'model.integratedTitle' | t }}</h2>
      <p class="muted">
        {{ 'model.integratedIntro' | t }}
        @if (models.list(); as list) {
          @if (list.server) {
            {{ list.llamaCpp ? ('model.llamaCppThere' | t: list.llamaCpp) : ('model.llamaCppOwnThere' | t) }}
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
                      <span class="badge passed">{{ 'model.inUse' | t }}</span>
                    }
                  </td>
                  <td class="muted">{{ models.size(model.size) }}</td>
                  <td class="muted">
                    {{ model.carried ? ('model.carried' | t) : model.licence ? ('model.itsLicence' | t: model.licence) : ('model.ownFile' | t) }}
                  </td>
                  <td class="actions">
                    @if (model.name !== list.chosen) {
                      <button type="button" class="secondary" (click)="use(model.name)" [disabled]="!list.runnable || !!call.busy()">{{ 'model.useIt' | t }}</button>
                    }
                    @if (!model.carried) {
                      <app-delete-button [what]="'delete.model' | t: model.name" [consequence]="'model.deleteConsequence' | t" [disabled]="!!call.busy() || models.importing()"
                                         (confirmed)="remove(model.name)" />
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        } @else {
          <p class="muted">{{ 'model.noIntegrated' | t }}</p>
        }
        @if (models.importing()) {
          <p class="busy" role="status">
            {{ 'model.importing' | t: list.importing.file : (list.importing.step || ('model.starting' | t)) : models.size(list.importing.done) : models.size(list.importing.total) }}
            <button type="button" class="link" (click)="dialogs.importModel()">{{ 'model.showIt' | t }}</button>
          </p>
        } @else if (list.importing.status !== 'idle' && list.importing.message) {
          <p [class]="list.importing.status === 'done' ? 'notice' : 'error'" role="alert">{{ list.importing.message }}</p>
        }
      }
      <div class="row">
        <button type="button" (click)="dialogs.downloadModel()" [disabled]="models.importing()">{{ 'model.downloadModel' | t }}</button>
        <button type="button" class="secondary" (click)="dialogs.importModel()" [disabled]="models.importing()">{{ 'model.importModel' | t }}</button>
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
  protected readonly models = inject(IntegratedModelsService);
  protected readonly dialogs = inject(DialogsService);
  /** The model in use after Use it or Delete here: the view shows it as the provider chosen. */
  readonly changed = output<ModelState>();
  protected readonly call = new ViewCall();

  constructor() {
    this.models.refresh();
  }

  protected use(name: string): void {
    this.call.send('model.choosing', this.api.useModel({ provider: 'embedded', url: '', model: name, apiKey: '' }), (model) => {
      this.modelState.current.set(model);
      this.changed.emit(model);
      this.models.refresh();
    });
  }

  /** Deletes a model's file and its licence; the server may choose another model with it, which the view then shows. */
  protected remove(name: string): void {
    this.call.send('model.removing', this.api.removeIntegratedModel(name), (list) => {
      this.models.show(list);
      this.api.model().subscribe((model) => {
        this.modelState.current.set(model);
        this.changed.emit(model);
      });
    });
  }
}
