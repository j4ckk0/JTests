import { Component, inject, signal } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { ApiService, ModelState, Provider } from '../api.service';
import { ViewCall, valueOf } from '../shared/view-call';
import { ModelStateService } from '../model-state.service';
import { IntegratedModelsPanel } from './integrated-models';

/**
 * The language model Build asks: none, an integrated one (run on this computer by llama.cpp: imported below, or a
 * with-model distribution's), Ollama, a server, or Claude — whose use sends the pages to Anthropic.
 */
@Component({
  selector: 'app-model-view',
  imports: [IntegratedModelsPanel, TextPipe],
  template: `
    <h1>{{ 'model.title' | t }}</h1>
    <section class="panel stack">
      <div class="grid">
        <label class="field">
          {{ 'model.provider' | t }}
          <select [value]="provider()" (change)="pick($any(value($event)))">
            <option value="none">{{ 'model.none' | t }}</option>
            @if (modelState.current()?.embedded || provider() === 'embedded') {
              <option value="embedded">{{ provider() === 'embedded' && model() ? ('model.integratedNamed' | t: model()) : ('model.integrated' | t) }}</option>
            }
            <option value="ollama">{{ 'model.ollama' | t }}</option>
            <option value="openai-compatible">{{ 'model.server' | t }}</option>
            <option value="claude">Claude (Anthropic)</option>
          </select>
        </label>
        @if (provider() === 'ollama' || provider() === 'openai-compatible') {
          <label class="field">{{ 'model.address' | t }} <input [value]="url()" (input)="url.set(value($event))" (change)="listModels()" placeholder="http://127.0.0.1:11434" /></label>
        }
        @if (provider() !== 'none' && provider() !== 'embedded') {
          <label class="field">{{ 'model.model' | t }} <input name="model" autocomplete="off" data-1p-ignore data-lpignore="true" [value]="model()" (input)="model.set(value($event))" placeholder="qwen2.5:7b" /></label>
          <label class="field">
            {{ modelState.current()?.apiKeySet ? ('model.apiKeySet' | t) : provider() === 'claude' ? ('model.apiKeyClaude' | t) : ('model.apiKeyServer' | t) }}
            <!-- new-password: a browser never fills a saved password there, such as a site's login given in JTests -->
            <input type="password" name="api-key" autocomplete="new-password" data-1p-ignore data-lpignore="true" [value]="apiKey()" (input)="apiKey.set(value($event))" />
          </label>
        }
      </div>
      @if (provider() !== 'none' && provider() !== 'embedded') {
        <div class="available stack">
          <div class="row">
            <span class="muted">{{ (provider() === 'claude' ? 'model.claudeModels' : 'model.serverModels') | t }}</span>
            <button type="button" class="link" (click)="listModels()" [disabled]="!!listing.busy()">{{ (available() ? 'model.refresh' : 'model.listThem') | t }}</button>
            @if (listing.busy(); as doing) {
              <span class="busy">{{ doing | t }}</span>
            }
          </div>
          @if (listing.error(); as error) {
            <p class="error" role="alert">{{ error }}</p>
          }
          @if (available(); as models) {
            @if (models.length) {
              <div class="row">
                @for (name of models; track name) {
                  <button type="button" class="model-choice" [class.chosen]="name === model()" (click)="choose(name)">{{ name }}</button>
                }
              </div>
              @if (model() && !models.includes(model())) {
                <p class="error">{{ provider() === 'ollama' ? ('model.notAmongOllama' | t: model()) : ('model.notAmong' | t: model()) }}</p>
              }
            } @else {
              <p class="muted">{{ (provider() === 'ollama' ? 'model.noneYetOllama' : 'model.noneYet') | t }}</p>
            }
          }
        </div>
      }
      @if (provider() === 'embedded') {
        <p class="muted">{{ 'model.integratedHint' | t }}</p>
      }
      @if (provider() === 'claude') {
        <p class="notice">{{ 'model.claudeNotice' | t }}</p>
      }
      <p class="muted">{{ 'model.sizeHint' | t }}</p>
      <div class="row">
        <button type="button" (click)="save()" [disabled]="!!call.busy()">{{ 'model.use' | t }}</button>
        @if (saved()) {
          <span class="badge passed">{{ 'model.saved' | t }}</span>
        }
      </div>
      @if (call.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
    </section>
    <app-integrated-models (changed)="adopt($event)" />
  `,
  styles: `
    .available {
      gap: 0.5rem;
      padding-top: 0.25rem;
    }
    .available p {
      margin: 0;
    }
    button.model-choice {
      background: var(--background);
      color: var(--text);
      border: 1px solid var(--border);
      border-radius: 999px;
      padding: 0.25rem 0.75rem;
      font-size: 0.9rem;
    }
    button.model-choice.chosen {
      background: var(--accent);
      border-color: var(--accent);
      color: #fff;
    }
  `,
})
export class ModelView {
  protected readonly modelState = inject(ModelStateService);
  private readonly api = inject(ApiService);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;
  protected readonly provider = signal<Provider>('none');
  protected readonly url = signal('');
  protected readonly model = signal('');
  protected readonly apiKey = signal('');
  protected readonly saved = signal(false);
  /** The models the provider serves, once asked; undefined until then. */
  protected readonly available = signal<string[] | undefined>(undefined);
  protected readonly listing = new ViewCall();

  constructor() {
    this.api.model().subscribe((model) => {
      this.provider.set(model.provider);
      this.url.set(model.url);
      this.model.set(model.model);
      this.listModels(true);
    });
  }

  /** The defaults of a provider, offered when the user picks it: Ollama's address, Anthropic's current model. */
  protected pick(provider: Provider): void {
    this.provider.set(provider);
    this.saved.set(false);
    const defaults = this.modelState.current();
    // the integrated model chosen before, else none named: the server takes the first one
    if (provider === 'embedded') this.model.set(defaults?.provider === 'embedded' ? defaults.model : '');
    if (provider === 'ollama' && !this.url() && defaults) this.url.set(defaults.ollamaUrl);
    if (provider === 'claude' && !this.model() && defaults) this.model.set(defaults.claudeModel);
    this.available.set(undefined);
    this.listing.error.set(undefined);
    this.listModels(true);
  }

  /**
   * Asks the provider for its models. `onItsOwn`: when the page asks, not the user — then only a server on this
   * computer: a remote one, and Claude, are sent the key, so they wait for a click.
   */
  protected listModels(onItsOwn = false): void {
    const provider = this.provider();
    if (provider === 'none' || provider === 'embedded') return;
    if (onItsOwn && (provider === 'claude' || !onThisComputer(this.url()))) return;
    if (provider !== 'claude' && !this.url().trim()) return;
    this.listing.send(
      'model.asking',
      this.api.availableModels({ provider, url: this.url(), model: '', apiKey: this.apiKey() }),
      (answer) => this.available.set(answer.models),
    );
  }

  /** An integrated model chosen in its panel: the provider shown is the one chosen now. */
  protected adopt(model: ModelState): void {
    this.provider.set(model.provider);
    this.url.set(model.url);
    this.model.set(model.model);
    this.saved.set(true);
  }

  protected choose(name: string): void {
    this.model.set(name);
    this.saved.set(false);
  }

  protected save(): void {
    this.call.send(
      'common.saving',
      this.api.useModel({ provider: this.provider(), url: this.url(), model: this.model(), apiKey: this.apiKey() }),
      (model) => {
        this.modelState.current.set(model);
        this.apiKey.set('');
        this.saved.set(true);
      },
    );
  }
}

/** Whether an address is this computer's: what the page may ask for its models without a click. */
function onThisComputer(address: string): boolean {
  try {
    return ['127.0.0.1', 'localhost', '[::1]'].includes(new URL(address).hostname);
  } catch {
    return false;
  }
}
