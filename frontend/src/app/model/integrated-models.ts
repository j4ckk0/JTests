import { Component, computed, inject, output } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { ApiService, ModelState } from '../api.service';
import { ModelStateService } from '../model-state.service';
import { CheckAll, CheckedItems, ticked } from '../shared/checked-items';
import { DeleteButton } from '../shared/delete-button';
import { DialogsService } from '../shared/dialogs.service';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { IntegratedModelsService } from './integrated-models.service';
import { tap } from 'rxjs';

/**
 * The integrated models: those JTests runs itself with llama.cpp, nothing leaving the computer — downloaded from their
 * authors, imported from a model pack or a GGUF file of the user's own, or carried beside the program. Each can be
 * chosen, or removed — several at once, ticked —; a download or an import under way shows how far it is, and Download a model… and Import a
 * model… open their dialogs (File ▸ too).
 */
@Component({
  selector: 'app-integrated-models',
  imports: [CheckAll, DeleteButton, TextPipe, TextCountPipe],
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
          <app-check-all [items]="checks" />
          <table class="list">
            <tbody>
              @for (model of list.models; track model.name) {
                <tr>
                  <td class="check">
                    @if (!model.carried) {
                      <input type="checkbox" [attr.aria-label]="'list.choose' | t: model.name" [checked]="checks.has(model.name)"
                             (change)="checks.check(model.name, ticked($event))" />
                    }
                  </td>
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
          @if (checks.count(); as count) {
            <div class="bulk stack-tight" [attr.aria-label]="'model.chosenLabel' | t">
              <strong>{{ 'model.chosen' | tn: count }}</strong>
              <div class="row">
                <app-delete-button [what]="count === 1 ? ('delete.model' | t: checks.keys()[0]) : ('model.deleteMany' | tn: count)"
                                   [consequence]="(count === 1 ? 'model.deleteConsequence' : 'model.deleteManyConsequence') | t"
                                   [disabled]="!!call.busy() || models.importing()" (confirmed)="removeChecked()" />
              </div>
            </div>
          }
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
    td.check {
      width: 1.5rem;
    }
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
  /** The models that can be deleted: those of the user's own, never one carried beside the program. */
  protected readonly checks = new CheckedItems(computed(() => (this.models.list()?.models ?? []).filter((model) => !model.carried).map((model) => model.name)));
  protected readonly ticked = ticked;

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
      this.showModelInUse();
    });
  }

  /** The models ticked, one after the other: each answer is the list as it is now. */
  protected removeChecked(): void {
    this.checks.deleteChecked(this.call, (name) => this.api.removeIntegratedModel(name).pipe(tap((list) => this.models.show(list))), () => this.showModelInUse());
  }

  private showModelInUse(): void {
    this.api.model().subscribe((model) => {
      this.modelState.current.set(model);
      this.changed.emit(model);
    });
  }
}
