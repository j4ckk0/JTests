import { Component, inject, signal } from '@angular/core';
import { ApiService, Provider } from '../api.service';
import { ViewCall, valueOf } from '../shared/view-call';
import { ModelStateService } from '../model-state.service';

/** The language model the chat asks: none, the integrated one (a "with model" distribution), Ollama, a server, or Claude — whose use sends the pages to Anthropic. */
@Component({
  selector: 'app-model-view',
  template: `
    <h1>Language model</h1>
    <section class="panel stack">
      <div class="grid">
        <label class="field">
          Provider
          <select [value]="provider()" (change)="pick($any(value($event)))">
            <option value="none">None</option>
            @if (modelState.current()?.embedded) {
              <option value="embedded">The integrated model (Qwen3-1.7B, on this computer)</option>
            }
            <option value="ollama">Ollama, on this computer</option>
            <option value="openai-compatible">A server (OpenAI-compatible: vLLM, llama.cpp, LM Studio…)</option>
            <option value="claude">Claude (Anthropic)</option>
          </select>
        </label>
        @if (provider() === 'ollama' || provider() === 'openai-compatible') {
          <label class="field">Address <input [value]="url()" (input)="url.set(value($event))" placeholder="http://127.0.0.1:11434" /></label>
        }
        @if (provider() !== 'none' && provider() !== 'embedded') {
          <label class="field">Model <input name="model" autocomplete="off" data-1p-ignore data-lpignore="true" [value]="model()" (input)="model.set(value($event))" placeholder="qwen2.5:7b" /></label>
          <label class="field">
            API key
            {{ modelState.current()?.apiKeySet ? '(set; type another to replace it)' : provider() === 'claude' ? '(else ANTHROPIC_API_KEY)' : '(if the server asks one)' }}
            <!-- new-password: a browser never fills a saved password there, such as a site's login given in JTests -->
            <input type="password" name="api-key" autocomplete="new-password" data-1p-ignore data-lpignore="true" [value]="apiKey()" (input)="apiKey.set(value($event))" />
          </label>
        }
      </div>
      @if (provider() === 'embedded') {
        <p class="muted">
          Carried by this JTests and run on this computer by llama.cpp: nothing leaves it. A small model, on the
          processor: it guides simple flows, answers in seconds to a minute, and does not read screenshots.
        </p>
      }
      @if (provider() === 'claude') {
        <p class="notice">
          With Claude, what JTests reads of the site — its pages' structure and DOM, the screenshots you analyse, your
          requests — is sent to Anthropic. The site's login is never sent. The API key stays in memory, never on disk.
        </p>
      }
      <p class="muted">
        A model that reads images (llama3.2-vision, qwen2.5vl, Claude) can also analyse screenshots; any can guide and
        analyse the DOM. A larger model guides better.
      </p>
      <div class="row">
        <button type="button" (click)="save()" [disabled]="!!call.busy()">Use this model</button>
        @if (saved()) {
          <span class="badge passed">saved</span>
        }
      </div>
      @if (call.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
    </section>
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

  constructor() {
    this.api.model().subscribe((model) => {
      this.provider.set(model.provider);
      this.url.set(model.url);
      this.model.set(model.model);
    });
  }

  /** The defaults of a provider, offered when the user picks it: Ollama's address, Anthropic's current model. */
  protected pick(provider: Provider): void {
    this.provider.set(provider);
    this.saved.set(false);
    const defaults = this.modelState.current();
    if (provider === 'ollama' && !this.url() && defaults) this.url.set(defaults.ollamaUrl);
    if (provider === 'claude' && !this.model() && defaults) this.model.set(defaults.claudeModel);
  }

  protected save(): void {
    this.call.send(
      'Saving…',
      this.api.useModel({ provider: this.provider(), url: this.url(), model: this.model(), apiKey: this.apiKey() }),
      (model) => {
        this.modelState.current.set(model);
        this.apiKey.set('');
        this.saved.set(true);
      },
    );
  }
}
