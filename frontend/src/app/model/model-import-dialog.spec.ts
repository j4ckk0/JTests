import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { IntegratedModels, ModelImportState } from '../api.service';
import { DialogsService } from '../shared/dialogs.service';
import { MODEL, QWEN } from '../testing';
import { ModelImportDialog } from './model-import-dialog';

const IDLE: ModelImportState = { status: 'idle', file: '', kind: '', step: '', done: 0, total: 0, message: '', model: '' };
const EMPTY: IntegratedModels = { folder: '/home/me/.jtests/llm', server: false, llamaCpp: '', llamaCppArchive: 'llama-b10896-bin-ubuntu-x64.tar.gz', llamaCppPage: 'https://github.com/ggml-org/llama.cpp/releases/tag/b10896', llamaCppToDownload: 16_813_547, downloadable: [QWEN], runnable: false, chosen: '', models: [], importing: IDLE };

describe('ModelImportDialog', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [ModelImportDialog], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  /** The dialog open, the models listed, then Browse clicked: the downloads folder read. */
  async function opened(folder: object) {
    TestBed.inject(DialogsService).importModel();
    const fixture = TestBed.createComponent(ModelImportDialog);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('api/model/integrated').flush(EMPTY);
    http.match('api/model').forEach((request) => request.flush(MODEL));
    const page = fixture.nativeElement as HTMLElement;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;
    http.expectNone((request) => request.url === 'api/model/integrated/files');
    expect(page.querySelector('.chooser'), 'no folder shown before Browse').toBeNull();
    button('Browse…')?.click();
    const downloads = http.expectOne((request) => request.url === 'api/model/integrated/files');
    expect(downloads.request.params.get('folder'), 'nothing typed: the downloads folder').toBe('');
    downloads.flush(folder);
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, http, page, button };
  }

  it('imports a file chosen in the folders the server lists, and follows the import, which Cancel stops', async () => {
    const { fixture, http, page, button } = await opened({
      folder: '/home/me/Downloads', parent: '/home/me', roots: ['/'], folders: [{ name: 'models', path: '/home/me/Downloads/models' }],
      files: [{ name: 'jtests-1.2.1-model-qwen3-1.7b-linux.tar.gz', path: '/home/me/Downloads/jtests-1.2.1-model-qwen3-1.7b-linux.tar.gz', size: 1_800_000_000, kind: 'pack' },
        { name: 'llama-b10896-bin-ubuntu-x64.tar.gz', path: '/home/me/Downloads/llama-b10896-bin-ubuntu-x64.tar.gz', size: 16_800_000, kind: 'llama_cpp' }],
    });
    expect(page.textContent).toContain('use only one whose licence allows your use');
    expect(page.textContent).toContain('llama.cpp first, once: llama-b10896-bin-ubuntu-x64.tar.gz');
    expect(page.textContent).toContain('llama.cpp, 17 MB');
    button('models/')?.click();
    expect(http.expectOne((request) => request.url === 'api/model/integrated/files').request.params.get('folder')).toBe('/home/me/Downloads/models');

    button('jtests-1.2.1-model-qwen3-1.7b-linux.tar.gz')?.click();
    fixture.detectChanges();
    expect((page.querySelector('input[name="model-file"]') as HTMLInputElement).value).toBe('/home/me/Downloads/jtests-1.2.1-model-qwen3-1.7b-linux.tar.gz');
    button('Import')?.click();
    const started = http.expectOne('api/model/integrated/import');
    expect(started.request.body).toEqual({ path: '/home/me/Downloads/jtests-1.2.1-model-qwen3-1.7b-linux.tar.gz' });
    started.flush({ ...IDLE, status: 'running', kind: 'pack', step: 'Unpacking the pack', done: 0, total: 1_800_000_000 });
    fixture.detectChanges();
    expect(page.textContent).toContain('Unpacking the pack — 0 kB of 1.8 GB');
    expect(page.textContent).toContain('It goes on if you close this');
    expect(button('Close')?.disabled, 'closing leaves the import running: never held open').toBe(false);

    button('Cancel')?.click();
    http.expectOne('api/model/integrated/import/cancel').flush({ ...IDLE, status: 'running', total: 1_800_000_000 });
    http.expectOne('api/model/integrated').flush({ ...EMPTY, importing: { ...IDLE, status: 'cancelled', message: 'Import cancelled: nothing of it was kept.' } });
    http.expectOne('api/model').flush(MODEL);
    fixture.detectChanges();
    expect(page.textContent).toContain('Import cancelled: nothing of it was kept.');
  });

  it('browses from the path typed', async () => {
    const { fixture, http, page, button } = await opened({ folder: '/home/me', parent: '/home', roots: ['/'], folders: [], files: [] });
    const input = page.querySelector('input[name="model-file"]') as HTMLInputElement;
    input.value = '/home/me/Téléchargements/Qwen';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button('Browse…')?.click();
    expect(http.expectOne((request) => request.url === 'api/model/integrated/files').request.params.get('folder')).toBe('/home/me/Téléchargements/Qwen');
  });

  it('types a path and says why an import is refused', async () => {
    const { fixture, http, page, button } = await opened({ folder: '/home/me', parent: '/home', roots: ['/'], folders: [], files: [] });
    expect(page.textContent).toContain('Nothing JTests imports in this folder');
    const input = page.querySelector('input[name="model-file"]') as HTMLInputElement;
    input.value = '/home/me/Mine.gguf';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button('Import')?.click();
    http
      .expectOne('api/model/integrated/import')
      .flush({ error: 'A GGUF model runs on llama.cpp: import llama-b10896-bin-ubuntu-x64.tar.gz first, then this model.' }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(page.textContent).toContain('import llama-b10896-bin-ubuntu-x64.tar.gz first');
  });
});
