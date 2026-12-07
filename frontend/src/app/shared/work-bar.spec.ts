import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SITE, answerSharedState } from '../testing';
import { WorkBar } from './work-bar';

describe('WorkBar', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [WorkBar], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  it('gives the site’s login for the session, and empties the password field once sent', async () => {
    const fixture = TestBed.createComponent(WorkBar);
    fixture.detectChanges();
    const http = answerSharedState();
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('Login set for this session');
    (page.querySelector('button.chip') as HTMLButtonElement).click();
    fixture.detectChanges();
    const [login, password] = [...page.querySelectorAll('form input')] as HTMLInputElement[];
    login.value = 'bob';
    login.dispatchEvent(new Event('input'));
    password.value = 'pw';
    password.dispatchEvent(new Event('input'));
    (page.querySelector('form button[type=submit]') as HTMLButtonElement).click();
    const sent = http.expectOne('api/sites/login');
    expect(sent.request.body).toEqual({ site: 'shop', username: 'bob', password: 'pw' });
    sent.flush(SITE);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('form')).toBeNull();
  });
});
