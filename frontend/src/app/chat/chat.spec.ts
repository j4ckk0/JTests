import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { GuideState } from '../api.service';
import { answerSharedState } from '../testing';
import { Chat } from './chat';
import { ChatDraftService } from './chat-draft.service';

const STATE: GuideState = {
  site: 'shop',
  connection: 'logged-in',
  url: 'https://shop.example/',
  message: 'Logged in.',
  request: 'Order tea',
  login: null,
  firstStepNumber: 1,
  steps: [{ number: 1, action: 'click', target: 'link "Orders"', value: null, caption: 'Open the orders', shown: 'click link "Orders"', check: false }],
  expecting: false,
  proposal: { number: 2, action: 'expect_text', target: 'status ""', value: 'Saved', caption: 'Check it is saved', shown: 'expect_text status "" Saved', check: true },
  finished: null,
  testName: 'OrderTea',
  checks: 0,
  testSource: 'class OrderTea {}',
  demo: null,
};

describe('Chat', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [Chat], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  async function shown(state: GuideState) {
    const fixture = TestBed.createComponent(Chat);
    fixture.detectChanges();
    const http = answerSharedState();
    http.expectOne('api/chat').flush(state);
    await fixture.whenStable();
    fixture.detectChanges();
    return { page: fixture.nativeElement as HTMLElement, http, fixture };
  }

  it('shows the request, the steps done and the step proposed, a check marked as such', async () => {
    const { page } = await shown(STATE);
    expect(page.querySelector('.user')?.textContent).toContain('Order tea');
    expect(page.querySelector('.done')?.textContent).toContain('Open the orders');
    expect(page.querySelector('.proposal')?.textContent).toContain('check');
    expect(page.querySelector('aside pre.code')?.textContent).toContain('class OrderTea');
  });

  it('offers to save the test under its name, and says it has no check yet', async () => {
    const { page } = await shown(STATE);
    expect((page.querySelector('.save input') as HTMLInputElement).value).toBe('OrderTea');
    expect(page.querySelector('.save')?.textContent).toContain('no check yet');
  });

  it('performs the step proposed when the user says Do it', async () => {
    const { page, http } = await shown(STATE);
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Do it')?.click();
    expect(http.expectOne('api/chat/perform').request.method).toBe('POST');
  });

  it('clears the chat for a new test once the user agrees', async () => {
    const { page, http } = await shown(STATE);
    const confirmed = vi.spyOn(window, 'confirm').mockReturnValue(true);
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'New chat')?.click();
    expect(confirmed).toHaveBeenCalled();
    expect(http.expectOne('api/chat/reset').request.method).toBe('POST');
    confirmed.mockRestore();
  });

  it('keeps what the user typed when they visit another view and come back', async () => {
    const first = await shown(STATE);
    const box = first.page.querySelector('textarea') as HTMLTextAreaElement;
    box.value = 'Order coffee too';
    box.dispatchEvent(new Event('input'));
    const name = first.page.querySelector('.save input') as HTMLInputElement;
    name.value = 'OrderTeaAndCoffee';
    name.dispatchEvent(new Event('input'));
    // the same page: the chat view made again, as when the user comes back to it; the draft service is the page's
    const fixture = TestBed.createComponent(Chat);
    fixture.detectChanges();
    first.http.expectOne('api/chat').flush(STATE);
    await fixture.whenStable();
    fixture.detectChanges();
    const again = fixture.nativeElement as HTMLElement;
    expect((again.querySelector('textarea') as HTMLTextAreaElement).value).toBe('Order coffee too');
    expect((again.querySelector('.save input') as HTMLInputElement).value).toBe('OrderTeaAndCoffee');
  });

  it('shows a login it added as step 1, before the request’s steps', async () => {
    const login = {
      steps: [{ number: 1, action: 'fill', target: '#user-name', value: '{{username}}', caption: 'Type your username.', shown: 'fill #user-name', check: false }],
      byHand: false,
      added: true,
      number: 1,
    };
    const { page } = await shown({ ...STATE, login, firstStepNumber: 2, steps: [], proposal: null });
    expect(page.querySelector('.login')?.textContent).toContain('Missing step: the login.');
    expect(page.querySelector('.login .number')?.textContent).toBe('1');
    expect(page.querySelector('.next')?.textContent).toContain('from step 2');
  });

  it('offers the last step’s expected result to check, or to skip', async () => {
    const { page, http } = await shown({
      ...STATE,
      expecting: true,
      proposal: { number: 1, action: 'expect_text', target: 'status ""', value: 'Saved', caption: 'It is saved', shown: 'expect_text status "" Saved', check: true },
    });
    expect(page.querySelector('.proposal')?.textContent).toContain('expected result');
    expect([...page.querySelectorAll('.proposal button')].map((b) => b.textContent?.trim())).toEqual(['Check it', 'Not this one', 'Skip']);
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Skip')?.click();
    expect(http.expectOne('api/chat/expected/skip').request.method).toBe('POST');
  });

  it('shows a saved test step by step in Demo, the step Next does marked', async () => {
    const demo = {
      test: 'OrderTea',
      request: 'Order tea',
      hasLogin: true,
      loginStep: 1,
      steps: [
        { number: 2, action: 'click', target: 'link "Orders"', value: null, caption: 'Open the orders', shown: 'click link "Orders"', check: false, expected: null },
        { number: 3, action: 'click', target: 'button "Save"', value: null, caption: 'Save it', shown: 'click button "Save"', check: false, expected: null },
      ],
      current: 3,
      over: false,
      failure: null,
    };
    const { page, http, fixture } = await shown({ ...STATE, request: '', steps: [], proposal: null, demo });
    ([...page.querySelectorAll('[role=tab]')].find((b) => b.textContent?.trim() === 'Demo') as HTMLButtonElement).click();
    http.match((request) => request.url === 'api/tests').forEach((request) => request.flush([]));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.demo-steps .current')?.textContent).toContain('Save it');
    expect(page.querySelector('.demo-steps li')?.textContent).toContain('Log in');
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Next')?.click();
    expect(http.expectOne('api/chat/demo/next').request.method).toBe('POST');
  });

  it('lists the site’s tests again when the chat comes back on Demo', async () => {
    TestBed.inject(ChatDraftService).work.set('demo');
    TestBed.inject(ChatDraftService).chosenTest.set('Deleted');
    const { page, http, fixture } = await shown({ ...STATE, request: '', steps: [], proposal: null });
    http.expectOne((request) => request.url === 'api/tests').flush([{ name: 'OrderTea', request: 'Order tea', created: '', checks: 1, byHand: false,
      lastStatus: '', lastRunAt: '', hasPlan: true, editedByHand: false }]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect([...page.querySelectorAll('option')].map((option) => option.textContent?.trim())).toContain('OrderTea');
    expect(TestBed.inject(ChatDraftService).chosenTest()).toBe('');   // a test that is no more is chosen no more
  });

  it('opens the site chosen when disconnected', async () => {
    const { page, http } = await shown({ ...STATE, connection: 'disconnected', site: '', request: '', steps: [], proposal: null, testSource: '' });
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Open the site')?.click();
    expect(http.expectOne('api/chat/connect').request.body).toEqual({ site: 'shop' });
  });
});
