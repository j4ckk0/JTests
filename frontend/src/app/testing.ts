import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CertificateFacts, DownloadableModel, ModelState, Site } from './api.service';

/** The answers every view's first requests get in the tests: one site, its login set, a model chosen. */
export const SITE: Site = { id: 'shop', name: 'The shop', url: 'https://shop.example/', loginSet: true, variantsMaySend: false };
export const MODEL: ModelState = { provider: 'ollama', url: 'http://127.0.0.1:11434', model: 'qwen2.5:7b', remote: false, apiKeySet: false, ready: true, embedded: false, ollamaUrl: 'http://127.0.0.1:11434', claudeModel: 'claude-opus-5-5' };

/** The model JTests downloads, as the server offers it. */
export const QWEN: DownloadableModel = { name: 'Qwen3-1.7B', file: 'Qwen3-1.7B-Q8_0.gguf', size: 1_834_426_016, licence: 'Apache License 2.0', source: 'https://huggingface.co/Qwen/Qwen3-1.7B-GGUF', needs: 1_884_866_657 };

/** Answers the shared services' first requests: the sites, the model. */
export function answerSharedState(): HttpTestingController {
  const http = TestBed.inject(HttpTestingController);
  http.match('api/sites').forEach((request) => request.flush([SITE]));
  http.match('api/model').forEach((request) => request.flush(MODEL));
  return http;
}

/** A self-signed certificate made for another host, as a model's server often shows. */
export const SELF_SIGNED: CertificateFacts = {
  subject: 'CN=not-this-host',
  issuer: 'CN=not-this-host',
  validFrom: '2026-12-22',
  validUntil: '2027-01-21',
  expired: false,
  selfSigned: true,
  names: ['elsewhere.example'],
  sha256: 'AB:CD:EF',
};
