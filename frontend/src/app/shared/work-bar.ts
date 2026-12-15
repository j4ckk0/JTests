import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService } from '../api.service';
import { ModelStateService } from '../model-state.service';
import { SiteSelectionService } from '../site-selection.service';
import { ViewCall, valueOf } from './view-call';

/**
 * The bar above every view: the site worked on, its login for this session — given from here, in memory on the
 * server only —, and the language model.
 */
@Component({
  selector: 'app-work-bar',
  imports: [RouterLink, TextPipe],
  template: `
    <label class="inline">
      {{ 'workBar.site' | t }}
      <select (change)="selection.select(value($event))" [attr.aria-label]="'workBar.siteLabel' | t">
        @for (site of selection.sites(); track site.id) {
          <option [value]="site.id" [selected]="site.id === selection.selectedId()">{{ site.name }}</option>
        } @empty {
          <option value="">{{ 'workBar.noSite' | t }}</option>
        }
      </select>
    </label>
    @if (selection.site(); as site) {
      <span class="muted url">{{ site.url }}</span>
      <button type="button" class="chip" [class.set]="site.loginSet" (click)="loginOpen.set(!loginOpen())">
        {{ (site.loginSet ? 'workBar.loginSet' : 'workBar.noLogin') | t }}
      </button>
    } @else {
      <a routerLink="/sites">{{ 'workBar.addSite' | t }}</a>
    }
    <span class="grow"></span>
    <a routerLink="/model" class="chip" [class.set]="modelState.current()?.ready">
      {{ !modelState.current()?.ready ? ('workBar.noModel' | t) : modelState.current()?.provider === 'embedded' ? ('workBar.modelIntegrated' | t) : ('workBar.model' | t: modelState.current()?.model) }}
    </a>
    @if (loginOpen() && selection.site(); as site) {
      <form class="login panel" (submit)="$event.preventDefault(); saveLogin(site.id)">
        <strong>{{ 'workBar.loginOf' | t: site.name }}</strong>
        <label class="field">{{ 'login.username' | t }} <input autocomplete="off" data-1p-ignore data-lpignore="true" [value]="username()" (input)="username.set(value($event))" /></label>
        <label class="field">
          {{ 'login.password' | t }}
          <input type="password" autocomplete="off" data-1p-ignore data-lpignore="true" [value]="password()" (input)="password.set(value($event))" />
        </label>
        <p class="muted">{{ 'login.kept' | t }}</p>
        <div class="row">
          <button type="submit" [disabled]="!!call.busy()">{{ 'login.use' | t }}</button>
          @if (site.loginSet) {
            <button type="button" class="secondary" (click)="forget(site.id)">{{ 'login.forget' | t }}</button>
          }
          <button type="button" class="link" (click)="loginOpen.set(false)">{{ 'common.close' | t }}</button>
        </div>
        @if (call.error(); as error) {
          <p class="error">{{ error }}</p>
        }
      </form>
    }
  `,
  styles: `
    :host {
      position: relative;
      display: flex;
      align-items: center;
      gap: 0.75rem;
      flex-wrap: wrap;
      padding: 0.5rem 1.5rem;
      background: var(--surface);
      border-bottom: 1px solid var(--border);
    }
    .url {
      max-width: 22rem;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .chip {
      padding: 0.2rem 0.7rem;
      border-radius: 999px;
      border: 1px solid var(--border);
      background: var(--error-fill);
      color: var(--error-text);
      font-size: 0.85rem;
      text-decoration: none;
    }
    .chip.set {
      background: var(--ok-fill);
      color: var(--ok-text);
    }
    .login {
      position: absolute;
      top: 100%;
      left: 1.5rem;
      z-index: 10;
      display: flex;
      flex-direction: column;
      gap: 0.6rem;
      width: 20rem;
      box-shadow: 0 6px 20px rgba(0, 0, 0, 0.18);
    }
  `,
})
export class WorkBar {
  protected readonly selection = inject(SiteSelectionService);
  protected readonly modelState = inject(ModelStateService);
  private readonly api = inject(ApiService);
  protected readonly call = new ViewCall();
  protected readonly loginOpen = this.selection.loginOpen;
  protected readonly username = signal('');
  protected readonly password = signal('');
  protected readonly value = valueOf;

  protected saveLogin(site: string): void {
    this.call.send('common.working', this.api.setLogin(site, this.username(), this.password()), (saved) => {
      this.selection.updated(saved);
      this.password.set('');
      this.loginOpen.set(false);
    });
  }

  protected forget(site: string): void {
    this.call.send('common.working', this.api.forgetLogin(site), (saved) => {
      this.selection.updated(saved);
      this.username.set('');
      this.loginOpen.set(false);
    });
  }
}
