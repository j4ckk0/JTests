import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SavedTest } from '../api.service';
import { answerSharedState } from '../testing';
import { Tests } from './tests';

const TESTS: SavedTest[] = [
  { name: 'OrderTea', request: 'Order tea', created: '2026-12-06T10:00:00Z', checks: 1, writtenByHand: false, lastStatus: 'passed', lastRunAt: '2026-12-06T10:05:00Z', hasPlan: true, editedByHand: false, demoable: true },
  { name: 'Login', request: 'Log in', created: '2026-12-06T10:00:00Z', checks: 0, writtenByHand: false, lastStatus: '', lastRunAt: '', hasPlan: false, editedByHand: false, demoable: false },
];

describe('Tests', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [Tests], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  it('lists the site’s tests with their checks and last result, and runs the ones chosen', async () => {
    const fixture = TestBed.createComponent(Tests);
    fixture.detectChanges();
    const http = answerSharedState();
    await fixture.whenStable();
    fixture.detectChanges();
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const rows = page.querySelectorAll('tbody tr');
    expect(rows.length).toBe(2);
    expect(rows[0].textContent).toContain('passed');
    expect(rows[1].textContent).toContain('none');
    (rows[0].querySelector('input[type=checkbox]') as HTMLInputElement).click();
    fixture.detectChanges();
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith('Run'))?.click();
    expect(http.expectOne('api/runs/start').request.body).toEqual({ site: 'shop', tests: ['OrderTea'], suite: '', watch: false });
  });
});
