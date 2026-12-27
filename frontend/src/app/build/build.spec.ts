import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BuildState, SavedTest } from '../api.service';
import { answerSharedState, SITE } from '../testing';
import { Build } from './build';
import { BuildDraftService } from './build-draft.service';
import { SiteSelectionService } from '../site-selection.service';

const STATE: BuildState = {
  site: 'shop',
  connection: 'logged-in',
  url: 'https://shop.example/',
  message: '',
  testName: 'OrderTea',
  request: 'Order tea',
  open: { number: 1, url: 'https://shop.example/' },
  login: {
    number: 2,
    steps: [{ number: 2, action: 'fill', target: 'css "#user"', value: null, caption: 'Type your username.', shown: 'fill css "#user"', check: false }],
    byHand: false,
    added: false,
  },
  firstStepNumber: 3,
  steps: [
    { number: 3, action: 'click', target: 'link "Orders"', value: null, caption: 'Open the orders', shown: 'click link "Orders"', check: false,
      expected: { number: 3, action: 'expect_visible', target: 'label "Product"', value: null, caption: 'The form is shown', shown: 'expect_visible label "Product"', check: true } },
    { number: 4, action: 'fill', target: 'label "Product"', value: 'Tea', caption: 'Name the tea', shown: 'fill label "Product"', check: false },
  ],
  checks: 1,
  testSource: 'class OrderTea {}',
  ready: true,
  demo: null,
  windowShown: false,
  chat: [
    { kind: 'user', text: 'Order tea' },
    { kind: 'done', text: 'Step 3 added: Open the orders' },
  ],
  working: false,
  showing: false,
  movie: null,
};

const ORDER_TEA: SavedTest = { name: 'OrderTea', request: 'Order tea', created: '', checks: 1, writtenByHand: false, lastStatus: '', lastRunAt: '', hasPlan: true, editedByHand: false, demoable: true, suites: [] };

describe('Build', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [Build], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  /** The chat shown on that state, the site's tests listed, the test chosen. */
  async function shown(state: BuildState, tests: SavedTest[] = [ORDER_TEA]) {
    TestBed.inject(BuildDraftService).chosen.set(state.testName);
    const fixture = TestBed.createComponent(Build);
    fixture.detectChanges();
    const http = answerSharedState();
    http.expectOne('api/chat').flush(state);
    await fixture.whenStable();
    http.match((request) => request.url === 'api/tests').forEach((request) => request.flush(tests));
    http.match('api/chat/site').forEach((request) => request.flush(state));
    http.match('api/chat/run').forEach((request) => request.flush({ run: null }));
    await fixture.whenStable();
    fixture.detectChanges();
    return { page: fixture.nativeElement as HTMLElement, http, fixture };
  }

  const button = (page: HTMLElement, text: string) =>
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;

  it('shows the three boxes: the test, the conversation, the actions from opening the site and the login', async () => {
    const { page } = await shown(STATE);
    expect(page.querySelector('.conversation')?.textContent).toContain('Step 3 added: Open the orders');
    const actions = [...page.querySelectorAll('.actions > li')].map((li) => li.querySelector('.caption')?.textContent?.trim());
    expect(actions).toEqual(['Open the site', 'Log in', 'Open the orders', 'Name the tea']);
    expect([...page.querySelectorAll('.actions .number')].map((n) => n.textContent)).toEqual(['1', '2', '3', '4']);
    expect(page.querySelector('.actions .expected')?.textContent).toContain('The form is shown');
    expect(button(page, 'Keep')).toBeUndefined();
  });

  it('opens on the next test chosen from a document, made and sent at once', async () => {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const draft = TestBed.inject(BuildDraftService);
    draft.fromDocument.set('TeaShopManual');
    const fixture = TestBed.createComponent(Build);
    fixture.detectChanges();
    const started = http.expectOne('api/chat/from-document');
    expect(started.request.body).toEqual({ site: 'shop', document: 'TeaShopManual', after: '' });
    expect(draft.fromDocument(), 'once').toBe('');
    http.expectNone('api/chat');
    started.flush({ ...STATE, testName: 'LogInWithAWrongPassword', working: true, steps: [] });
    await fixture.whenStable();
    http.match((request) => request.url === 'api/tests').forEach((request) => request.flush([ORDER_TEA]));
    expect(draft.chosen(), 'the test made, chosen').toBe('LogInWithAWrongPassword');
    const queue = http.expectOne((request) => request.url === 'api/documents/queue');
    expect(queue.request.params.get('test')).toBe('LogInWithAWrongPassword');
  });

  it('says where a test chosen from a document stands, and builds the next one once Build is done', async () => {
    const { page, http, fixture } = await shown(STATE);
    http.expectOne((request) => request.url === 'api/documents/queue')
      .flush({ document: 'TeaShopManual', file: 'Tea shop manual.md', suite: true, position: 1, of: 3, next: 'Empty the basket', unbuilt: 2, saved: true });
    fixture.detectChanges();
    const bar = page.querySelector('.from-document')!;
    expect(bar.textContent?.replace(/\s+/g, ' ')).toContain('Test 1 of the 3 chosen from Tea shop manual.md');
    expect(bar.textContent).toContain('Next: Empty the basket');
    expect(bar.querySelector('a[href="/documents/TeaShopManual"]')?.textContent?.trim()).toBe('Back to the document');
    button(page, 'Build the next test')!.click();
    const next = http.expectOne('api/chat/from-document');
    expect(next.request.body).toEqual({ site: 'shop', document: 'TeaShopManual', after: 'OrderTea' });
    next.flush({ ...STATE, testName: 'EmptyTheBasket', working: true });
    await fixture.whenStable();
    expect(TestBed.inject(BuildDraftService).chosen()).toBe('EmptyTheBasket');
  });

  it('waits for Build before the next test, and says when every test chosen is built', async () => {
    const { page, http, fixture } = await shown({ ...STATE, working: true });
    http.expectOne((request) => request.url === 'api/documents/queue')
      .flush({ document: 'TeaShopManual', file: 'Tea shop manual.md', suite: true, position: 1, of: 2, next: 'Empty the basket', unbuilt: 1, saved: false });
    fixture.detectChanges();
    expect(button(page, 'Build the next test')!.disabled, 'Build works on this one').toBe(true);

    const last = await shown(STATE);
    last.http.match((request) => request.url === 'api/documents/queue')
      .forEach((request) => request.flush({ document: 'TeaShopManual', file: 'Tea shop manual.md', suite: true, position: 2, of: 2, next: '', unbuilt: 0, saved: true }));
    last.fixture.detectChanges();
    const bar = last.page.querySelector('.from-document')!;
    expect(bar.textContent).toContain('Every test chosen is built.');
    expect(bar.querySelector('a[href="/suites/TeaShopManual"]')?.textContent?.trim()).toBe('Open the suite');
  });

  it('lists the tests again once Build is done, a new test saved meanwhile no longer new', async () => {
    const { page, http, fixture } = await shown({ ...STATE, testName: 'EmptyTheBasket', working: true }, [ORDER_TEA]);
    const tests = () => page.querySelectorAll('select')[1].textContent;
    expect(tests()).toContain('EmptyTheBasket (new)');
    fixture.componentInstance['show']({ ...STATE, testName: 'EmptyTheBasket', working: false });
    await fixture.whenStable();
    http.match((request) => request.url === 'api/tests').forEach((request) => request.flush([ORDER_TEA, { ...ORDER_TEA, name: 'EmptyTheBasket' }]));
    fixture.detectChanges();
    expect(tests()).not.toContain('(new)');
  });

  it('offers again the tests chosen it could not make, and claims nothing of a last test not saved', async () => {
    const left = await shown(STATE);
    left.http.expectOne((request) => request.url === 'api/documents/queue')
      .flush({ document: 'TeaShopManual', file: 'Tea shop manual.md', suite: false, position: 3, of: 3, next: '', unbuilt: 1, saved: true });
    left.fixture.detectChanges();
    expect(left.page.querySelector('.from-document')?.textContent).toContain('1 test chosen is not built yet.');
    button(left.page, 'Build the ones left')!.click();
    expect(left.http.expectOne('api/chat/from-document').request.body).toEqual({ site: 'shop', document: 'TeaShopManual', after: 'OrderTea' });

    const unsaved = await shown(STATE);
    unsaved.http.match((request) => request.url === 'api/documents/queue')
      .forEach((request) => request.flush({ document: 'TeaShopManual', file: 'Tea shop manual.md', suite: false, position: 3, of: 3, next: '', unbuilt: 0, saved: false }));
    unsaved.fixture.detectChanges();
    const bar = unsaved.page.querySelector('.from-document')!;
    expect(bar.textContent).toContain('Test 3 of the 3 chosen');
    expect(bar.textContent).not.toContain('Every test chosen is built.');
  });

  it('shows nothing of documents for a test none proposed', async () => {
    const { page, http, fixture } = await shown(STATE);
    http.expectOne((request) => request.url === 'api/documents/queue').flush({});
    fixture.detectChanges();
    expect(page.querySelector('.from-document')).toBeNull();
  });

  it('sends what the test should do to the chat', async () => {
    const { page, http, fixture } = await shown(STATE);
    const box = page.querySelector('.composer textarea') as HTMLTextAreaElement;
    box.value = 'Then save it';
    box.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button(page, 'Send')?.click();
    expect(http.expectOne('api/chat/say').request.body).toEqual({ message: 'Then save it', mode: 'build' });
  });

  it('asks a question in Ask a question, which the server answers changing nothing', async () => {
    const { page, http, fixture } = await shown(STATE);
    const ask = page.querySelector('.chat-mode input[value="ask"]') as HTMLInputElement;
    ask.click();
    fixture.detectChanges();
    const box = page.querySelector('.composer textarea') as HTMLTextAreaElement;
    expect(box.placeholder).toContain('Ask about the site');
    box.value = 'what is on the basket page?';
    box.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button(page, 'Send')?.click();
    expect(http.expectOne('api/chat/say').request.body).toEqual({ message: 'what is on the basket page?', mode: 'ask' });
  });

  it('sends a message again in the mode a line offers, and puts a check an answer suggests in the message box', async () => {
    const offered = { ...STATE, chat: [...STATE.chat,
      { kind: 'info', text: 'That is a question.', offer: { mode: 'ask', text: 'is there a search box?', send: true } },
      { kind: 'info', text: 'Yes, on the home page.', offer: { mode: 'build', text: 'check that the home page shows a search box', send: false } }] };
    const { page, http, fixture } = await shown(offered as typeof STATE);
    button(page, 'Ask it as a question')?.click();
    fixture.detectChanges();
    const sent = http.expectOne('api/chat/say');
    expect(sent.request.body).toEqual({ message: 'is there a search box?', mode: 'ask' });
    sent.flush(offered);
    await fixture.whenStable();
    fixture.detectChanges();
    expect((page.querySelector('.chat-mode input[value="ask"]') as HTMLInputElement).checked).toBe(true);
    button(page, 'Make it a check')?.click();
    fixture.detectChanges();
    expect((page.querySelector('.composer textarea') as HTMLTextAreaElement).value).toBe('check that the home page shows a search box');
    expect((page.querySelector('.chat-mode input[value="build"]') as HTMLInputElement).checked).toBe(true);
    http.expectNone('api/chat/say');
  });

  it('reads the state again while JTests works, and offers to stop it', async () => {
    const { page, http, fixture } = await shown({ ...STATE, working: true });
    expect(page.querySelector('.conversation')?.textContent).toContain('JTests is working');
    expect(button(page, 'Stop')).toBeTruthy();
    expect(button(page, 'Send')).toBeTruthy();   // a message sent meanwhile is enqueued by the server
    await new Promise((resolve) => setTimeout(resolve, 800));
    http.expectOne('api/chat').flush({ ...STATE, chat: [...STATE.chat, { kind: 'done', text: 'Done: the tea is ordered.' }] });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.conversation')?.textContent).toContain('Done: the tea is ordered.');
  });

  it('shows the site’s login in green once given for the session, grey otherwise', async () => {
    const { page, fixture } = await shown(STATE);
    const badge = () => page.querySelector('.site-box .badge') as HTMLElement;
    expect(badge().textContent?.trim()).toBe('Its login: given for this session');
    expect(badge().classList).toContain('passed');
    TestBed.inject(SiteSelectionService).updated({ ...SITE, loginSet: false });
    fixture.detectChanges();
    expect(badge().textContent?.trim()).toBe('Its login: none given');
    expect(badge().classList).not.toContain('passed');
  });

  it('opens the site chosen in a new tab', async () => {
    const { page } = await shown(STATE);
    const opened = vi.spyOn(window, 'open').mockReturnValue(null);
    button(page, 'Open the site')?.click();
    expect(opened).toHaveBeenCalledWith(SITE.url, '_blank', 'noopener');
    opened.mockRestore();
  });

  it('checks a new test’s name as it is typed, and says why it cannot be used', async () => {
    const { page, http, fixture } = await shown(STATE);
    const name = page.querySelector('.new-test input') as HTMLInputElement;
    name.value = 'orderTea';
    name.dispatchEvent(new Event('input'));
    await new Promise((resolve) => setTimeout(resolve, 300));
    http.expectOne((request) => request.url === 'api/chat/name').flush({ refusal: '"orderTea" is not a name JTests can use.' });
    fixture.detectChanges();
    expect(page.querySelector('.field-error')?.textContent).toContain('not a name');
    expect(name.classList).toContain('invalid');
    expect(button(page, 'Create')?.disabled).toBe(true);
  });

  it('selects an action, whose buttons send the change itself, never a sentence', async () => {
    const { page, http, fixture } = await shown(STATE);
    (page.querySelectorAll('.actions > li')[2] as HTMLElement).click();
    fixture.detectChanges();
    expect(page.querySelector('.actions > li.selected .caption')?.textContent).toContain('Open the orders');
    (page.querySelector('.step-tools .danger') as HTMLButtonElement).click();
    fixture.detectChanges();
    http.expectNone('api/chat/steps/remove');
    expect(page.querySelector('.step-tools .confirm')?.textContent).toContain('Delete step 3?');
    button(page, 'Yes, delete it')?.click();
    expect(http.expectOne('api/chat/steps/remove').request.body).toEqual({ number: 3 });
    http.expectNone('api/chat/say');
  });

  it('explains and moves an action from its buttons', async () => {
    const { page, http, fixture } = await shown(STATE);
    /** The body the step button sent, once the server has answered it. */
    const sent = async (url: string) => {
      const request = http.expectOne(url);
      request.flush(STATE);
      http.match((one) => one.url === 'api/tests').forEach((one) => one.flush([ORDER_TEA]));
      await fixture.whenStable();
      fixture.detectChanges();
      return request.request.body;
    };
    (page.querySelectorAll('.actions > li')[3] as HTMLElement).click();
    fixture.detectChanges();
    const prompted = vi.spyOn(window, 'prompt').mockReturnValue(' Name the green tea ');
    button(page, 'Edit')?.click();
    prompted.mockRestore();
    expect(await sent('api/chat/steps/rename')).toEqual({ number: 4, caption: 'Name the green tea' });
    button(page, '↑')?.click();
    expect(await sent('api/chat/steps/move')).toEqual({ number: 4, target: 3, before: true });
    button(page, '↓')?.click();
    expect(await sent('api/chat/steps/move')).toEqual({ number: 3, target: 4, before: false });
    http.expectNone('api/chat/say');
  });

  it('shows how the login logs in once it is selected, and offers a login by hand', async () => {
    const { page, http, fixture } = await shown(STATE);
    (page.querySelectorAll('.actions > li')[1] as HTMLElement).click();
    fixture.detectChanges();
    expect(page.querySelector('.step-details')?.textContent).toContain('fill css "#user"');
    const confirmed = vi.spyOn(window, 'confirm').mockReturnValue(true);
    button(page, 'Log in by hand instead')?.click();
    expect(http.expectOne('api/chat/steps/login-by-hand').request.body).toEqual({});
    confirmed.mockRestore();
  });

  it('lets the user show what to do, beside the chat, reads the steps as they come, and ends it with Done', async () => {
    const { page, http, fixture } = await shown(STATE);
    expect(page.querySelector('.composer')?.textContent).toContain('Let me show you');
    expect(page.querySelector('.actions-head')?.textContent).not.toContain('Let me show you');
    button(page, 'Let me show you')?.click();
    http.expectOne('api/chat/show').flush({ ...STATE, showing: true });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(button(page, 'Let me show you')).toBeUndefined();
    expect(button(page, 'Demo')?.disabled).toBe(true);
    // read again while the user shows: their actions come in as steps
    await new Promise((resolve) => setTimeout(resolve, 800));
    http.expectOne('api/chat').flush({ ...STATE, showing: true, chat: [...STATE.chat, { kind: 'done', text: 'Step 5: Click “Save”.' }] });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.conversation')?.textContent).toContain('Step 5: Click “Save”.');
    button(page, 'Done')?.click();
    expect(http.expectOne('api/chat/show/done').request.body).toEqual({});
  });

  it('lets the user ask to show what to do while JTests works on a message: taken after it, as a message is', async () => {
    const { page } = await shown({ ...STATE, working: true });
    const show = button(page, 'Let me show you');
    expect(show?.disabled).toBe(false);
    expect(show?.title).toContain('once it has finished');
  });

  it('says on a greyed Demo why it waits, and reads the state again when the user comes back to the page', async () => {
    const { page, http, fixture } = await shown({ ...STATE, working: true });
    expect(button(page, 'Demo')?.disabled).toBe(true);
    expect(button(page, 'Demo')?.title).toContain('Demo waits until JTests has done the message');
    window.dispatchEvent(new Event('focus'));
    http.expectOne('api/chat').flush(STATE);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(button(page, 'Demo')?.disabled).toBe(false);
    expect(button(page, 'Demo')?.title).toContain('Play the test in a browser window');
  });

  it('plays the demo in a window from the Demo button, and selects nothing while it is on', async () => {
    const { page, http, fixture } = await shown(STATE);
    button(page, 'Demo')?.click();
    const started = http.expectOne('api/chat/demo');
    expect(started.request.body).toEqual({ pauseMs: 2000 });
    started.flush({ ...STATE, demo: { current: 3, over: false, failure: null, playing: false }, windowShown: true });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.demo-bar .warning')?.textContent).toContain("Don't use the mouse");
    expect(page.querySelector('.actions > li.current .caption')?.textContent).toContain('Open the orders');
    (page.querySelectorAll('.actions > li')[3] as HTMLElement).click();
    fixture.detectChanges();
    expect(page.querySelector('.actions > li.selected')).toBeNull();
    button(page, 'Play all')?.click();
    expect(http.expectOne('api/chat/demo/play').request.body).toEqual({ pauseMs: 2000 });
  });

  it('marks a check the site does not pass now, kept as asked, and says why on hover', async () => {
    const { page } = await shown({ ...STATE, steps: [{ ...STATE.steps[0], failsNow: 'The check does not hold: no such text.' }, ...STATE.steps.slice(1)] });
    const badge = page.querySelector('.actions > li.action .badge.failed') as HTMLElement;
    expect(badge.textContent).toContain('fails on the site');
    expect(badge.title).toBe('The check does not hold: no such text.');
  });

  it('films no demo itself — Demos does —, but marks a demo being filmed', async () => {
    const { page, fixture } = await shown(STATE);
    expect(button(page, 'Movie…'), 'a movie is made in Demos').toBeUndefined();
    fixture.componentInstance['show']({ ...STATE, demo: { current: 3, over: false, failure: null, playing: true },
      movie: { status: 'filming', format: 'gif', fileName: 'OrderTea-demo-20261216-101500.gif', size: 0, failure: null, cut: false } });
    fixture.detectChanges();
    expect(page.querySelector('.demo-bar .badge')?.textContent).toContain('Filming');
    // the site takes no login for now: why nothing moves, in place of the warning not to touch the window
    fixture.componentInstance['show']({ ...STATE, demo: { current: 2, over: false, failure: null, playing: true, waiting: 'Waiting 60 s.' } });
    fixture.detectChanges();
    expect(page.querySelector('.demo-bar .warning')?.textContent).toContain('Waiting 60 s.');
  });

  it('runs the test and marks each action with its result', async () => {
    const { page, http, fixture } = await shown(STATE);
    button(page, 'Test')?.click();
    expect(http.expectOne('api/runs/start').request.body).toEqual({ site: 'shop', tests: ['OrderTea'], suite: '', watch: false });
    fixture.componentInstance['run'].set({ id: 'r1', site: 'shop', title: 'OrderTea', browser: 'chromium', classes: ['OrderTea'], status: 'failed',
      startedAt: '', endedAt: '', running: '', error: '', passed: 0, failed: 1, skipped: 0, screenshots: [],
      results: [
        { testClass: 'OrderTea', step: 1, displayName: '1. Open', status: 'passed', durationMs: 1, message: null, summary: null, waitingFor: null, trace: null },
        { testClass: 'OrderTea', step: 2, displayName: '2. Log in', status: 'passed', durationMs: 1, message: null, summary: null, waitingFor: null, trace: null },
        { testClass: 'OrderTea', step: 3, displayName: '3. Open the orders', status: 'failed', durationMs: 1, message: 'no link', summary: 'no link', waitingFor: '', trace: null },
      ] });
    fixture.detectChanges();
    expect([...page.querySelectorAll('.actions .badge')].map((badge) => badge.textContent?.trim())).toEqual(['passed', 'passed', 'failed']);
    expect(page.querySelector('.actions .why')?.textContent).toContain('no link');
  });

  /** The chat box's "give it" buttons: where JTests asks for the site's login. */
  const giveIt = (page: HTMLElement) => [...page.querySelectorAll('.chat-box button')].filter((b) => b.textContent?.trim() === 'give it') as HTMLButtonElement[];

  it('offers to give the site’s login where a refusal says the server needs it', async () => {
    const { page, http, fixture } = await shown(STATE);
    button(page, 'Demo')?.click();
    http.expectOne('api/chat/demo').flush(
      { error: 'This test logs in: give its login first.', needsLogin: true }, { status: 409, statusText: 'Conflict' });
    http.match('api/chat').forEach((request) => request.flush(STATE));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.chat-box .error')?.textContent).toContain('give its login first');
    giveIt(page)[0]?.click();
    expect(TestBed.inject(SiteSelectionService).loginOpen()).toBe(true);
  });

  it('reads whether the login is needed from the server, never from its words', async () => {
    const { page, http, fixture } = await shown({ ...STATE, chat: [
      { kind: 'login-needed', text: 'Missing step: the login.' },
      { kind: 'problem', text: "This test logs in: give the site's login in the bar above." },
    ] });
    const lines = [...page.querySelectorAll('.conversation .line')];
    expect(lines[0].querySelector('button')?.textContent?.trim()).toBe('give it');
    expect(lines[0].classList).toContain('login-needed');
    expect(lines[1].querySelector('button')).toBeNull();
    button(page, 'Demo')?.click();
    http.expectOne('api/chat/demo').flush(
      { error: "This test logs in: give the site's login in the bar above, then start the demo again." }, { status: 409, statusText: 'Conflict' });
    http.match('api/chat').forEach((request) => request.flush(STATE));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.chat-box .error button')).toBeNull();
  });

  it('runs a test written by hand with Test only: it has no list of actions', async () => {
    const { page, fixture } = await shown({ ...STATE, testName: '', steps: [], login: null, chat: [] },
      [{ ...ORDER_TEA, name: 'ByHand', writtenByHand: true, hasPlan: false, demoable: false, suites: [] }]);
    TestBed.inject(BuildDraftService).chosen.set('ByHand');
    fixture.detectChanges();
    expect(page.querySelector('.actions-box')?.textContent).toContain('Written by hand');
    expect(page.querySelector('.conversation')?.textContent?.trim()).toBe('');
    expect(button(page, 'Test')?.disabled).toBe(false);
  });
});
