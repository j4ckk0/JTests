import { Injectable, computed, inject, signal } from '@angular/core';
import { ApiService, ModelState, Site } from './api.service';

const SELECTED_SITE = 'jtests.site';

/**
 * What every view shares: the sites, the one the user works on — remembered by this browser —, and the language
 * model. The server holds them; this keeps the last answer, for the views to show without asking again.
 */
@Injectable({ providedIn: 'root' })
export class WorkspaceService {
  private readonly api = inject(ApiService);

  readonly sites = signal<Site[]>([]);
  readonly selectedId = signal<string>(readSelected());
  readonly site = computed(() => this.sites().find((site) => site.id === this.selectedId()));
  readonly model = signal<ModelState | undefined>(undefined);

  constructor() {
    this.refreshSites();
    this.api.model().subscribe((model) => this.model.set(model));
  }

  refreshSites(): void {
    this.api.sites().subscribe((sites) => {
      this.sites.set(sites);
      if (!sites.some((site) => site.id === this.selectedId()) && sites.length) this.select(sites[0].id);
    });
  }

  select(id: string): void {
    this.selectedId.set(id);
    try {
      localStorage.setItem(SELECTED_SITE, id);
    } catch {
      // a browser that keeps nothing: the choice holds until the page is reloaded
    }
  }

  /** A site as the server answered it after a change: its login set, its name changed. */
  updated(site: Site): void {
    this.sites.update((sites) => (sites.some((s) => s.id === site.id) ? sites.map((s) => (s.id === site.id ? site : s)) : [...sites, site]));
  }
}

function readSelected(): string {
  try {
    return localStorage.getItem(SELECTED_SITE) ?? '';
  } catch {
    return '';
  }
}
