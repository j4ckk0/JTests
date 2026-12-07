import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ModelState, Site } from './api.service';

/** The answers every view's first requests get in the tests: one site, its login set, a model chosen. */
export const SITE: Site = { id: 'shop', name: 'The shop', url: 'https://shop.example/', loginSet: true };
export const MODEL: ModelState = { provider: 'ollama', url: 'http://127.0.0.1:11434', model: 'qwen2.5:7b', remote: false, apiKeySet: false, ready: true, embedded: false, ollamaUrl: 'http://127.0.0.1:11434', claudeModel: 'claude-opus-5-5' };

/** Answers the shared services' first requests: the sites, the model. */
export function answerSharedState(): HttpTestingController {
  const http = TestBed.inject(HttpTestingController);
  http.match('api/sites').forEach((request) => request.flush([SITE]));
  http.match('api/model').forEach((request) => request.flush(MODEL));
  return http;
}
