import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { IntegratedModels, ModelImportState } from '../api.service';
import { DialogsService } from '../shared/dialogs.service';
import { MODEL, QWEN } from '../testing';
import { ModelDownloadDialog } from './model-download-dialog';

const IDLE: ModelImportState = { status: 'idle', file: '', kind: '', step: '', done: 0, total: 0, message: '', model: '' };
const EMPTY: IntegratedModels = {
  folder: '/home/me/.jtests/llm', server: false, llamaCpp: '', llamaCppArchive: 'llama-b10896-bin-ubuntu-x64.tar.gz',
  llamaCppPage: 'https://github.com/ggml-org/llama.cpp/releases/tag/b10896', llamaCppToDownload: 16_813_547, downloadable: [QWEN],
  runnable: false, chosen: '', models: [], importing: IDLE,
};

describe('ModelDownloadDialog', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [ModelDownloadDialog], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  async function opened(list: IntegratedModels) {
    TestBed.inject(DialogsService).downloadModel();
    const fixture = TestBed.createComponent(ModelDownloadDialog);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('api/model/integrated').flush(list);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;
    return { fixture, http, page, button };
  }

  it('says what it fetches, from where, under which licence, before anything is fetched; then follows it, which Cancel stops', async () => {
    const { fixture, http, page, button } = await opened(EMPTY);
    expect(page.textContent).toContain('llama.cpp, which runs the model: llama-b10896-bin-ubuntu-x64.tar.gz, 17 MB, MIT License');
    expect(page.textContent).toContain('from https://github.com/ggml-org/llama.cpp/releases/tag/b10896');
    expect(page.textContent).toContain('Qwen3-1.7B: Qwen3-1.7B-Q8_0.gguf, 1.8 GB, Apache License 2.0 — from https://huggingface.co/Qwen/Qwen3-1.7B-GGUF');
    expect(page.textContent).toContain('/home/me/.jtests/llm: 1.9 GB of the disk');
    http.expectNone('api/model/integrated/download');

    button('Download')?.click();
    const started = http.expectOne('api/model/integrated/download');
    expect(started.request.body).toEqual({ file: 'Qwen3-1.7B-Q8_0.gguf' });
    started.flush({ ...IDLE, status: 'running', kind: 'download', step: 'Downloading Qwen3-1.7B-Q8_0.gguf', done: 900_000_000, total: 1_834_426_016 });
    fixture.detectChanges();
    expect(page.textContent).toContain('Downloading Qwen3-1.7B-Q8_0.gguf — 900 MB of 1.8 GB');
    expect(button('Download'), 'not twice').toBeUndefined();

    button('Cancel')?.click();
    http.expectOne('api/model/integrated/import/cancel').flush({ ...IDLE, status: 'running' });
    http.expectOne('api/model/integrated').flush({ ...EMPTY, importing: { ...IDLE, status: 'cancelled', message: 'Download cancelled: nothing of it was kept.' } });
    http.match('api/model').forEach((request) => request.flush(MODEL));
    fixture.detectChanges();
    expect(page.textContent).toContain('Download cancelled: nothing of it was kept.');
  });

  it('offers the model alone once llama.cpp is there', async () => {
    const { page } = await opened({ ...EMPTY, server: true, llamaCpp: 'b10896', llamaCppToDownload: 0, downloadable: [{ ...QWEN, needs: QWEN.size }] });
    expect(page.textContent).not.toContain('llama.cpp, which runs the model');
    expect(page.textContent).toContain('Qwen3-1.7B: Qwen3-1.7B-Q8_0.gguf');
  });
});
