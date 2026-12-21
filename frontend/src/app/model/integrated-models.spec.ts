import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { IntegratedModels, ModelImportState } from '../api.service';
import { DialogsService } from '../shared/dialogs.service';
import { MODEL, QWEN } from '../testing';
import { IntegratedModelsPanel } from './integrated-models';

const IDLE: ModelImportState = { status: 'idle', file: '', kind: '', step: '', done: 0, total: 0, message: '', model: '' };
const LIST: IntegratedModels = {
  folder: '/home/me/.jtests/llm', server: true, llamaCpp: 'b10896', llamaCppArchive: 'llama-b10896-bin-ubuntu-x64.tar.gz', llamaCppPage: 'https://github.com/ggml-org/llama.cpp/releases/tag/b10896', llamaCppToDownload: 16_813_547, downloadable: [QWEN], runnable: true, chosen: 'Qwen3-1.7B-Q8_0.gguf',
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

  it('lists the models with their licences, and chooses or removes one, the model chosen then told to the view', async () => {
    const { page, http, fixture } = await shown(LIST);
    const rows = [...page.querySelectorAll('tr')].map((row) => row.textContent?.replace(/\s+/g, ' ').trim());
    expect(rows[0]).toContain('Mine-Q4.gguf');
    expect(rows[0]).toContain('your own file: check its licence');
    expect(rows[1]).toContain('in use');
    expect(rows[1]).toContain('its licence: /home/me/.jtests/llm/models/Qwen3-1.7B-Q8_0-LICENSE');
    expect(page.textContent).toContain('llama.cpp b10896 is there');
    const told: string[] = [];
    fixture.componentInstance.changed.subscribe((model) => told.push(model.provider + ':' + model.model));

    button(page, 'Use it')?.click();
    const use = http.expectOne((request) => request.url === 'api/model' && request.method === 'POST');
    expect(use.request.body).toEqual({ provider: 'embedded', url: '', model: 'Mine-Q4.gguf', apiKey: '' });
    use.flush({ ...MODEL, provider: 'embedded', url: '', model: 'Mine-Q4.gguf', embedded: true });
    http.expectOne('api/model/integrated').flush({ ...LIST, chosen: 'Mine-Q4.gguf' });
    fixture.detectChanges();

    button(page, 'Delete')?.click();
    fixture.detectChanges();
    expect(page.querySelector('.confirm')?.textContent).toContain('Delete the model Mine-Q4.gguf? Its file and its licence go.');
    ([...page.querySelectorAll('.confirm button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    const remove = http.expectOne('api/model/integrated/remove');
    expect(remove.request.body).toEqual({ name: 'Mine-Q4.gguf' });
    remove.flush({ ...LIST, models: [LIST.models[1]], chosen: 'Qwen3-1.7B-Q8_0.gguf' });
    http.expectOne('api/model').flush({ ...MODEL, provider: 'embedded', url: '', model: 'Qwen3-1.7B-Q8_0.gguf', embedded: true });
    fixture.detectChanges();
    expect(page.textContent).not.toContain('Mine-Q4.gguf');
    expect(told, 'the removed model no longer shown as chosen').toEqual(['embedded:Mine-Q4.gguf', 'embedded:Qwen3-1.7B-Q8_0.gguf']);
  });

  it('opens the import, and shows one under way', async () => {
    const { page, fixture } = await shown({
      ...LIST, models: [], chosen: '', server: false, runnable: false,
      importing: { ...IDLE, status: 'running', file: '/home/me/Downloads/pack.tar.gz', kind: 'pack', step: 'Unpacking the pack', done: 450_000_000, total: 1_800_000_000 },
    });
    expect(page.textContent).toContain('None yet: download one, or import llama.cpp');
    expect(page.textContent).toContain('Importing /home/me/Downloads/pack.tar.gz: Unpacking the pack — 450 MB of 1.8 GB');
    expect(button(page, 'Import a model…')?.disabled).toBe(true);
    button(page, 'Show it')?.click();
    expect(TestBed.inject(DialogsService).open()).toEqual({ kind: 'import-model' });
    fixture.destroy();
  });

  it('deletes every model ticked, never one carried beside the program', async () => {
    const carried = { name: 'Carried.gguf', size: 1_000, licence: '/opt/jtests/llm/LICENSE', carried: true };
    const { page, http, fixture } = await shown({ ...LIST, models: [...LIST.models, carried] });
    expect(page.querySelectorAll('td.check input').length, 'the carried one has no box').toBe(2);
    page.querySelector<HTMLInputElement>('app-check-all input')!.click();
    fixture.detectChanges();
    expect(page.querySelector('.bulk')?.textContent).toContain('2 chosen');
    ([...page.querySelectorAll('.bulk button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(page.querySelector('.confirm')?.textContent).toContain('Delete 2 models? Their files and their licences go.');
    ([...page.querySelectorAll('.confirm button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    http.expectOne((request) => request.url === 'api/model/integrated/remove' && request.body.name === 'Mine-Q4.gguf').flush({ ...LIST, models: [LIST.models[1], carried] });
    http.expectOne((request) => request.url === 'api/model/integrated/remove' && request.body.name === 'Qwen3-1.7B-Q8_0.gguf').flush({ ...LIST, chosen: '', models: [carried] });
    http.expectOne('api/model').flush(MODEL);
    fixture.detectChanges();
    expect(page.querySelectorAll('tr').length).toBe(1);
    expect(page.querySelector('.bulk')).toBeNull();
  });
});
