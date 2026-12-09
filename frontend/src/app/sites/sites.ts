import { Component, inject, signal } from '@angular/core';
import { ApiService, Site } from '../api.service';
import { SiteMapStatus } from '../shared/site-map-status';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** The sites under test: added, renamed, readdressed, removed; each one's login for this session; the one worked on. */
@Component({
  selector: 'app-sites',
  imports: [SiteMapStatus],
  template: `
    <h1>Sites</h1>
    <div class="stack">
      <section class="panel">
        <h2>{{ editing() ? 'Change ' + editing()!.name : 'Add a site' }}</h2>
        <form class="grid" (submit)="$event.preventDefault(); save()">
          <label class="field">Name <input [value]="name()" (input)="name.set(value($event))" placeholder="My shop" /></label>
          <label class="field">
            Address
            <input type="url" [value]="url()" (input)="url.set(value($event))" placeholder="https://shop.example.com/login" />
          </label>
          <div class="row end">
            <button type="submit" [disabled]="!!call.busy() || !name() || !url()">{{ editing() ? 'Save' : 'Add' }}</button>
            @if (editing()) {
              <button type="button" class="link" (click)="edit(undefined)">Cancel</button>
            }
          </div>
        </form>
      </section>

      @if (call.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }

      <section class="panel">
        <table class="list">
          <thead>
            <tr><th>Site</th><th>Address</th><th>Login</th><th>Map</th><th></th></tr>
          </thead>
          <tbody>
            @for (site of selection.sites(); track site.id) {
              <tr>
                <td>
                  <strong>{{ site.name }}</strong>
                  @if (site.id === selection.selectedId()) {
                    <span class="badge passed">worked on</span>
                  }
                </td>
                <td class="muted">{{ site.url }}</td>
                <td>
                  @if (loginFor() === site.id) {
                    <form class="row" (submit)="$event.preventDefault(); setLogin(site.id)">
                      <input autocomplete="off" data-1p-ignore data-lpignore="true" placeholder="login" [value]="username()" (input)="username.set(value($event))" />
                      <input type="password" autocomplete="off" data-1p-ignore data-lpignore="true" placeholder="password" [value]="password()" (input)="password.set(value($event))" />
                      <button type="submit">Use</button>
                      <button type="button" class="link" (click)="loginFor.set('')">Cancel</button>
                    </form>
                  } @else {
                    <span class="badge" [class.passed]="site.loginSet">{{ site.loginSet ? 'set for this session' : 'none' }}</span>
                    <button type="button" class="link" (click)="loginFor.set(site.id)">{{ site.loginSet ? 'change' : 'give it' }}</button>
                    @if (site.loginSet) {
                      <button type="button" class="link" (click)="forget(site.id)">forget</button>
                    }
                  }
                </td>
                <td><app-site-map-status [site]="site.id" /></td>
                <td class="row">
                  <button type="button" class="secondary" (click)="selection.select(site.id)" [disabled]="site.id === selection.selectedId()">
                    Work on it
                  </button>
                  <button type="button" class="secondary" (click)="edit(site)">Change</button>
                  <button type="button" class="danger" (click)="remove(site)">Remove</button>
                </td>
              </tr>
            } @empty {
              <tr><td colspan="5" class="muted">No site yet: add the first one above.</td></tr>
            }
          </tbody>
        </table>
        <p class="muted">
          A login is kept in memory while JTests runs — never written, never sent to the model — and given to the tests
          that log in. The tests are kept in {{ folder() }}.
        </p>
      </section>
    </div>
  `,
  styles: `
    .end {
      align-self: end;
    }
  `,
})
export class Sites {
  protected readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;
  protected readonly editing = signal<Site | undefined>(undefined);
  protected readonly name = signal('');
  protected readonly url = signal('');
  protected readonly loginFor = signal('');
  protected readonly username = signal('');
  protected readonly password = signal('');
  protected readonly folder = signal('');

  constructor() {
    this.api.workspace().subscribe((workspace) => this.folder.set(workspace.folder));
  }

  protected edit(site: Site | undefined): void {
    this.editing.set(site);
    this.name.set(site?.name ?? '');
    this.url.set(site?.url ?? '');
  }

  protected save(): void {
    const first = this.selection.sites().length === 0;
    this.call.send('Saving…', this.api.saveSite(this.editing()?.id ?? '', this.name(), this.url()), (site) => {
      this.selection.updated(site);
      if (first) this.selection.select(site.id);
      this.edit(undefined);
    });
  }

  protected setLogin(site: string): void {
    this.call.send('…', this.api.setLogin(site, this.username(), this.password()), (saved) => {
      this.selection.updated(saved);
      this.password.set('');
      this.loginFor.set('');
    });
  }

  protected forget(site: string): void {
    this.call.send('…', this.api.forgetLogin(site), (saved) => this.selection.updated(saved));
  }

  protected remove(site: Site): void {
    if (!confirm(`Remove ${site.name} from the sites?`)) return;
    this.call.send('Removing…', this.api.deleteSite(site.id), () => this.selection.refreshSites());
  }
}
