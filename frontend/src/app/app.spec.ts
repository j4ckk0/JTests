import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';

describe('App', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }),
  );

  it('shows what the server says the application is', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).match('api/about').forEach((request) => request.flush({ name: 'JTests', version: '1.2.3' }));
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('header')?.textContent).toContain('JTests');
    expect(page.querySelector('footer')?.textContent).toContain('1.2.3');
  });

  it('opens the pages of the models to download, of JTests’ releases and of its licences from Help', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).match('api/about').forEach((request) => request.flush({ name: 'JTests', version: '1.2.3' }));
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(text)) as HTMLButtonElement;
    button('Help').click();
    fixture.detectChanges();
    const opened = vi.spyOn(window, 'open').mockReturnValue(null);
    button('Language models to download').click();
    expect(opened).toHaveBeenCalledWith('https://github.com/j4ckk0/JTests/blob/main/doc/MODELS.md', '_blank', 'noopener');
    button('Help').click();
    fixture.detectChanges();
    button('JTests releases').click();
    expect(opened).toHaveBeenCalledWith('https://github.com/j4ckk0/JTests/releases', '_blank', 'noopener');
    button('Help').click();
    fixture.detectChanges();
    button('Licences and third-party software').click();
    expect(opened).toHaveBeenCalledWith('https://github.com/j4ckk0/JTests/blob/main/NOTICE', '_blank', 'noopener');
    button('Help').click();
    fixture.detectChanges();
    button('What JTests carries').click();
    expect(opened).toHaveBeenCalledWith('https://github.com/j4ckk0/JTests/blob/main/doc/COMPONENTS.md', '_blank', 'noopener');
    opened.mockRestore();
  });

  it('opens File’s imports and export in a dialog over the view, which Escape closes', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).match('api/about').forEach((request) => request.flush({ name: 'JTests', version: '1.2.3' }));
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(text)) as HTMLButtonElement;
    for (const [entry, dialog] of [
      ['Import tests…', 'Import tests'],
      ['Export tests…', 'Export tests'],
      ['Download a model…', 'Download a model'],
      ['Import a model…', 'Import a model'],
    ]) {
      button('File').click();
      fixture.detectChanges();
      button(entry).click();
      fixture.detectChanges();
      expect(page.querySelector('app-dialog [role=dialog]')?.getAttribute('aria-label')).toBe(dialog);
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      fixture.detectChanges();
      expect(page.querySelector('app-dialog'), dialog + ' closed').toBeNull();
    }
  });

  it('says so when the server cannot be reached', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .match('api/about')
      .forEach((request) => request.error(new ProgressEvent('error')));
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('.error')?.textContent).toContain('cannot be reached');
  });

  it('says the program has stopped once File ▸ Quit has stopped it', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    vi.spyOn(window, 'close').mockImplementation(() => undefined);
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    [...page.querySelectorAll('button')].find((b) => b.textContent?.includes('Quit'))?.click();
    TestBed.inject(HttpTestingController).expectOne('api/quit').flush({ ok: true });
    fixture.detectChanges();
    expect(page.textContent).toContain('JTests stopped');
    vi.restoreAllMocks();
  });
});
