import { Injectable, OnDestroy, computed, inject, signal } from '@angular/core';
import { TextsService, apiErrorMessage } from '@jtools/web';
import { ApiService, ImportStatus, IntegratedModels, ModelImportState } from '../api.service';
import { ModelStateService } from '../model-state.service';

/**
 * The integrated models as the server last listed them, with the import of a model under way or the last one — for
 * Language model's list and the Download a model… and Import a model… dialogs alike. While an import runs, the list
 * is read every second until it ends, whatever view is shown, a read that fails tried again rather than given up;
 * once it ends, the model chosen is read again, for the import may have made the integrated model possible.
 */
@Injectable({ providedIn: 'root' })
export class IntegratedModelsService implements OnDestroy {
  private readonly api = inject(ApiService);
  private readonly modelState = inject(ModelStateService);
  private readonly texts = inject(TextsService);
  readonly list = signal<IntegratedModels | undefined>(undefined);
  readonly importing = computed(() => this.list()?.importing.status === 'running');
  /** Why the last read of the list failed; cleared by the next one that does not. */
  readonly error = signal<string | undefined>(undefined);
  private lastStatus: ImportStatus | undefined;
  private timer: ReturnType<typeof setTimeout> | undefined;

  refresh(): void {
    clearTimeout(this.timer);
    this.api.integratedModels().subscribe({
      next: (list) => this.show(list),
      error: (error) => {
        this.error.set(apiErrorMessage(error));
        if (this.importing()) this.readAgain(2000);
      },
    });
  }

  /** A list the server answered: shown, and followed while its import runs. */
  show(list: IntegratedModels): void {
    const before = this.lastStatus;
    this.lastStatus = list.importing.status;
    this.list.set(list);
    this.error.set(undefined);
    if (list.importing.status === 'running') {
      this.readAgain(1000);
    } else if (before === 'running') {
      this.api.model().subscribe((model) => this.modelState.current.set(model));
    }
  }

  /** The import's state, as starting or cancelling it answers: shown at once, then followed. */
  showImport(state: ModelImportState): void {
    const list = this.list();
    if (list) this.show({ ...list, importing: state });
    else this.refresh();
  }

  /** A size as a person reads it, in the page's language: 1.8 GB, 750 MB, 12 kB (« 1.8 Go »). */
  size(bytes: number): string {
    if (bytes >= 1e9) return this.texts.t('modelImport.gigabytes', (bytes / 1e9).toFixed(1));
    if (bytes >= 1e6) return this.texts.t('modelImport.megabytes', Math.round(bytes / 1e6));
    return this.texts.t('modelImport.kilobytes', Math.round(bytes / 1e3));
  }

  ngOnDestroy(): void {
    clearTimeout(this.timer);
  }

  private readAgain(milliseconds: number): void {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.refresh(), milliseconds);
  }
}
