import { Component, inject, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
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
  imports: [Dialog, ImportPanel, RouterLink],
  template: `
    <app-dialog title="Import tests" [wide]="true" [locked]="!!panel()?.busy()" (closed)="dialogs.close()">
      @if (selection.site(); as site) {
        @if (file(); as file) {
          <app-import-panel [file]="file" (imported)="dialogs.testsImported()" />
        } @else {
          <p>
            A JTests file (<code>.jtests.json</code>), exported from a JTests: its tests and suites come into {{ site.name }},
            once you have seen what the import would do.
          </p>
        }
        @if (call.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
        <div class="row end">
          <button type="button" [class.secondary]="!!file()" (click)="picker.click()" [disabled]="!!panel()?.busy()">
            {{ file() ? 'Another file…' : 'Choose a JTests file…' }}
          </button>
          <button type="button" class="secondary" (click)="dialogs.close()" [disabled]="!!panel()?.busy()">Close</button>
        </div>
        <input #picker type="file" accept=".json,application/json" hidden aria-label="The JTests file to import" (change)="chooseFile(picker)" />
      } @else {
        <p>Add the site to test first, in <a routerLink="/sites" (click)="dialogs.close()">Sites</a>.</p>
      }
    </app-dialog>
  `,
})
export class ImportTestsDialog {
  protected readonly dialogs = inject(DialogsService);
  protected readonly selection = inject(SiteSelectionService);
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
      () => this.call.fail(`${file.name} could not be read.`),
    );
  }
}
