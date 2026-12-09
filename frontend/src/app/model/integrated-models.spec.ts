import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { IntegratedModels, ModelImportState } from '../api.service';
import { MODEL } from '../testing';
import { IntegratedModelsPanel } from './integrated-models';

const IDLE: ModelImportState = { status: 'idle', file: '', kind: '', step: '', done: 0, total: 0, message: '', model: '' };
const LIST: IntegratedModels = {
  folder: '/home/me/.jtests/llm', server: true, llamaCpp: 'b10896', runnable: true, chosen: 'Qwen3-1.7B-Q8_0.gguf',
  models: [
    { name: 'Mine-Q4.gguf', size: 2_500_000_000, licence: '', carried: false },
    { name: 'Qwen3-1.7B-Q8_0.gguf', size: 1_834_426_016, licence: '/home/me/.jtests/llm/models/Qwen3-1.7B-Q8_0-LICENSE', carried: false },
  ],
  importing: IDLE,
};

describe('IntegratedModelsPanel', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [IntegratedModelsPanel], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  async function shown(list: IntegratedModels) {
    const fixture = TestBed.createComponent(IntegratedModelsPanel);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('api/model/integrated').flush(list);
    http.match('api/model').forEach((request) => request.flush(MODEL));
    await fixture.whenStable();
    fixture.detectChanges();
    return { page: fixture.nativeElement as HTMLElement, http, fixture };
  }

  const button = (page: HTMLElement, text: string) =>
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;

  it('lists the models with their licences, and chooses or removes one', async () => {
    const { page, http, fixture } = await shown(LIST);
    const rows = [...page.querySelectorAll('tr')].map((row) => row.textContent?.replace(/\s+/g, ' ').trim());
    expect(rows[0]).toContain('Mine-Q4.gguf');
    expect(rows[0]).toContain('your own file: check its licence');
    expect(rows[1]).toContain('in use');
    expect(rows[1]).toContain('its licence: /home/me/.jtests/llm/models/Qwen3-1.7B-Q8_0-LICENSE');
    expect(page.textContent).toContain('llama.cpp b10896 is there');
    let chosen = '';
    fixture.componentInstance.chosen.subscribe((model) => (chosen = model.model));

    button(page, 'Use it')?.click();
    const use = http.expectOne((request) => request.url === 'api/model' && request.method === 'POST');
    expect(use.request.body).toEqual({ provider: 'embedded', url: '', model: 'Mine-Q4.gguf', apiKey: '' });
    use.flush({ ...MODEL, provider: 'embedded', url: '', model: 'Mine-Q4.gguf', embedded: true });
    expect(chosen).toBe('Mine-Q4.gguf');
    http.expectOne('api/model/integrated').flush({ ...LIST, chosen: 'Mine-Q4.gguf' });
    fixture.detectChanges();

    button(page, 'Remove')?.click();
    const remove = http.expectOne('api/model/integrated/remove');
    expect(remove.request.body).toEqual({ name: 'Mine-Q4.gguf' });
    remove.flush({ ...LIST, models: [LIST.models[1]] });
    http.expectOne('api/model').flush(MODEL);
    fixture.detectChanges();
    expect(page.textContent).not.toContain('Mine-Q4.gguf');
  });

  it('imports a file chosen in the folders the server lists, and follows the import', async () => {
    const { page, http, fixture } = await shown({ ...LIST, models: [], chosen: '', server: false, runnable: false });
    expect(page.textContent).toContain('None yet: import a model pack');
    button(page, 'Import a model…')?.click();
    const downloads = http.expectOne((request) => request.url === 'api/model/integrated/files');
    expect(downloads.request.params.get('folder')).toBe('');
    downloads.flush({
      folder: '/home/me/Downloads', parent: '/home/me', roots: ['/'], folders: [{ name: 'models', path: '/home/me/Downloads/models' }],
      files: [{ name: 'jtests-1.2.1-model-qwen3-1.7b-linux.tar.gz', path: '/home/me/Downloads/jtests-1.2.1-model-qwen3-1.7b-linux.tar.gz', size: 1_800_000_000, kind: 'pack' }],
    });
    fixture.detectChanges();
    expect(page.textContent).toContain('use only one whose licence allows your use');

    button(page, 'models/')?.click();
    expect(http.expectOne((request) => request.url === 'api/model/integrated/files').request.params.get('folder')).toBe('/home/me/Downloads/models');

    button(page, 'jtests-1.2.1-model-qwen3-1.7b-linux.tar.gz')?.click();
    fixture.detectChanges();
    expect((page.querySelector('input[name="model-file"]') as HTMLInputElement).value).toBe('/home/me/Downloads/jtests-1.2.1-model-qwen3-1.7b-linux.tar.gz');
    button(page, 'Import')?.click();
    const started = http.expectOne('api/model/integrated/import');
    expect(started.request.body).toEqual({ path: '/home/me/Downloads/jtests-1.2.1-model-qwen3-1.7b-linux.tar.gz' });
    started.flush({ ...IDLE, status: 'running', kind: 'pack', step: 'Unpacking the pack', done: 450_000_000, total: 1_800_000_000 });
    fixture.detectChanges();
    expect(page.textContent).toContain('Unpacking the pack — 450 MB of 1.8 GB');

    button(page, 'Cancel')?.click();
    http.expectOne('api/model/integrated/import/cancel').flush({ ...IDLE, status: 'running', total: 1_800_000_000 });
    http.expectOne('api/model/integrated').flush({ ...LIST, models: [], importing: { ...IDLE, status: 'cancelled', message: 'Import cancelled: nothing of it was kept.' } });
    http.expectOne('api/model').flush(MODEL);
    fixture.detectChanges();
    expect(page.textContent).toContain('Import cancelled: nothing of it was kept.');
  });

  it('types a path and says why an import is refused', async () => {
    const { page, http, fixture } = await shown({ ...LIST, models: [], server: false });
    button(page, 'Import a model…')?.click();
    http.expectOne((request) => request.url === 'api/model/integrated/files').flush({ folder: '/home/me', parent: '/home', roots: ['/'], folders: [], files: [] });
    fixture.detectChanges();
    expect(page.textContent).toContain('No model pack nor GGUF model in this folder.');
    const input = page.querySelector('input[name="model-file"]') as HTMLInputElement;
    input.value = '/home/me/Mine.gguf';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button(page, 'Import')?.click();
    http
      .expectOne('api/model/integrated/import')
      .flush({ error: 'A GGUF model runs on llama.cpp, which a model pack brings: import a model pack first, then this model.' }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(page.textContent).toContain('import a model pack first');
  });
});
