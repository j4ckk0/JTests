import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { answerSharedState } from '../testing';
import { Suites } from './suites';

describe('Suites', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      imports: [Suites],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }),
  );

  it('exports the suite shown, its tests with it, in the format chosen', async () => {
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
    expect(
      page.querySelector('app-export-control'),
      'no export before a suite is shown',
    ).toBeNull();
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Smoke')?.click();
    http
      .expectOne((request) => request.url === 'api/tests/source')
      .flush({ name: 'Smoke', source: '@Suite class Smoke {}' });
    fixture.detectChanges();
    const format = page.querySelector('select[aria-label="Export as"]') as HTMLSelectElement;
    format.value = 'gradle';
    format.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Export')?.click();
    const download = http.expectOne((request) => request.url === 'api/tests/export');
    expect(download.request.params.get('suites')).toBe('Smoke');
    expect(download.request.params.get('tests')).toBe('');
    expect(download.request.params.get('format')).toBe('gradle');
  });

  it('writes a ready-to-run suite, says where while the browser downloads it from there', async () => {
    const downloaded: string[] = [];
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      downloaded.push(this.getAttribute('href') + ' as ' + this.download);
    });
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
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Smoke')?.click();
    http.expectOne((request) => request.url === 'api/tests/source').flush({ name: 'Smoke', source: '@Suite class Smoke {}' });
    fixture.detectChanges();
    const format = page.querySelector('select[aria-label="Export as"]') as HTMLSelectElement;
    expect([...format.options].map((option) => option.textContent?.trim())).toContain("Ready-to-run suite (this computer's platform)");
    format.value = 'runnable';
    format.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Export')?.click();
    fixture.detectChanges();
    const written = http.expectOne('api/tests/export/runnable');
    expect(written.request.method).toBe('POST');
    expect(written.request.body).toEqual({ site: 'shop', tests: [], suites: ['Smoke'] });
    const building = [...page.querySelectorAll('app-export-control button')][0] as HTMLButtonElement;
    expect(building.textContent?.trim()).toContain('Writing the ready-to-run suite');
    expect(building.disabled).toBe(true);
    written.flush({
      file: '/home/alice/.jtests/exports/shop-Smoke-linux.tar.gz',
      fileName: 'shop-Smoke-linux.tar.gz',
      size: 151_000_000,
      platform: 'linux',
    });
    fixture.detectChanges();
    expect(downloaded).toEqual(['api/tests/export/file?name=shop-Smoke-linux.tar.gz as shop-Smoke-linux.tar.gz']);
    const status = page.querySelector('app-export-control [role=status]')?.textContent ?? '';
    expect(status).toContain('Written to /home/alice/.jtests/exports/shop-Smoke-linux.tar.gz (151 MB)');
    expect(page.querySelector('app-export-control a')?.getAttribute('href')).toBe('api/tests/export/file?name=shop-Smoke-linux.tar.gz');
    expect(building.textContent?.trim()).toBe('Export');
    click.mockRestore();
  });
});
