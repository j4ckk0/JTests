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

/** One line of the conversation: the user's, or JTests' saying what it does (info), did (done), or could not do (problem). */
export interface ChatEntry {
  /**
   * queued: the user's, sent while JTests worked, taken once it has finished. login-needed: a problem the site's login
   * settles, none given this session — the page offers to give it there.
   */
  kind: 'user' | 'queued' | 'info' | 'done' | 'problem' | 'login-needed';
  text: string;
}

/** The chat (GET api/chat, and the answer of every chat action): the test it works on, its steps and the conversation. */
export interface BuildState {
  site: string;
  connection: 'disconnected' | 'logged-in' | 'login-by-hand';
  url: string;
  message: string;
  /** The test worked on: a saved one, or a new one saved once its first step is added; empty for none. */
  testName: string;
  request: string;
  /** Opening the site: step 1 of every test. */
  open: { number: number; url: string };
  /** The test's login, step 2, when it has one; its other steps are numbered after it. */
  login: TestLogin | null;
  /** The number of the first step after opening the site and the login: 3 when the test logs in, else 2. */
  firstStepNumber: number;
  steps: Step[];
  checks: number;
  testSource: string;
  /** The browser is where the last step left it. */
  ready: boolean;
  /** The test played in a browser window, step by step, when it is. */
  demo: DemoState | null;
  /** The browser has a window the user sees: a demo, a login by hand. */
  windowShown: boolean;
  chat: ChatEntry[];
  /** JTests is building the test: the state is read again until it is done. */
  working: boolean;
}

/** A saved test's plan, as its detail view edits it. */
export interface TestPlan {
  hasLogin: boolean;
  /** The number the login bears: step 2, after opening the site. */
  loginStep: number;
  /** The number of the first step after opening the site and the login. */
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

/** The test played in a browser window, step by step or to its end. */
export interface DemoState {
  /** The step Next does; 0 once over. */
  current: number;
  over: boolean;
  /** Why it stopped before its end. */
  failure: string | null;
  /** Its steps are being played one after another. */
  playing: boolean;
}

/** The test's login: the steps that fill its form (never the login itself), or a login by hand. */
export interface TestLogin {
  /** The step it is: 2, after opening the site. */
  number: number;
  steps: Step[];
  byHand: boolean;
  /** It was missing when the test started: JTests did it then, and says so. */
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

/** A site's map (the server's sitemap): what its analysis found, the user's notes, and its analysis under way or last. */
export interface SiteMapView {
  site: string;
  /** How many pages the map knows; 0 before an analysis. */
  pages: number;
  /** Whether the analysis reached every page the site's links lead to; a map stopped short knows some. */
  complete: boolean;
  analysedAt: string;
  notes: string;
  /** The map's file as it is: site.md. */
  markdown: string;
  file: string;
  running: boolean;
  /** While it runs: the pages found so far, and the one it reads; then whether the model is naming them. */
  found: number;
  at: string;
  naming: boolean;
  /** What the site is for, in one sentence, and the model that said it and named the pages; empty when none did. */
  summary: string;
  describedBy: string;
  /** How the last analysis ended, when it stopped short or failed; empty otherwise. */
  note: string;
  /** The last analysis stopped at the login page, for want of the site's login or because it did not work: given, an analysis maps the pages behind it. */
  needsLogin: boolean;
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
  writtenByHand: boolean;
  /** passed, failed, skipped… or empty if never run. */
  lastStatus: string;
  lastRunAt: string;
  /** Its plan is kept: Demo can show it. */
  hasPlan: boolean;
  /** Its file was changed by hand since JTests wrote it: its plan no longer describes it. */
  editedByHand: boolean;
  /** JTests can show and edit it — its plan is kept and still describes its file —: Build works on it, Demo plays it. Otherwise only Test runs it. */
  demoable: boolean;
}

export interface TestSuite {
  name: string;
  title: string;
  tests: string[];
}

export interface TestResult {
  testClass: string;
  /** The plan's step it is: 1 opens the site, 2 is the login; 0 for a test written by hand. */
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
 * The page's only door to the server's business: one method per endpoint it calls of the API (JTestsApi, BuildApi
 * and WorkbenchApi on the server); the endpoints every program has — api/about, api/settings, api/quit — are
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

  /** The site's map: how many pages it knows, its file, its analysis under way or how the last one ended. */
  siteMap(site: string): Observable<SiteMapView> {
    return this.http.get<SiteMapView>('api/sites/map', { params: { site } });
  }

  /** Starts analysing the site out of sight: its pages found by their links, for the model. */
  analyseSite(site: string): Observable<SiteMapView> {
    return this.http.post<SiteMapView>('api/sites/map/analyse', { site });
  }

  stopSiteAnalysis(site: string): Observable<SiteMapView> {
    return this.http.post<SiteMapView>('api/sites/map/stop', { site });
  }

  /** The user's notes on the site, given to the model with its map and kept when it is analysed again. */
  saveSiteNotes(site: string, notes: string): Observable<SiteMapView> {
    return this.http.post<SiteMapView>('api/sites/map/notes', { site, notes });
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

  // Build

  buildState(): Observable<BuildState> {
    return this.http.get<BuildState>('api/chat');
  }

  connect(site: string): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/connect', { site });
  }

  confirmLoggedIn(): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/connect/confirm', {});
  }

  disconnect(): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/disconnect', {});
  }

  /** Works on that saved test of the site; an empty name, on none. */
  chooseTest(site: string, name: string): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/test', { site, name });
  }

  /** Build on that site: the test it worked on there, when there is one. */
  switchSite(site: string): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/site', { site });
  }

  /** A new test of the site, under that name. */
  createTest(site: string, name: string): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/create', { site, name });
  }

  /** Why that name cannot be a new test of the site; null when it can. */
  nameRefusal(site: string, name: string): Observable<{ refusal: string | null }> {
    return this.http.get<{ refusal: string | null }>('api/chat/name', { params: { site, name } });
  }

  /** A message of the chat: what the test should do, or a change of its steps. */
  say(message: string): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/say', { message });
  }

  // the step buttons: each sends the change itself, which the chat shows as the message it stands for

  removeStep(number: number): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/steps/remove', { number });
  }

  /** Step {@link number} put just before step {@link target}, or just after it. */
  moveStep(number: number, target: number, before: boolean): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/steps/move', { number, target, before });
  }

  /** Step {@link number} explained otherwise: what it does, for the person. */
  renameStep(number: number, caption: string): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/steps/rename', { number, caption });
  }

  /** The test's login done by hand from now on: the test pauses there for a person to log in. */
  loginByHand(): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/steps/login-by-hand', {});
  }

  /** Stops JTests' work after the step under way. */
  stopWork(): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/stop', {});
  }

  /** The test's last run, when it ran the test as it is now. */
  lastRun(): Observable<{ run: Run | null }> {
    return this.http.get<{ run: Run | null }>('api/chat/run');
  }

  /** Plays the test from its start to its end in a browser window, each step highlighted for {@link pauseMs} first. */
  startDemo(pauseMs: number): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/demo', { pauseMs });
  }

  /** Does the step shown and checks its expected result, then shows the next. */
  demoNext(): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/demo/next', {});
  }

  /** Plays the demo's steps one after another, each highlighted for {@link pauseMs} first. */
  playDemo(pauseMs: number): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/demo/play', { pauseMs });
  }

  pauseDemo(): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/demo/pause', {});
  }

  stopDemo(): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/demo/stop', {});
  }

  dom(): Observable<PageDom> {
    return this.http.get<PageDom>('api/chat/page/dom');
  }

  /** The model's analysis of the page, seen as a screenshot or as its DOM. */
  analyse(question: string, view: 'screenshot' | 'dom'): Observable<{ question: string; answer: string }> {
    return this.http.post<{ question: string; answer: string }>('api/chat/page/analyse', { question, view });
  }
}
