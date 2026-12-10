import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { DialogsService } from '../shared/dialogs.service';
import { answerSharedState } from '../testing';
import { Suites } from './suites';

describe('Suites', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      imports: [Suites],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }),
  );

  it('opens File’s export with the suite shown, its tests with it', async () => {
    const fixture = TestBed.createComponent(Suites);
    fixture.detectChanges();
    const http = answerSharedState();
    await fixture.whenStable();
    fixture.detectChanges();
    http
      .expectOne((request) => request.url === 'api/suites')
      .flush([{ name: 'Smoke', title: 'The smoke tests', tests: ['OrderTea'] }]);
    http.expectOne((request) => request.url === 'api/tests').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const dialogs = TestBed.inject(DialogsService);
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text);
    expect(button('Export…'), 'no export before a suite is shown').toBeUndefined();
    button('Smoke')?.click();
    http.expectOne((request) => request.url === 'api/tests/source').flush({ name: 'Smoke', source: '@Suite class Smoke {}' });
    fixture.detectChanges();
    button('Export…')?.click();
    expect(dialogs.open()).toEqual({ kind: 'export', chosen: { tests: [], suites: ['Smoke'] } });
    dialogs.close();
    dialogs.exportTests();
    expect(dialogs.open(), 'File ▸ Export tests… starts with the suite shown').toEqual({ kind: 'export', chosen: { tests: [], suites: ['Smoke'] } });
  });
});
