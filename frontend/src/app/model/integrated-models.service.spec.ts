import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { IntegratedModels, ModelImportState } from '../api.service';
import { ModelStateService } from '../model-state.service';
import { MODEL, QWEN } from '../testing';
import { IntegratedModelsService } from './integrated-models.service';

const IDLE: ModelImportState = { status: 'idle', file: '', kind: '', step: '', done: 0, total: 0, message: '', model: '' };
const LIST: IntegratedModels = { folder: '/home/me/.jtests/llm', server: false, llamaCpp: '', llamaCppArchive: 'llama-b10896-bin-ubuntu-x64.tar.gz', llamaCppPage: 'https://github.com/ggml-org/llama.cpp/releases/tag/b10896', llamaCppToDownload: 16_813_547, downloadable: [QWEN], runnable: false, chosen: '', models: [], importing: IDLE };

describe('IntegratedModelsService', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
  });

  afterEach(() => vi.useRealTimers());

  it('follows an import to its end, whatever view is shown — a failed read tried again —, then reads the model chosen', () => {
    const service = TestBed.inject(IntegratedModelsService);
    const http = TestBed.inject(HttpTestingController);
    http.match('api/model').forEach((request) => request.flush(MODEL));
    service.showImport({ ...IDLE, status: 'running', step: 'Unpacking', done: 1, total: 10 });
    http.expectOne('api/model/integrated').flush({ ...LIST, importing: { ...IDLE, status: 'running', step: 'Unpacking', done: 2, total: 10 } });
    expect(service.importing()).toBe(true);

    vi.advanceTimersByTime(1000);
    http.expectOne('api/model/integrated').flush('down', { status: 502, statusText: 'Bad Gateway' });
    expect(service.importing(), 'one failed read does not end it').toBe(true);
    vi.advanceTimersByTime(2000);
    http.expectOne('api/model/integrated').flush({ ...LIST, server: true, runnable: true, importing: { ...IDLE, status: 'done', message: 'Imported.' } });
    expect(service.importing()).toBe(false);
    const model = http.expectOne('api/model');
    model.flush({ ...MODEL, provider: 'embedded', embedded: true });
    expect(TestBed.inject(ModelStateService).current()?.embedded, 'the model chosen read again').toBe(true);
    vi.advanceTimersByTime(5000);
    http.expectNone('api/model/integrated');
  });

  it('says sizes as a person reads them', () => {
    const service = TestBed.inject(IntegratedModelsService);
    expect([service.size(0), service.size(12_000), service.size(750_000_000), service.size(1_834_426_016)]).toEqual(['0 kB', '12 kB', '750 MB', '1.8 GB']);
  });
});
