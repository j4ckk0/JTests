import { Component, inject, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TextPipe, TextsService } from '@jtools/web';
import { Dialog } from '../shared/dialog';
import { DialogsService } from '../shared/dialogs.service';
import { readText } from '../shared/download';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { ChosenFile, ImportPanel } from './import-panel';

/**
 * File ▸ Import tests…, and Tests' Import tests…: a JTests file chosen on this computer, then what importing it into the
 * site would do, the user's choices, and the import ({@link ImportPanel}). The dialog stays open while the server
 * answers; once the import is done, the views that list tests and suites read them again.
 */
@Component({
  selector: 'app-import-tests-dialog',
  imports: [Dialog, ImportPanel, RouterLink, TextPipe],
  template: `
    <app-dialog [title]="'import.title' | t" [wide]="true" [locked]="!!panel()?.busy()" (closed)="dialogs.close()">
      @if (selection.site(); as site) {
        @if (file(); as file) {
          <app-import-panel [file]="file" (imported)="dialogs.testsImported()" />
        } @else {
          <p>{{ 'import.introFile' | t }} (<code>.jtests.json</code>){{ 'import.introRest' | t: site.name }}</p>
        }
        @if (call.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
        <div class="row end">
          <button type="button" [class.secondary]="!!file()" (click)="picker.click()" [disabled]="!!panel()?.busy()">
            {{ (file() ? 'import.anotherFile' : 'import.chooseFile') | t }}
          </button>
          <button type="button" class="secondary" (click)="dialogs.close()" [disabled]="!!panel()?.busy()">{{ 'common.close' | t }}</button>
        </div>
        <input #picker type="file" accept=".json,application/json" hidden [attr.aria-label]="'import.fileLabel' | t" (change)="chooseFile(picker)" />
      } @else {
        <p>{{ 'import.addSiteFirst' | t }} <a routerLink="/sites" (click)="dialogs.close()">{{ 'import.sites' | t }}</a>.</p>
      }
    </app-dialog>
  `,
})
export class ImportTestsDialog {
  protected readonly dialogs = inject(DialogsService);
  protected readonly selection = inject(SiteSelectionService);
  private readonly texts = inject(TextsService);
  protected readonly call = new ViewCall();
  protected readonly file = signal<ChosenFile | undefined>(undefined);
  protected readonly panel = viewChild(ImportPanel);

  /** A JTests file chosen: its text read, for its preview. The picker is emptied, so that the same file can be chosen again. */
  protected chooseFile(picker: HTMLInputElement): void {
    const file = picker.files?.[0];
    picker.value = '';
    if (!file) return;
    this.call.error.set(undefined);
    readText(file).then(
      (text) => this.file.set({ name: file.name, text }),
      () => this.call.fail(this.texts.t('import.unreadable', file.name)),
    );
  }
}
