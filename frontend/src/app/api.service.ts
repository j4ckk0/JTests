import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** One step of a guide, as the server checked it. */
export interface Step {
  number: number;
  action: string;
  /** The element, as a person reads it: button "Save"; null for navigate. */
  target: string | null;
  value: string | null;
  caption: string;
  /** The step as a person reads it: click link "Orders" — a fill's value left out. */
  shown: string;
  /** A check (expect_visible, expect_text): what makes the guide a test. */
  check: boolean;
  /** A plan step's expected result: the check made once it is done; null when it has none. */
  expected?: Step | null;
}

/** The chat (GET api/chat, and the answer of every chat action). */
export interface GuideState {
  site: string;
  connection: 'disconnected' | 'logged-in' | 'login-by-hand';
  url: string;
  message: string;
  request: string;
  /** The test's login, its step 1, when it has one; the request's steps are numbered after it. */
  login: TestLogin | null;
  /** The number of the first step after the login: 2 when the test logs in, else 1. */
  firstStepNumber: number;
  steps: Step[];
  proposal: Step | null;
  /** The last step waits for its expected result: the proposal, when there is one, is that check. */
  expecting: boolean;
  /** A saved test shown step by step, when one is. */
  demo: DemoState | null;
  finished: string | null;
  /** The class name the test would be saved under. */
  testName: string;
  checks: number;
  testSource: string;
}

/** A saved test's plan, as its detail view edits it. */
export interface TestPlan {
  hasLogin: boolean;
  /** The number the login bears: step 1. */
  loginStep: number;
  /** The number of the first step after the login. */
  firstStepNumber: number;
  loginByHand: boolean;
  url: string;
  /** Numbered after the login, each with its expected result. */
  steps: Step[];
}

/** A step of a plan as edited: its index in the saved plan, its explanation, whether it keeps its expected result. */
export interface PlanEdit {
  from: number;
  caption: string;
  expected: boolean;
}

/** A saved test's plan shown step by step in the chat's browser. */
export interface DemoState {
  test: string;
  request: string;
  /** It logs in first, done as the demo starts: step {@link loginStep}. */
  hasLogin: boolean;
  loginStep: number;
  steps: Step[];
  /** The step Next does; 0 once over. */
  current: number;
  over: boolean;
  /** Why it stopped before its end. */
  failure: string | null;
}

/** The test's login: the steps that fill its form (never the login itself), or a login by hand. */
export interface TestLogin {
  /** The step it is: 1. */
  number: number;
  steps: Step[];
  byHand: boolean;
  /** It was missing when the guide started: JTests did it then, and says so. */
  added: boolean;
}

export type Provider = 'none' | 'embedded' | 'ollama' | 'openai-compatible' | 'claude';

/** The language model chosen; never its API key, only whether one is set. */
export interface ModelState {
  provider: Provider;
  url: string;
  model: string;
  /** Whether what it is asked leaves this computer. */
  remote: boolean;
  apiKeySet: boolean;
  ready: boolean;
  /** Whether this JTests carries an integrated model (a "with model" distribution). */
  embedded: boolean;
  /** What the page offers when the user picks Ollama, or Claude. */
  ollamaUrl: string;
  claudeModel: string;
}

export interface ModelChoice {
  provider: Provider;
  url: string;
  model: string;
  /** Empty: the key set before for the same provider and address is kept. */
  apiKey: string;
}

/** A site under test; whether its login was given this session, never the login. */
export interface Site {
  id: string;
  name: string;
  url: string;
  loginSet: boolean;
}

export interface SavedTest {
  name: string;
  request: string;
  created: string;
  /** How many checks it has; -1 for a test written by hand. */
  checks: number;
  byHand: boolean;
  /** passed, failed, skipped… or empty if never run. */
  lastStatus: string;
  lastRunAt: string;
  /** Its plan is kept: Demo can show it. */
  hasPlan: boolean;
  /** Its file was changed by hand since JTests wrote it: its plan no longer describes it. */
  editedByHand: boolean;
}

export interface TestSuite {
  name: string;
  title: string;
  tests: string[];
}

export interface TestResult {
  testClass: string;
  /** The plan's step it is, 1 for the login; 0 for a test written by hand. */
  step: number;
  displayName: string;
  status: string;
  durationMs: number;
  message: string | null;
  trace: string | null;
}

export type RunStatus = 'running' | 'passed' | 'failed' | 'cancelled' | 'skipped' | 'error';

export interface Run {
  id: string;
  site: string;
  title: string;
  /** The browser it ran in: chromium, chrome or msedge. */
  browser: string;
  classes: string[];
  status: RunStatus;
  startedAt: string;
  endedAt: string;
  /** The test under way. */
  running: string;
  /** Why the run could not run. */
  error: string;
  passed: number;
  failed: number;
  skipped: number;
  /** In a run's detail only. */
  results?: TestResult[];
  output?: string[];
  /** The pictures its failed steps left, by name: OrderTea-step-4.png. In a run's detail only. */
  screenshots?: string[];
}

/** The page's DOM as the guided browser holds it: the main document, then each frame's. */
export interface PageDom {
  url: string;
  frames: { url: string; html: string }[];
  /** The documents as one text, each under a comment naming its address. */
  text: string;
}

/**
 * The page's only door to the server's business: one method per endpoint of the API (JTestsApi, GuideApi and
 * WorkbenchApi on the server); the endpoints every program has — api/about, api/settings, api/quit — are
 * @jtools/web's ProgramApiService. The page decides nothing — it shows what these answer and sends what the user
 * asks. The paths are relative to the page's base href, so the page works under any prefix the server is given.
 */
@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  // the language model

  model(): Observable<ModelState> {
    return this.http.get<ModelState>('api/model');
  }

  useModel(choice: ModelChoice): Observable<ModelState> {
    return this.http.post<ModelState>('api/model', choice);
  }

  /** The models a provider serves, asked of it with the key typed, else the one kept: the names to choose from. */
  availableModels(choice: ModelChoice): Observable<{ models: string[] }> {
    return this.http.post<{ models: string[] }>('api/model/available', choice);
  }

  // the sites and their logins

  workspace(): Observable<{ folder: string }> {
    return this.http.get<{ folder: string }>('api/workspace');
  }

  sites(): Observable<Site[]> {
    return this.http.get<Site[]>('api/sites');
  }

  /** Adds a site (id empty) or changes one. */
  saveSite(id: string, name: string, url: string): Observable<Site> {
    return this.http.post<Site>('api/sites/save', { id, name, url });
  }

  deleteSite(site: string): Observable<unknown> {
    return this.http.post('api/sites/delete', { site });
  }

  /** The site's login for this session: kept in the server's memory, never written, never answered. */
  setLogin(site: string, username: string, password: string): Observable<Site> {
    return this.http.post<Site>('api/sites/login', { site, username, password });
  }

  forgetLogin(site: string): Observable<Site> {
    return this.http.post<Site>('api/sites/logout', { site });
  }

  // the tests and suites

  tests(site: string): Observable<SavedTest[]> {
    return this.http.get<SavedTest[]>('api/tests', { params: { site } });
  }

  /** A test's or a suite's Java source. */
  source(site: string, name: string): Observable<{ name: string; source: string }> {
    return this.http.get<{ name: string; source: string }>('api/tests/source', { params: { site, name } });
  }

  testPlan(site: string, name: string): Observable<TestPlan> {
    return this.http.get<TestPlan>('api/tests/plan', { params: { site, name } });
  }

  /** The plan edited, its test file written again from it and compiled. */
  savePlan(site: string, name: string, steps: PlanEdit[]): Observable<SavedTest> {
    return this.http.post<SavedTest>('api/tests/plan', { site, name, steps });
  }

  deleteTest(site: string, name: string): Observable<unknown> {
    return this.http.post('api/tests/delete', { site, name });
  }

  suites(site: string): Observable<TestSuite[]> {
    return this.http.get<TestSuite[]>('api/suites', { params: { site } });
  }

  saveSuite(site: string, name: string, title: string, tests: string[]): Observable<TestSuite> {
    return this.http.post<TestSuite>('api/suites/save', { site, name, title, tests });
  }

  deleteSuite(site: string, name: string): Observable<unknown> {
    return this.http.post('api/suites/delete', { site, name });
  }

  // the runs

  runs(site: string): Observable<Run[]> {
    return this.http.get<Run[]>('api/runs', { params: { site } });
  }

  run(site: string, id: string): Observable<Run> {
    return this.http.get<Run>('api/runs/one', { params: { site, id } });
  }

  /** Runs tests, or a suite; watch: the browser shown, slowed down. */
  startRun(site: string, tests: string[], suite: string, watch: boolean): Observable<Run> {
    return this.http.post<Run>('api/runs/start', { site, tests, suite, watch });
  }

  /** A run's bug report, in Markdown: what failed, expected and what happened, the steps to reproduce it. */
  runReport(site: string, id: string): Observable<string> {
    return this.http.get('api/runs/report', { params: { site, id }, responseType: 'text' });
  }

  /** The address of a screenshot a run's failed step left, for an image or a link. */
  screenshotUrl(site: string, id: string, name: string): string {
    return `api/runs/screenshot?site=${encodeURIComponent(site)}&id=${encodeURIComponent(id)}&name=${encodeURIComponent(name)}`;
  }

  cancelRun(id: string): Observable<unknown> {
    return this.http.post('api/runs/cancel', { id });
  }

  // the chat

  guideState(): Observable<GuideState> {
    return this.http.get<GuideState>('api/chat');
  }

  connect(site: string): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/connect', { site });
  }

  confirmLoggedIn(): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/connect/confirm', {});
  }

  disconnect(): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/disconnect', {});
  }

  startGuide(request: string): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/guide', { request });
  }

  proposeNext(): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/next', {});
  }

  performProposal(): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/perform', {});
  }

  rejectProposal(reason: string): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/reject', { reason });
  }

  /** Shows a saved test's plan in the chat's browser, step by step. */
  startDemo(site: string, test: string): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/demo', { site, test });
  }

  /** Does the step shown and checks its expected result, then shows the next. */
  demoNext(): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/demo/next', {});
  }

  stopDemo(): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/demo/stop', {});
  }

  /** The last step kept without an expected result. */
  skipExpected(): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/expected/skip', {});
  }

  /** A new chat: the request and its steps cleared, the browser kept where it is. */
  resetChat(): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/reset', {});
  }

  replay(pauseMs: number): Observable<GuideState> {
    return this.http.post<GuideState>('api/chat/replay', { pauseMs });
  }

  /** Saves the chat's guide as a test of its site. */
  saveGuide(name: string): Observable<SavedTest> {
    return this.http.post<SavedTest>('api/chat/save', { name });
  }

  dom(): Observable<PageDom> {
    return this.http.get<PageDom>('api/chat/page/dom');
  }

  /** The model's analysis of the page, seen as a screenshot or as its DOM. */
  analyse(question: string, view: 'screenshot' | 'dom'): Observable<{ question: string; answer: string }> {
    return this.http.post<{ question: string; answer: string }>('api/chat/page/analyse', { question, view });
  }
}
