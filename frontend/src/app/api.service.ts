import { HttpClient, HttpErrorResponse, HttpResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, from, switchMap, throwError } from 'rxjs';
import { readText } from './shared/download';

/** One step of a test, as the server checked it. */
export interface Step {
  number: number;
  action: string;
  /** The element, as a person reads it: button "Save"; null for navigate. */
  target: string | null;
  value: string | null;
  caption: string;
  /** The step as a person reads it: click link "Orders" — a fill's value left out. */
  shown: string;
  /** A check (expect_visible, expect_text): what makes the steps a test. */
  check: boolean;
  /** A plan step's expected result: the check made once it is done; null when it has none. */
  expected?: Step | null;
  /** Why its check did not hold on the site when Build last did it — kept: the test fails there until the site does it. */
  failsNow?: string | null;
}

/** One line of the conversation: the user's, or JTests' saying what it does (info), did (done), or could not do (problem). */
export interface ChatEntry {
  /**
   * queued: the user's, sent while JTests worked, taken once it has finished. login-needed: a problem the site's login
   * settles, none given this session — the page offers to give it there.
   */
  kind: 'user' | 'queued' | 'info' | 'done' | 'problem' | 'login-needed';
  text: string;
  /** What the page offers under the line: the chat switched to that mode, the text sent there (send) or put in the message box. */
  offer?: ChatOffer;
}

/** What a message is for: the test built (steps added or changed), or a question answered, nothing changed. */
export type ChatMode = 'build' | 'ask';

/** A message taken in the wrong mode, to send again in the other one; or a check an answer suggests, to read before it is sent. */
export interface ChatOffer {
  mode: ChatMode;
  text: string;
  send: boolean;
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
  /** The user shows the test what to do in the window, each action a step: the state is read again until "done". */
  showing: boolean;
  /** The demo's movie, filmed, being written, written or not: until put away. */
  movie: MovieState | null;
}

/** A demo's movie: written into the exports folder once the demo ends, {@link size} bytes; why not, when it could not be. */
export interface MovieState {
  status: 'filming' | 'writing' | 'written' | 'failed';
  format: string;
  fileName: string;
  size: number;
  failure: string | null;
  /** The demo lasted longer than a movie keeps: it stops there. */
  cut: boolean;
}

/**
 * The FFmpeg that writes a demo's movie as MP4 or WebM, and what a movie may be written as: the FFmpeg in use — the
 * first of the one chosen, the one JTests downloaded, the PATH's —, the one chosen, the build JTests downloads here and
 * its download.
 */
export interface FfmpegState {
  /** None when this computer has no FFmpeg; {@link h264}: its MP4 holds H.264, which web browsers play. */
  inUse: { source: 'chosen' | 'downloaded' | 'path'; program: string; h264: boolean } | null;
  /** "gif" always, "mp4" and "webm" when the FFmpeg in use writes them. */
  formats: string[];
  /** The program chosen, even gone since. */
  chosen: string | null;
  /** The size in bytes of the build JTests downloads here; null on a system it has none for. */
  downloadSize: number | null;
  download: {
    status: 'idle' | 'downloading' | 'unpacking' | 'done' | 'failed' | 'cancelled';
    done: number;
    total: number;
    failure: string | null;
  };
  /** The page of the build JTests downloads. */
  buildPage: string;
  /** FFmpeg's download page, which names builds for each system. */
  whereToGet: string;
}

/** A demo's movie written into the exports folder: its test, when its demo began, its format and size in bytes. */
export interface DemoMovie {
  fileName: string;
  test: string;
  when: string;
  format: 'gif' | 'mp4' | 'webm';
  size: number;
}

/** The Demos view: the movies newest first, the last conversion asked, and what the FFmpeg in use converts to. */
export interface DemosState {
  movies: DemoMovie[];
  conversion: { from: string; to: string; status: 'converting' | 'done' | 'failed'; failure: string | null } | null;
  /** None without an FFmpeg. */
  conversions: string[];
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
  /** Why it waits before it does the step again: the site takes no login for now. */
  waiting?: string | null;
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

/** What the user reads of a certificate before trusting it; its SHA-256 fingerprint is what its owner can confirm. */
export interface CertificateFacts {
  subject: string;
  issuer: string;
  /** Days, as 2026-12-22. */
  validFrom: string;
  validUntil: string;
  expired: boolean;
  selfSigned: boolean;
  /** The host names and addresses it is made for. */
  names: string[];
  sha256: string;
}

/** A certificate trusted beyond the Java runtime's: a server's own (`server`, its address), or an authority imported from a `file`. */
export interface TrustedCertificate extends CertificateFacts {
  server: string;
  file: string;
}

/** What a server shows: its address, and its certificates, its own first. */
export interface ServerCertificates {
  origin: string;
  chain: CertificateFacts[];
}

/** The language model chosen; never its API key, only whether one is set. */
export interface ModelState {
  provider: Provider;
  url: string;
  model: string;
  /** Whether it is a service on the internet: Claude. */
  remote: boolean;
  apiKeySet: boolean;
  ready: boolean;
  /** Whether the integrated model can run: llama.cpp and a model, downloaded, imported, or a with-model distribution's. */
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

/** A model JTests runs itself with llama.cpp: a GGUF file downloaded or imported into its data folder, or a with-model distribution's. */
export interface IntegratedModel {
  /** Its file's name: what the choice of the integrated model names. */
  name: string;
  size: number;
  /** Its licence's path, when a model pack brought it; empty for a file of the user's own. */
  licence: string;
  /** A with-model distribution carries it: it cannot be removed. */
  carried: boolean;
}

export type ImportStatus = 'idle' | 'running' | 'done' | 'failed' | 'cancelled';

/** The import of a model under way, or the last one: what it does, how far — done bytes of total —, how it ended. */
export interface ModelImportState {
  status: ImportStatus;
  file: string;
  kind: 'pack' | 'llama_cpp' | 'gguf' | 'download' | '';
  step: string;
  done: number;
  total: number;
  message: string;
  /** The model it brought, by name. */
  model: string;
}

/** What api/model/integrated answers: the models llama.cpp runs here, the one chosen, and the import under way or the last one. */
export interface IntegratedModels {
  folder: string;
  /** Whether llama.cpp's server is there: downloaded or imported, or carried by a with-model distribution. */
  server: boolean;
  /** llama.cpp's release, when it was imported. */
  llamaCpp: string;
  /** The archive of llama.cpp's release this JTests imports, for this platform; empty on another. */
  llamaCppArchive: string;
  /** That release's page, where the archive is downloaded. */
  llamaCppPage: string;
  /** The size of llama.cpp's archive a download fetches too; 0 when its build is here already. */
  llamaCppToDownload: number;
  /** The models JTests downloads from their authors. */
  downloadable: DownloadableModel[];
  runnable: boolean;
  /** The integrated model chosen, when the provider is the integrated one; empty otherwise. */
  chosen: string;
  models: IntegratedModel[];
  importing: ModelImportState;
}

/** A model JTests downloads: its name, file, size, licence, its repository, and what its download takes of the disk. */
export interface DownloadableModel {
  name: string;
  file: string;
  size: number;
  licence: string;
  source: string;
  needs: number;
}

/** A folder of this computer, for the import's chooser: the folders in it, and the files JTests can import. */
export interface ImportableFolder {
  folder: string;
  /** The folder above; empty at a root. */
  parent: string;
  roots: string[];
  folders: { name: string; path: string }[];
  files: { name: string; path: string; size: number; kind: 'pack' | 'llama_cpp' | 'gguf' }[];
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
  /** Why nothing moves while it runs: the site takes no login for now, and is left alone. */
  waiting?: string | null;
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
  /** Whether the user let a test's variants send the site's forms: asked once, kept with the site. */
  variantsMaySend: boolean;
}

/** What a page showed after a step, as a person sees it: never what a field holds. */
export interface PageReaction {
  url: string;
  /** The HTTP status of the page it led to; 0 when it led to none. */
  status: number;
  title: string;
  headings: string[];
  messages: string[];
  /** The fields the page or the browser says are wrong: "Amount: Value must be less than or equal to 5000." */
  invalidFields: string[];
  dialogs: string[];
  scriptErrors: string[];
  /** The requests of its scripts the server refused or never answered: "POST /api/transfers → 500". */
  failedRequests: string[];
}


/** A test proposed from a document: its request, the part it comes from, whether it is chosen, its test once Build was asked it, and whether that test is built. */
export interface ProposedTest {
  request: string;
  section: string;
  chosen: boolean;
  test: string;
  built: boolean;
  /** The saved test it starts after, whose steps Build plays first; empty for the site's first page. */
  after: string;
  /** Its actions in order, as Build takes them: the request split by the server, a quoted message whole. */
  actions: string[];
}

/** What was proposed from a document: its name (its suite's), its file, the parts left unread, whether its suite is made. */
export interface DocumentTests {
  name: string;
  file: string;
  partsUnread: number;
  suite: boolean;
  proposals: ProposedTest[];
}

/** A test proposed from the site's map: its key, what it does and checks, the saved test it became, why it could not be built. */
export interface SiteProposal {
  key: string;
  kind: 'form' | 'required' | 'page';
  title: string;
  does: string;
  /** Whether it leaves something on the site, when it is built and at each run. */
  writes: boolean;
  test: string;
  why: string;
}

/** The tests proposed from a site's map, what the site is for, and the building under way or the last. */
export interface SiteProposals {
  site: string;
  purpose: string;
  analysedAt: string;
  complete: boolean;
  suite: string;
  building: { running: boolean; title: string; done: number; of: number; waiting?: string | null; note: string };
  tests: SiteProposal[];
}

/** A site's documents: whether one would first be let go to a model not on this computer, the reading under way or the last, and what was proposed. */
export interface DocumentsAnswer {
  site: string;
  askFirst: boolean;
  /** Whether the site was analysed: the model reads its map, to name its pages, links and buttons as the site does. */
  siteAnalysed: boolean;
  /** Whether the model chosen is a small one, which leaves actions out of the tests it proposes. */
  smallModel: boolean;
  /** The files JTests reads, by their extension: txt, md, pdf… */
  accepted: string[];
  /** The site's tests a proposal can start after: those whose steps Build can play. */
  continuable: string[];
  reading: { document: string; running: boolean; done: number; of: number; note: string };
  documents: DocumentTests[];
}

/**
 * Where the test in Build stands among those chosen from its document: the document (its suite's name) and its file,
 * whether its suite is made, the test's place (position of of), the next one's request — empty when none comes after
 * it —, how many chosen are not built but for this one, and whether this one is saved. No document when none proposed the test.
 */
export interface DocumentQueue {
  document?: string;
  file: string;
  suite: boolean;
  position: number;
  of: number;
  next: string;
  unbuilt: number;
  saved: boolean;
}

/** A variant of a test played: the step it changes and how, how the site took it, and at which step. */
export interface VariantOutcome {
  name: string;
  step: number;
  /** A limit value in a field, which the site may take otherwise; another way to the step, which it should take as the test; or random clicks, which should break nothing. */
  family: 'limit' | 'route' | 'random';
  /** What it tries: empty, max, above_max, too_long, other_option…; direct_address, keyboard; random. */
  kind: string;
  /** A random walk's clicks, in order; empty for any other. */
  walk: string[];
  /** The changed step as the list shows it: "Type the amount → “5000”". */
  caption: string;
  verdict: 'same' | 'differs' | 'step_not_done' | 'check_failed' | 'not_entered' | 'unsure' | 'broke';
  /** Whether it is a finding: the site took it otherwise than the test, or a page of it had an error. */
  found: boolean;
  /** How it may be kept as a test: whole, with one of its checks, or not. */
  keep: 'whole' | 'check' | 'none';
  at: number;
  why: string;
  base: PageReaction | null;
  seen: PageReaction | null;
  /** The checks that held where the site took it otherwise, to choose from when it is kept as a test. */
  checks: Step[];
  /** The errors its pages had that the test's had not — a script's, a request refused —, whatever the verdict. */
  errors: string[];
}

/** A site's play of a test's variants (the monkey test): under way, or how it ended. */
export interface VariantsPlay {
  site: string;
  /** Whether the site lets its variants send its forms. */
  mayPlay: boolean;
  /** The test whose variants were played; empty before any. */
  test: string;
  running: boolean;
  played: number;
  of: number;
  /** Why it stopped short; empty when it did not. */
  note: string;
  outcomes: VariantOutcome[];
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
  /** The site's suites that run it, by name. */
  suites: string[];
}

export interface TestSuite {
  name: string;
  title: string;
  tests: string[];
}

/**
 * What an export is: a JTests file (to import into another JTests), a project of the tests for Maven or Gradle, or a
 * Playwright Test project in TypeScript (each a zip), or a ready-to-run suite for this computer's platform (written to
 * the exports folder, then downloaded).
 */
export type ExportFormat = 'jtests' | 'maven' | 'gradle' | 'playwright' | 'runnable';

/** A ready-to-run suite, written: where (`file`, on the server's computer), its name, its size in bytes, its platform. */
export interface RunnableExport {
  file: string;
  fileName: string;
  size: number;
  platform: 'linux' | 'windows';
}

/** What an import does with a test or a suite of the file: adds it, replaces the site's of that name, or leaves it out. */
export type ImportAction = 'add' | 'replace' | 'skip';

/** The user's choices for an import: replace what the site has under the same names (else keep it); import Java written by hand. */
export interface ImportChoices {
  replace: boolean;
  trustHandWritten: boolean;
}

/** A test of a JTests file, and what the import does with it — with why, when it is left out. */
export interface ImportedTest {
  name: string;
  request: string;
  /** Java written or edited by hand: code that runs on this computer, imported only when the user trusts the file. */
  handWritten: boolean;
  /** Why it is Java rather than a plan. */
  note: string;
  /** The site has a test of that name. */
  exists: boolean;
  action: ImportAction;
  reason: string;
}

export interface ImportedSuite {
  name: string;
  title: string;
  tests: string[];
  exists: boolean;
  action: ImportAction;
  reason: string;
}

/** What importing a JTests file does (the preview), or did: test by test, suite by suite, with what the file says of itself. */
export interface ImportReport {
  fromSite: string;
  fromUrl: string;
  jtests: string;
  exportedAt: string;
  /** How many of its tests are Java written by hand: the user's trust is asked for them. */
  handWritten: number;
  tests: ImportedTest[];
  suites: ImportedSuite[];
}

export interface TestResult {
  testClass: string;
  /** The plan's step it is: 1 opens the site, 2 is the login; 0 for a test written by hand. */
  step: number;
  displayName: string;
  status: string;
  durationMs: number;
  message: string | null;
  /** Why it failed in brief, on one line, as the server sums the message up; null when it has none. */
  summary: string | null;
  /** What the browser was waiting for when it failed, as Playwright's call log says it; empty when it says none. */
  waitingFor: string | null;
  trace: string | null;
  /** What the step left where it failed, the server's reading of the run's files; only on a failed step. */
  evidence?: FailureEvidence;
}

/** What a failed step left: the facts of the run, the page then, what the browser told, its screenshot and trace. */
export interface FailureEvidence {
  /** What the step expected, as its plan says: its caption and its check; empty when it expected nothing. */
  expected: string;
  /** The page's address and title when the step failed; empty when the browser was gone. */
  pageUrl: string;
  pageTitle: string;
  /** Its screenshot's name, for {@link ApiService.screenshotUrl}; null when it left none. */
  screenshot: string | null;
  /**
   * Whether its trace and what the browser told were kept: `kept`, scrubbed; `pending`, until the run ends; `none`,
   * a run from before JTests kept them, or a test that does not write them.
   */
  recording: 'kept' | 'pending' | 'none';
  /** Whether it left a trace: the steps after the login up to this one, scrubbed of the login. */
  trace: boolean;
  /** Console errors and warnings, page errors, requests failed or refused, each with the step it came in. */
  told: { step: number; kind: string; text: string }[];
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

/** The page's DOM as Build's browser holds it: the main document, then each frame's. */
export interface PageDom {
  url: string;
  frames: { url: string; html: string }[];
  /** The documents as one text, each under a comment naming its address. */
  text: string;
}

/**
 * The page's only door to the server's business: one method per endpoint it calls of the API (JTestsApi, BuildApi,
 * WorkbenchApi, DemosApi, FfmpegApi, VariantsApi and DocumentsApi on the server); the endpoints every program has —
 * api/about, api/settings, api/quit — are @jtools/web's ProgramApiService. The page decides nothing — it shows what
 * these answer and sends what the user asks. The paths are relative to the page's base href, so the page works under
 * any prefix the server is given.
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

  /**
   * The models a provider serves, asked of it with the key typed, else the one kept: the names to choose from.
   * `unasked`, when the page asks on its own: the server answers `askFirst` instead when the key would leave this
   * computer, for that waits for the user's click.
   */
  /** The models the server lists; `untrusted`, the server's address, when its certificate is not trusted, `error` saying so. */
  availableModels(choice: ModelChoice, unasked = false): Observable<{ models?: string[]; askFirst?: boolean; untrusted?: string; error?: string }> {
    return this.http.post<{ models?: string[]; askFirst?: boolean; untrusted?: string; error?: string }>('api/model/available', { ...choice, unasked });
  }

  certificates(): Observable<{ certificates: TrustedCertificate[] }> {
    return this.http.get<{ certificates: TrustedCertificate[] }>('api/certificates');
  }

  /** The certificates the server at that https address shows: read by a handshake alone, nothing sent to it. */
  serverCertificates(url: string): Observable<ServerCertificates> {
    return this.http.post<ServerCertificates>('api/certificates/server', { url });
  }

  /** Trusts that server's certificate: the one shown, by its fingerprint — the server is asked again. */
  trustServerCertificate(url: string, sha256: string): Observable<{ certificates: TrustedCertificate[] }> {
    return this.http.post<{ certificates: TrustedCertificate[] }>('api/certificates/trust', { url, sha256 });
  }

  /** The certificates a file holds, read before they are trusted: the file sent as it is (a DER file is no text). */
  readCertificates(file: File): Observable<{ certificates: CertificateFacts[] }> {
    return this.http.post<{ certificates: CertificateFacts[] }>('api/certificates/read', file, {
      params: { file: file.name },
      headers: { 'Content-Type': 'application/octet-stream' },
    });
  }

  /** Trusts the certificates of a file as authorities. */
  importCertificates(file: File): Observable<{ certificates: TrustedCertificate[] }> {
    return this.http.post<{ certificates: TrustedCertificate[] }>('api/certificates/import', file, {
      params: { file: file.name },
      headers: { 'Content-Type': 'application/octet-stream' },
    });
  }

  removeCertificate(sha256: string): Observable<{ certificates: TrustedCertificate[] }> {
    return this.http.post<{ certificates: TrustedCertificate[] }>('api/certificates/remove', { sha256 });
  }

  integratedModels(): Observable<IntegratedModels> {
    return this.http.get<IntegratedModels>('api/model/integrated');
  }

  /** Starts importing a model pack, llama.cpp's release archive or a GGUF model, named by its path on this computer: the server reads it from the disk. */
  importModel(path: string): Observable<ModelImportState> {
    return this.http.post<ModelImportState>('api/model/integrated/import', { path });
  }

  /** Starts downloading that model, by its file's name, from its authors — with llama.cpp when it is not here yet. */
  downloadModel(file: string): Observable<ModelImportState> {
    return this.http.post<ModelImportState>('api/model/integrated/download', { file });
  }

  cancelModelImport(): Observable<ModelImportState> {
    return this.http.post<ModelImportState>('api/model/integrated/import/cancel', {});
  }

  removeIntegratedModel(name: string): Observable<IntegratedModels> {
    return this.http.post<IntegratedModels>('api/model/integrated/remove', { name });
  }

  /** A folder of this computer for the import's chooser; none named, the user's downloads. */
  importableFiles(folder: string): Observable<ImportableFolder> {
    return this.http.get<ImportableFolder>('api/model/integrated/files', { params: { folder } });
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

  /** Deletes a run the workspace kept, what its tests left with it; one under way is refused. */
  deleteRun(site: string, id: string): Observable<unknown> {
    return this.http.post('api/runs/delete', { site, id });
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

  // the monkey test (a test's variants), and the suites from documents

  variants(site: string): Observable<VariantsPlay> {
    return this.http.get<VariantsPlay>('api/variants', { params: { site } });
  }

  documents(site: string): Observable<DocumentsAnswer> {
    return this.http.get<DocumentsAnswer>('api/documents', { params: { site } });
  }

  /** Starts reading a document, its file sent as it is — a PDF or a Word file is no text —, to propose tests of the site from it. */
  readDocument(site: string, file: File): Observable<DocumentsAnswer> {
    return this.http.post<DocumentsAnswer>('api/documents/read', file, {
      params: { site, file: file.name },
      headers: { 'Content-Type': 'application/octet-stream' },
    });
  }

  stopDocument(site: string): Observable<DocumentsAnswer> {
    return this.http.post<DocumentsAnswer>('api/documents/stop', { site });
  }

  /** Lets documents be sent to a model not on this computer, or no longer. */
  allowRemoteDocuments(site: string, allowed: boolean): Observable<DocumentsAnswer> {
    return this.http.post<DocumentsAnswer>('api/documents/allow-remote', { site, allowed });
  }

  /** The proposals of a document to build: those at these places. */
  chooseProposals(site: string, document: string, chosen: number[]): Observable<DocumentsAnswer> {
    return this.http.post<DocumentsAnswer>('api/documents/choose', { site, document, chosen });
  }

  /** A proposal's request as the user changed it: its actions, one per line or between semicolons. */
  editProposal(site: string, document: string, proposal: number, request: string, after: string): Observable<DocumentsAnswer> {
    return this.http.post<DocumentsAnswer>('api/documents/edit', { site, document, proposal, request, after });
  }

  /** Where a test stands among those chosen from its document; no document when none proposed it. */
  documentQueue(site: string, test: string): Observable<DocumentQueue> {
    return this.http.get<DocumentQueue>('api/documents/queue', { params: { site, test } });
  }

  /** Forgets what was proposed from a document; its tests and its suite stay. */
  deleteDocument(site: string, document: string): Observable<DocumentsAnswer> {
    return this.http.post<DocumentsAnswer>('api/documents/delete', { site, document });
  }

  /** The tests proposed from the site's map. */
  proposedTests(site: string): Observable<SiteProposals> {
    return this.http.get<SiteProposals>('api/proposed', { params: { site } });
  }

  /** Starts building the proposed tests of those keys, out of sight. */
  buildProposed(site: string, tests: string[]): Observable<SiteProposals> {
    return this.http.post<SiteProposals>('api/proposed/build', { site, tests });
  }

  stopProposed(site: string): Observable<SiteProposals> {
    return this.http.post<SiteProposals>('api/proposed/stop', { site });
  }

  /** Asks the model what the site is for. */
  askPurpose(site: string): Observable<SiteProposals> {
    return this.http.post<SiteProposals>('api/proposed/purpose', { site });
  }

  /** Lets the site's variants send its forms, or no longer. */
  allowVariants(site: string, allowed: boolean): Observable<VariantsPlay> {
    return this.http.post<VariantsPlay>('api/variants/allow', { site, allowed });
  }

  /** Starts playing the test's variants out of sight. */
  playVariants(site: string, test: string): Observable<VariantsPlay> {
    return this.http.post<VariantsPlay>('api/variants/play', { site, test });
  }

  stopVariants(site: string): Observable<VariantsPlay> {
    return this.http.post<VariantsPlay>('api/variants/stop', { site });
  }

  /** Keeps a variant as a test, verifying that check of its outcome (its place; ignored for one the site took as the base). */
  keepVariant(site: string, variant: string, check: number): Observable<VariantsPlay> {
    return this.http.post<VariantsPlay>('api/variants/keep', { site, variant, check });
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

  /** Saves a suite, replacing the one of that name; {@code create}: a new one, which the server refuses under a name the site has. */
  saveSuite(site: string, name: string, title: string, tests: string[], create = false): Observable<TestSuite> {
    return this.http.post<TestSuite>('api/suites/save', create ? { site, name, title, tests, create } : { site, name, title, tests });
  }

  deleteSuite(site: string, name: string): Observable<unknown> {
    return this.http.post('api/suites/delete', { site, name });
  }

  /**
   * A site's tests and suites as a file to save — a suite's tests come with it —: its name is the answer's
   * Content-Disposition (saveDownload). A refusal is read as the JSON it is, for apiErrorMessage.
   */
  exportTests(site: string, tests: string[], suites: string[], format: ExportFormat): Observable<HttpResponse<Blob>> {
    return this.http
      .get('api/tests/export', {
        params: { site, tests: tests.join(','), suites: suites.join(','), format },
        observe: 'response',
        responseType: 'blob',
      })
      .pipe(catchError(refusalAsJson));
  }

  /**
   * Writes a ready-to-run suite of those tests and suites into the exports folder — it takes a while, a few hundred
   * megabytes — and says where; {@link exportedFileUrl} downloads it.
   */
  exportRunnable(site: string, tests: string[], suites: string[]): Observable<RunnableExport> {
    return this.http.post<RunnableExport>('api/tests/export/runnable', { site, tests, suites });
  }

  /** Where the browser downloads a ready-to-run suite written before, by its file's name: a link, streamed to the disk. */
  exportedFileUrl(fileName: string): string {
    return 'api/tests/export/file?name=' + encodeURIComponent(fileName);
  }

  /** What importing that JTests file (its text) into the site would do, with these choices: nothing is imported. */
  previewImport(site: string, file: string, choices: ImportChoices): Observable<ImportReport> {
    return this.http.post<ImportReport>('api/tests/import/preview', { site, file, ...choices });
  }

  /** Imports a JTests file (its text) into the site, with these choices: what was done. */
  importTests(site: string, file: string, choices: ImportChoices): Observable<ImportReport> {
    return this.http.post<ImportReport>('api/tests/import', { site, file, ...choices });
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

  /** The address of a failed test's trace, to download. */
  traceUrl(site: string, id: string, test: string): string {
    return `api/runs/trace?site=${encodeURIComponent(site)}&id=${encodeURIComponent(id)}&test=${encodeURIComponent(test)}`;
  }

  /** Where Playwright's Trace Viewer shows a failed test's trace: an address on this computer, of its own origin. */
  showTrace(site: string, id: string, test: string): Observable<{ url: string }> {
    return this.http.post<{ url: string }>('api/runs/trace/show', { site, id, test });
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

  /**
   * A new test, the next chosen from the document after the test {@code after} — the first not built when empty or
   * none comes after it —, its request sent to Build at once.
   */
  buildFromDocument(site: string, document: string, after: string): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/from-document', { site, document, after });
  }

  /** Why that name cannot be a new test or suite of the site; null when it can. */
  nameRefusal(site: string, name: string): Observable<{ refusal: string | null }> {
    return this.http.get<{ refusal: string | null }>('api/chat/name', { params: { site, name } });
  }

  /** A message of the chat: what the test should do, or a change of its steps (build); or a question (ask). */
  say(message: string, mode: ChatMode = 'build'): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/say', { message, mode });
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

  /** "Let me show you": the site in a window, where the test's last step leaves it, each action there a step. */
  startShowing(): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/show', {});
  }

  /** "Done": the showing over, the test played again. */
  doneShowing(): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/show/done', {});
  }

  /** Stops JTests' work after the step under way. */
  stopWork(): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/stop', {});
  }

  /** The test's last run, when it ran the test as it is now. */
  lastRun(): Observable<{ run: Run | null }> {
    return this.http.get<{ run: Run | null }>('api/chat/run');
  }

  /**
   * Plays the test from its start to its end in a browser window, each step highlighted for {@link pauseMs} first;
   * {@link movie}: filmed, for a movie in that format ("gif", "mp4", "webm") written once it ends.
   */
  startDemo(pauseMs: number, movie?: string): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/demo', movie ? { pauseMs, movie } : { pauseMs });
  }

  /** The FFmpeg that writes the movies, and what a movie may be written as: "gif" always, "mp4" and "webm" when it writes them. */
  ffmpeg(): Observable<FfmpegState> {
    return this.http.get<FfmpegState>('api/ffmpeg');
  }

  /** Uses the FFmpeg at that path — its program, or the folder holding it —; "" goes back to the downloaded or the PATH's. */
  chooseFfmpeg(path: string): Observable<FfmpegState> {
    return this.http.post<FfmpegState>('api/ffmpeg/choose', { path });
  }

  /** Starts downloading the FFmpeg build JTests downloads: read again until it ends. */
  downloadFfmpeg(): Observable<FfmpegState> {
    return this.http.post<FfmpegState>('api/ffmpeg/download', {});
  }

  cancelFfmpegDownload(): Observable<FfmpegState> {
    return this.http.post<FfmpegState>('api/ffmpeg/download/cancel', {});
  }

  /** The demos' movies, the last conversion, what FFmpeg converts to. */
  demos(): Observable<DemosState> {
    return this.http.get<DemosState>('api/demos');
  }

  deleteDemo(name: string): Observable<DemosState> {
    return this.http.post<DemosState>('api/demos/delete', { name });
  }

  /** Writes a movie again in another format, beside it: read again until its conversion ends. */
  convertDemo(name: string, format: string): Observable<DemosState> {
    return this.http.post<DemosState>('api/demos/convert', { name, format });
  }

  /** A demo's movie in the exports folder: played in the page, or downloaded. */
  demoFileUrl(fileName: string, download = false): string {
    return 'api/demos/file?name=' + encodeURIComponent(fileName) + (download ? '&download=1' : '');
  }

  /** The movie's line put away; its file stays in the exports folder. */
  forgetMovie(): Observable<BuildState> {
    return this.http.post<BuildState>('api/chat/movie/forget', {});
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

/** A refusal of a download comes as a Blob: read as the JSON it holds, {"error"}, it says why. */
function refusalAsJson(error: unknown): Observable<never> {
  if (!(error instanceof HttpErrorResponse) || !(error.error instanceof Blob)) return throwError(() => error);
  return from(readText(error.error)).pipe(
    switchMap((text) => {
      let body: unknown = text;
      try {
        body = JSON.parse(text);
      } catch {
        // not JSON: the status says what happened
      }
      return throwError(
        () => new HttpErrorResponse({ error: body, headers: error.headers, status: error.status, statusText: error.statusText, url: error.url ?? undefined }),
      );
    }),
  );
}
