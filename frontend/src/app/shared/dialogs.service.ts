import { DestroyRef, Injectable, effect, inject, signal } from '@angular/core';

/** Tests and suites of the site worked on, by name: what an export takes. */
export interface Chosen {
  tests: string[];
  suites: string[];
}

/** The dialog open over the page, and what it starts with. */
export type OpenDialog =
  | { kind: 'export'; chosen: Chosen }
  | { kind: 'import-tests' }
  | { kind: 'import-model' }
  | { kind: 'download-model' }
  | { kind: 'server-certificate'; origin: string };

const NOTHING: Chosen = { tests: [], suites: [] };

/**
 * The page's dialogs — File ▸ Import tests…, Export tests…, Import a model…, Download a model…, and a model's server's
 * certificate —, which the views
 * open too: one dialog for each, wherever it is opened from. The view shown says what it has chosen, the tests checked
 * or the test or suite shown: the export opened from the menu starts with it.
 */
@Injectable({ providedIn: 'root' })
export class DialogsService {
  readonly open = signal<OpenDialog | undefined>(undefined);
  /** Counts the imports of tests done: Build, Tests and Suites read their lists again when it moves. */
  readonly imported = signal(0);
  /** Counts the servers' certificates trusted: Language model lists the server's models again when it moves. */
  readonly certificateTrusted = signal(0);
  private readonly viewChoice = signal<Chosen>(NOTHING);

  /** A view's choice, followed while the view lives — one view at a time: its end clears it. Call it in its constructor. */
  followChoice(chosen: () => Chosen): void {
    const following = effect(() => this.viewChoice.set(chosen()));
    inject(DestroyRef).onDestroy(() => {
      following.destroy();
      this.viewChoice.set(NOTHING);
    });
  }

  /** The export, with those tests and suites chosen; none given, the view's choice. */
  exportTests(chosen?: Chosen): void {
    this.open.set({ kind: 'export', chosen: chosen ?? this.viewChoice() });
  }

  importTests(): void {
    this.open.set({ kind: 'import-tests' });
  }

  importModel(): void {
    this.open.set({ kind: 'import-model' });
  }

  downloadModel(): void {
    this.open.set({ kind: 'download-model' });
  }

  /** The certificate the server at that address shows, to see and trust. */
  serverCertificate(origin: string): void {
    this.open.set({ kind: 'server-certificate', origin });
  }

  close(): void {
    this.open.set(undefined);
  }

  testsImported(): void {
    this.imported.update((count) => count + 1);
  }

  certificateWasTrusted(): void {
    this.certificateTrusted.update((count) => count + 1);
  }
}
