import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SavedTest, TestPlan } from '../api.service';
import { answerSharedState } from '../testing';
import { TestDetail } from './test-detail';
import { TestsState } from './tests-state';

const TEST: SavedTest = {
  name: 'Orders', request: 'Open the orders', created: '2026-12-07T10:00:00Z', checks: 1, writtenByHand: false,
  lastStatus: '', lastRunAt: '', hasPlan: true, editedByHand: false, demoable: true,
};
const PLAN: TestPlan = {
  hasLogin: true,
  loginStep: 2,
  firstStepNumber: 3,
  loginByHand: false,
  url: 'https://shop.example/',
  steps: [
    { number: 2, action: 'click', target: 'text "Orders"', value: null, caption: 'Open the orders', shown: 'click text "Orders"', check: false,
      expected: { number: 2, action: 'expect_visible', target: 'label "Product"', value: null, caption: 'The form is shown', shown: 'expect_visible label "Product"', check: true } },
    { number: 3, action: 'click', target: 'button "Save"', value: null, caption: 'Save', shown: 'click button "Save"', check: false, expected: null },
  ],
};

describe('TestDetail', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [TestDetail], providers: [TestsState, provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  it('edits the plan: a step moved, explained otherwise, its expected result dropped, then saved', async () => {
    const fixture = TestBed.createComponent(TestDetail);
    fixture.componentRef.setInput('name', 'Orders');
    fixture.detectChanges();
    const http = answerSharedState();
    await fixture.whenStable();
    fixture.detectChanges();
    http.expectOne((request) => request.url === 'api/tests/source').flush({ name: 'Orders', source: 'class Orders {}' });
    http.expectOne((request) => request.url === 'api/tests').flush([TEST]);
    http.expectOne((request) => request.url === 'api/suites').flush([{ name: 'Smoke', title: 'The smoke tests', tests: ['Orders'] }]);
    http.expectOne((request) => request.url === 'api/tests/plan').flush(PLAN);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelectorAll('.plan-steps li')[0].textContent).toContain('Open the site');
    expect(page.querySelectorAll('.plan-steps li')[1].textContent).toContain('Log in');
    expect(page.textContent, 'the suites that run it').toContain('In the suites Smoke.');

    const captions = () => [...page.querySelectorAll<HTMLInputElement>('input.caption')];
    captions()[1].value = 'Save the order';
    captions()[1].dispatchEvent(new Event('input'));
    fixture.detectChanges();
    ([...page.querySelectorAll('button')].find((b) => b.title === 'Up' && !b.disabled) as HTMLButtonElement).click();
    fixture.detectChanges();
    (page.querySelectorAll<HTMLInputElement>('.expected input')[0]).click();
    fixture.detectChanges();
    expect(captions().map((input) => input.value)).toEqual(['Save the order', 'Open the orders']);

    ([...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Save the plan') as HTMLButtonElement).click();
    expect(http.expectOne((request) => request.url === 'api/tests/plan' && request.method === 'POST').request.body).toEqual({
      site: 'shop',
      name: 'Orders',
      steps: [
        { from: 1, caption: 'Save the order', expected: false },
        { from: 0, caption: 'Open the orders', expected: false },
      ],
    });
  });
});
