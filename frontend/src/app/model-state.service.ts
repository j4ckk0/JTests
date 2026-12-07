import { Injectable, inject, signal } from '@angular/core';
import { ApiService, ModelState } from './api.service';

/** The language model chosen, as the server last answered it: the work bar shows it, the chat and the model view use it. */
@Injectable({ providedIn: 'root' })
export class ModelStateService {
  private readonly api = inject(ApiService);

  readonly current = signal<ModelState | undefined>(undefined);

  constructor() {
    this.api.model().subscribe((model) => this.current.set(model));
  }
}
