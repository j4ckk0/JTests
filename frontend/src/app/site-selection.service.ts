import { Injectable, computed, inject, signal } from '@angular/core';
import { ApiService, Site } from './api.service';

const SELECTED_SITE = 'jtests.site';

/**
 * The sites, and the one the user works on — remembered by this browser —, which every view shows. The server holds
 * the sites; this keeps its last answer, for the views to show without asking again.
 */
@Injectable({ providedIn: 'root' })
export class SiteSelectionService {
  private readonly api = inject(ApiService);

  readonly sites = signal<Site[]>([]);
  readonly selectedId = signal<string>(readSelected());
  readonly site = computed(() => this.sites().find((site) => site.id === this.selectedId()));
  /** Whether the work bar shows its form for the site's login: any view may open it, where it asks for the login. */
  readonly loginOpen = signal(false);

  constructor() {
    this.refreshSites();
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
