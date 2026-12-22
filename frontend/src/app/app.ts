import { Component, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { MenuBar, ProgramAbout, ProgramApiService, TextPipe, TextsService, apiErrorMessage } from '@jtools/web';
import { CertificateDialog } from './model/certificate-dialog';
import { ModelDownloadDialog } from './model/model-download-dialog';
import { ModelImportDialog } from './model/model-import-dialog';
import { DialogsService } from './shared/dialogs.service';
import { WorkBar } from './shared/work-bar';
import { ExportDialog } from './transfer/export-dialog';
import { ImportTestsDialog } from './transfer/import-tests-dialog';

/**
 * The frame of every view: the menu bar — File's imports and export among its entries —, the work bar (site, login,
 * model), the views' links, the view, the footer, and the dialog open over them. Its words, as every view's, are the
 * page's texts (api/src/main/resources/…/texts*.properties) in the page's language: `| t`, `| tn` for a count.
 */
@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive, TextPipe, MenuBar, WorkBar, ExportDialog, ImportTestsDialog, ModelImportDialog, ModelDownloadDialog, CertificateDialog],
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  private readonly texts = inject(TextsService);
  protected readonly about = signal<ProgramAbout | undefined>(undefined);
  /** Why the server did not answer, when it did not. */
  protected readonly error = signal<string | undefined>(undefined);
  /** Set once File ▸ Quit has stopped the server: the page then says so and nothing else. */
  protected readonly stopped = signal(false);
  protected readonly dialogs = inject(DialogsService);
  /** Where to get a language model, and JTests' own downloads: pages on GitHub, for a distribution carries no doc/. */
  protected readonly manualPage = 'https://github.com/j4ckk0/JTests/blob/main/doc/USER-MANUAL.md';
  protected readonly modelsPage = 'https://github.com/j4ckk0/JTests/blob/main/doc/MODELS.md';
  protected readonly releasesPage = 'https://github.com/j4ckk0/JTests/releases';
  /** Each third-party component JTests, a model pack or a ready-to-run suite carries: its source, its licence. */
  protected readonly noticePage = 'https://github.com/j4ckk0/JTests/blob/main/NOTICE';
  /** What a distribution, a model pack and a ready-to-run suite carry, file by file, each with its licence's text. */
  protected readonly componentsPage = 'https://github.com/j4ckk0/JTests/blob/main/doc/COMPONENTS.md';

  /** A page of the web opened in a new tab of this browser. */
  protected openPage(url: string): void {
    window.open(url, '_blank', 'noopener');
  }

  constructor() {
    inject(ProgramApiService)
      .about()
      .subscribe({
        next: (about) => this.about.set(about),
        error: (error) => this.error.set(apiErrorMessage(error, this.texts.t('app.unreachable'))),
      });
  }
}
