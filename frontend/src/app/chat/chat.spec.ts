import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { GuideState } from '../api.service';
import { answerSharedState } from '../testing';
import { Chat } from './chat';

const STATE: GuideState = {
  site: 'shop',
  connection: 'logged-in',
  url: 'https://shop.example/',
  message: 'Logged in.',
  request: 'Order tea',
  steps: [{ number: 1, action: 'click', target: 'link "Orders"', value: null, caption: 'Open the orders', shown: 'click link "Orders"', check: false }],
  proposal: { number: 2, action: 'expect_text', target: 'status ""', value: 'Saved', caption: 'Check it is saved', shown: 'expect_text status "" Saved', check: true },
  finished: null,
  testName: 'OrderTea',
  checks: 0,
  testSource: 'class OrderTea {}',
};

describe('Chat', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [Chat], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  async function shown(state: GuideState): Promise<{ page: HTMLElement; http: ReturnType<typeof answerSharedState> }> {
    const fixture = TestBed.createComponent(Chat);
    fixture.detectChanges();
    const http = answerSharedState();
    http.expectOne('api/chat').flush(state);
    await fixture.whenStable();
    fixture.detectChanges();
    return { page: fixture.nativeElement as HTMLElement, http };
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

  it('opens the site chosen when disconnected', async () => {
    const { page, http } = await shown({ ...STATE, connection: 'disconnected', site: '', request: '', steps: [], proposal: null, testSource: '' });
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Open the site')?.click();
    expect(http.expectOne('api/chat/connect').request.body).toEqual({ site: 'shop' });
  });
});
