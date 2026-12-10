import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ApiService, Site } from '../api.service';
import { CallStatus } from '../shared/call-status';
import { DeleteButton } from '../shared/delete-button';
import { SiteMapStatus } from '../shared/site-map-status';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/**
 * The site chosen in Sites' list (/sites/shop), or a new one (/sites/new): its name and address, then its actions —
 * Use this site first, Delete last, asked again in the page —, its login for this session, and its map. A route nothing
 * was chosen for shows how to begin.
 */
@Component({
  selector: 'app-site-detail',
  imports: [RouterLink, CallStatus, DeleteButton, SiteMapStatus],
  template: `
    @if (!id()) {
      <p class="panel muted">Choose a site in the list, or + New site to add one to test.</p>
    } @else if (creating()) {
      <form class="panel stack" (submit)="$event.preventDefault(); create()">
        <div class="detail-head"><h2>New site</h2></div>
        <div class="grid">
          <label class="field">Name <input [value]="name()" (input)="name.set(value($event))" placeholder="My shop" /></label>
          <label class="field">
            Address
            <input type="url" [value]="url()" (input)="url.set(value($event))" placeholder="https://shop.example.com/login" />
          </label>
        </div>
        <p class="muted small">Its address without its login: JTests asks for the login for the session, and never writes it.</p>
        <div class="detail-actions">
          <button type="submit" [disabled]="!!call.busy() || !name().trim() || !url().trim()">Create site</button>
          <button type="button" class="secondary" (click)="leave()">Cancel</button>
        </div>
        <app-call-status [call]="call" />
      </form>
    } @else if (site(); as site) {
      <section class="panel stack">
        <div class="detail-head">
          <h2>{{ site.name }}</h2>
          <span class="muted">{{ site.url }}</span>
          @if (inUse()) {
            <span class="badge passed">in use</span>
          }
        </div>
        <div class="detail-actions">
          <button type="button" (click)="selection.select(site.id)" [disabled]="inUse()"
                  title="The site Build, Tests, Suites and Runs work on">Use this site</button>
          <button type="button" class="secondary" (click)="openSite(site)">Open the site</button>
          <app-delete-button [what]="'the site ' + site.name" consequence="Its runs go too; its tests and suites must be deleted first."
                             [disabled]="!!call.busy()" (confirmed)="remove(site)" />
        </div>
        <app-call-status [call]="call" />

        <form class="stack-tight" (submit)="$event.preventDefault(); save(site)">
          <div class="grid">
            <label class="field">Name <input [value]="name()" (input)="name.set(value($event))" /></label>
            <label class="field">Address <input type="url" [value]="url()" (input)="url.set(value($event))" /></label>
          </div>
          <div class="row">
            <button type="submit" [disabled]="!!call.busy() || !changed() || !name().trim() || !url().trim()">Save</button>
            @if (changed()) {
              <span class="muted">Not saved yet.</span>
              <button type="button" class="link" (click)="reset(site)">Undo the changes</button>
            }
          </div>
        </form>

        <div class="stack-tight">
          <h3>Its login, for this session</h3>
          @if (givingLogin()) {
            <form class="row" (submit)="$event.preventDefault(); setLogin(site)">
              <input autocomplete="off" data-1p-ignore data-lpignore="true" placeholder="login" aria-label="Login" [value]="username()"
                     (input)="username.set(value($event))" />
              <input type="password" autocomplete="off" data-1p-ignore data-lpignore="true" placeholder="password" aria-label="Password"
                     [value]="password()" (input)="password.set(value($event))" />
              <button type="submit" [disabled]="!!call.busy() || !username() || !password()">Use it</button>
              <button type="button" class="link" (click)="closeLogin()">Cancel</button>
            </form>
          } @else {
            <div class="row">
              <span class="badge" [class.passed]="site.loginSet">{{ site.loginSet ? 'given for this session' : 'none given' }}</span>
              <button type="button" class="link" (click)="givingLogin.set(true)">{{ site.loginSet ? 'Change it' : 'Give it' }}</button>
              @if (site.loginSet) {
                <button type="button" class="link" (click)="forget(site)">Forget it</button>
              }
            </div>
          }
          <p class="muted small">
            Kept in memory while JTests runs — never written, never sent to the model — and given to the tests that log in.
          </p>
        </div>

        <div class="stack-tight">
          <h3>Its map</h3>
          <app-site-map-status [site]="site.id" />
        </div>
      </section>
    } @else if (selection.sites().length) {
      <p class="panel">There is no site {{ id() }}. <a routerLink="/sites">Back to the sites</a></p>
    }
  `,
  styles: `
    h3 {
      margin: 0;
      font-size: 1rem;
    }
    .small {
      margin: 0;
    }
  `,
})
export class SiteDetail {
  /** The site's id, as the route gives it; "new" for a site being added; none, nothing chosen. */
  readonly id = input<string>();
  protected readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;
  protected readonly creating = computed(() => this.id() === 'new');
  protected readonly site = computed(() => this.selection.sites().find((site) => site.id === this.id()));
  protected readonly inUse = computed(() => this.site()?.id === this.selection.selectedId());
  /** The site shown's id, once the list has it: what changes only when another site is shown. */
  private readonly shownId = computed(() => this.site()?.id);
  protected readonly name = signal('');
  protected readonly url = signal('');
  protected readonly givingLogin = signal(false);
  protected readonly username = signal('');
  protected readonly password = signal('');
  /** Whether the name or the address differ from the site saved. */
  protected readonly changed = computed(() => {
    const site = this.site();
    return !!site && (this.name() !== site.name || this.url() !== site.url);
  });

  constructor() {
    // another site shown, once the list has it: its fields as saved — its login given or its map analysed keep what is typed
    effect(() => {
      if (!this.shownId()) return;
      untracked(() => this.reset(this.site()!));
    });
    // another route: nothing of the site before — the message of its last call, a login being typed, a new site's form
    effect(() => {
      this.id();
      untracked(() => {
        this.call.error.set(undefined);
        this.givingLogin.set(false);
        this.username.set('');
        this.password.set('');
        if (this.creating()) {
          this.name.set('');
          this.url.set('');
        }
      });
    });
  }

  protected reset(site: Site): void {
    this.name.set(site.name);
    this.url.set(site.url);
  }

  protected create(): void {
    const first = this.selection.sites().length === 0;
    this.call.send('Adding…', this.api.saveSite('', this.name().trim(), this.url().trim()), (site) => {
      this.selection.updated(site);
      if (first) this.selection.select(site.id);
      void this.router.navigate(['/sites', site.id]);
    });
  }

  protected save(site: Site): void {
    this.call.send('Saving…', this.api.saveSite(site.id, this.name().trim(), this.url().trim()), (saved) => {
      this.selection.updated(saved);
      this.reset(saved);
    });
  }

  protected setLogin(site: Site): void {
    this.call.send('…', this.api.setLogin(site.id, this.username(), this.password()), (saved) => {
      this.selection.updated(saved);
      this.closeLogin();
    });
  }

  protected closeLogin(): void {
    this.givingLogin.set(false);
    this.username.set('');
    this.password.set('');
  }

  protected forget(site: Site): void {
    this.call.send('…', this.api.forgetLogin(site.id), (saved) => this.selection.updated(saved));
  }

  protected remove(site: Site): void {
    this.call.send('Deleting…', this.api.deleteSite(site.id), () => {
      this.selection.refreshSites();
      void this.router.navigate(['/sites']);
    });
  }

  protected openSite(site: Site): void {
    window.open(site.url, '_blank', 'noopener');
  }

  protected leave(): void {
    void this.router.navigate(['/sites']);
  }
}
