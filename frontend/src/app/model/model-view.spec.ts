import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MODEL } from '../testing';
import { ModelView } from './model-view';

describe('ModelView', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [ModelView], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  it('offers the models Ollama serves, and says when the one saved is not among them', async () => {
    const fixture = TestBed.createComponent(ModelView);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    // a model name a password manager filled in, saved before
    http.match('api/model').forEach((request) => request.flush({ ...MODEL, model: 'standard_user' }));
    const asked = http.expectOne('api/model/available');
    expect(asked.request.body).toEqual({ provider: 'ollama', url: MODEL.url, model: '', apiKey: '', unasked: true });
    asked.flush({ models: ['llama3.2-vision', 'qwen2.5:7b'] });
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const choices = [...page.querySelectorAll('button.model-choice')];
    expect(choices.map((button) => button.textContent?.trim())).toEqual(['llama3.2-vision', 'qwen2.5:7b']);
    expect(page.textContent).toContain('“standard_user” is not among them');

    (choices[1] as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(page.textContent).not.toContain('is not among them');
    [...page.querySelectorAll('button')].find((button) => button.textContent?.trim() === 'Use this model')?.click();
    expect(http.expectOne((request) => request.url === 'api/model' && request.method === 'POST').request.body.model).toBe('qwen2.5:7b');
  });

  it('asks a remote server for its models only when the user clicks', async () => {
    const fixture = TestBed.createComponent(ModelView);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.match('api/model').forEach((request) => request.flush({ ...MODEL, provider: 'openai-compatible', url: 'https://models.example/v1' }));
    await fixture.whenStable();
    fixture.detectChanges();
    // the page asks on its own; the server, not the page, says the key waits for a click
    const unasked = http.expectOne('api/model/available');
    expect(unasked.request.body.unasked).toBe(true);
    unasked.flush({ askFirst: true });
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelectorAll('button.model-choice').length).toBe(0);
    ([...(fixture.nativeElement as HTMLElement).querySelectorAll('button')].find((b) => b.textContent?.trim() === 'list them') as HTMLButtonElement).click();
    const clicked = http.expectOne('api/model/available');
    expect(clicked.request.body.url).toBe('https://models.example/v1');
    expect(clicked.request.body.unasked).toBe(false);
  });
});
