import { Component, effect, inject, input, output, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiService, SiteMapView } from '../api.service';
import { SiteSelectionService } from '../site-selection.service';
import { ViewCall, valueOf } from './view-call';

/**
 * A site's map in one line: how many pages it knows, or its analysis under way; with Analyse, Stop and See it. A site
 * whose login was not given this session is asked for it first — or said to have none —: the pages behind a login
 * are mapped logged in.
 */
@Component({
  selector: 'app-site-map-status',
  imports: [RouterLink],
  template: `
    @if (asking()) {
      <form class="ask-login" (submit)="$event.preventDefault(); analyseWithLogin()">
        <span class="muted">To map the pages behind its login, the analysis logs in. Its login, for this session only — never written:</span>
        <span class="row">
          <input autocomplete="off" data-1p-ignore data-lpignore="true" placeholder="login" aria-label="Login" [value]="username()"
            (input)="username.set(value($event))" />
          <input type="password" autocomplete="off" data-1p-ignore data-lpignore="true" placeholder="password" aria-label="Password"
            [value]="password()" (input)="password.set(value($event))" />
          <button type="submit" [disabled]="!!call.busy() || !username() || !password()">Log in and analyse</button>
        </span>
        <span>
          <button type="button" class="link" (click)="start()" [disabled]="!!call.busy()">The site has no login: analyse it</button> ·
          <button type="button" class="link" (click)="asking.set(false)">Cancel</button>
        </span>
      </form>
    } @else if (map(); as map) {
      <p class="map-status muted">
        @if (map.running) {
          <span class="spinner" aria-hidden="true"></span>
          @if (map.naming) {
            {{ map.found }} {{ map.found === 1 ? 'page' : 'pages' }} found: asking the language model what each one is for…
          } @else {
            Analysing the site… {{ map.found }} {{ map.found === 1 ? 'page' : 'pages' }} found{{ map.at ? ', reading ' + map.at : '' }}.
          }
          <button type="button" class="link" (click)="stop()" [disabled]="!!call.busy()">Stop</button>
        } @else if (map.pages) {
          <span class="badge" [class.passed]="map.complete"
            [title]="map.complete ? 'Every page its links lead to is mapped' : 'Some of its pages only: see why below'">
            Its map: {{ map.pages }} {{ map.pages === 1 ? 'page' : 'pages' }}{{ map.complete ? '' : ', in part' }}
          </span>
          analysed {{ map.analysedAt }}.
          <a [routerLink]="['/sites', map.site, 'map']">See it</a> ·
          <button type="button" class="link" (click)="analyse()" [disabled]="!!call.busy()" [title]="hint">Analyse again</button>
        } @else {
          No map yet: it helps the model find the site's pages.
          <button type="button" class="link" (click)="analyse()" [disabled]="!!call.busy()" [title]="hint">Analyse the site</button>
          @if (map.notes) {
            · <a [routerLink]="['/sites', map.site, 'map']">Its notes</a>
          }
        }
        @if (!map.running && map.note) {
          <span class="note">{{ map.note }}
            @if (asksForLogin(map.note)) {
              <button type="button" class="link" (click)="asking.set(true)">Give it and analyse again</button>
            }
          </span>
        }
      </p>
    }
    @if (call.error(); as error) {
      <p class="map-status error" role="alert">{{ error }}</p>
    }
  `,
  styles: `
    .map-status {
      margin: 0.35rem 0 0;
      font-size: 0.85rem;
    }
    .note {
      display: block;
    }
    .ask-login {
      display: flex;
      flex-direction: column;
      gap: 0.35rem;
      margin: 0.35rem 0 0;
      font-size: 0.85rem;
    }
    .ask-login input {
      min-width: 0;
      flex: 1;
    }
    .spinner {
      display: inline-block;
      width: 0.7rem;
      height: 0.7rem;
      border: 2px solid var(--border);
      border-top-color: var(--accent);
      border-radius: 50%;
      vertical-align: -0.1rem;
      animation: spin 0.8s linear infinite;
    }
    @keyframes spin {
      to {
        transform: rotate(360deg);
      }
    }
  `,
})
export class SiteMapStatus {
  readonly site = input.required<string>();
  /** The map each time it is read: a view showing its file follows it. */
  readonly changed = output<SiteMapView>();
  private readonly api = inject(ApiService);
  private readonly selection = inject(SiteSelectionService);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;
  protected readonly map = signal<SiteMapView | null>(null);
  /** Whether the site's login is asked for, before an analysis. */
  protected readonly asking = signal(false);
  protected readonly username = signal('');
  protected readonly password = signal('');
  protected readonly hint = 'JTests follows the site’s links out of sight for a few minutes: analyse only a site you may test.';

  constructor() {
    effect(() => {
      const site = this.site();
      untracked(() => {
        this.map.set(null);
        this.asking.set(false);
        if (site) this.load(site);
      });
    });
    // while the analysis runs, it is read again every second
    effect((onCleanup) => {
      const map = this.map();
      if (!map?.running) return;
      const timer = setTimeout(() => this.load(map.site), 1000);
      onCleanup(() => clearTimeout(timer));
    });
  }

  private load(site: string): void {
    this.api.siteMap(site).subscribe({ next: (map) => this.show(map), error: (error) => this.call.fail(error) });
  }

  private show(map: SiteMapView): void {
    if (map.site !== this.site()) return;
    this.map.set(map);
    this.changed.emit(map);
  }

  /** Analyses the site; its login asked for first when none was given this session. */
  protected analyse(): void {
    const site = this.selection.sites().find((one) => one.id === this.site());
    if (site && !site.loginSet) {
      this.asking.set(true);
      return;
    }
    this.start();
  }

  /** The login given for the session, then the analysis started with it. */
  protected analyseWithLogin(): void {
    this.call.send('…', this.api.setLogin(this.site(), this.username(), this.password()), (saved) => {
      this.selection.updated(saved);
      this.password.set('');
      this.start();
    });
  }

  protected start(): void {
    this.asking.set(false);
    this.call.send('…', this.api.analyseSite(this.site()), (map) => this.show(map));
  }

  /** Whether the analysis ended for want of the site's login. */
  protected asksForLogin(note: string): boolean {
    return note.startsWith('The site asks for a login') || note.startsWith('The login did not work');
  }

  protected stop(): void {
    this.call.send('…', this.api.stopSiteAnalysis(this.site()), (map) => this.show(map));
  }
}
