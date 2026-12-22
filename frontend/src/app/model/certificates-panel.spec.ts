import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { TrustedCertificate } from '../api.service';
import { DialogsService } from '../shared/dialogs.service';
import { SELF_SIGNED } from '../testing';
import { CertificatesPanel } from './certificates-panel';

const SERVERS_OWN: TrustedCertificate = { ...SELF_SIGNED, server: 'https://llm.example:8443', file: '' };
const COMPANY: TrustedCertificate = { ...SELF_SIGNED, subject: 'CN=Company CA', selfSigned: false, sha256: '12:34', server: '', file: 'company.pem' };

describe('CertificatesPanel', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [CertificatesPanel], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  async function opened(certificates: TrustedCertificate[]) {
    const fixture = TestBed.createComponent(CertificatesPanel);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('api/certificates').flush({ certificates });
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;
    return { fixture, http, page, button };
  }

  it('lists the certificates trusted, and removes one asked twice', async () => {
    const { fixture, http, page } = await opened([SERVERS_OWN, COMPANY]);
    expect(page.textContent).toContain('Server https://llm.example:8443');
    expect(page.textContent).toContain('Authority, from company.pem');
    expect(page.textContent).toContain('until 2027-01-21');

    page.querySelectorAll<HTMLButtonElement>('app-delete-button button')[1].click();
    fixture.detectChanges();
    expect(page.textContent).toContain('Delete the certificate of CN=Company CA?');
    (page.querySelector('.confirm button.danger') as HTMLButtonElement).click();
    const removed = http.expectOne('api/certificates/remove');
    expect(removed.request.body).toEqual({ sha256: '12:34' });
    removed.flush({ certificates: [SERVERS_OWN] });
    fixture.detectChanges();
    expect(page.textContent).not.toContain('company.pem');
  });

  it('shows what a file holds before trusting it as authorities', async () => {
    const { fixture, http, page, button } = await opened([]);
    expect(page.textContent).toContain('None: JTests trusts the Java runtime');
    const picker = page.querySelector('input[type="file"]') as HTMLInputElement;
    const file = new File(['-----BEGIN CERTIFICATE-----'], 'company.pem');
    Object.defineProperty(picker, 'files', { value: [file] });
    picker.dispatchEvent(new Event('change'));
    const read = http.expectOne((request) => request.url === 'api/certificates/read');
    expect(read.request.params.get('file')).toBe('company.pem');
    read.flush({ certificates: [COMPANY] });
    fixture.detectChanges();
    expect(page.textContent).toContain('company.pem holds:');
    expect(page.textContent).toContain('CN=Company CA');
    expect(page.textContent).toContain('import only your company');

    button('Trust them as authorities')?.click();
    const imported = http.expectOne((request) => request.url === 'api/certificates/import');
    expect(imported.request.body).toBe(file);
    imported.flush({ certificates: [COMPANY] });
    fixture.detectChanges();
    expect(page.textContent).toContain('Authority, from company.pem');
    expect(page.textContent).not.toContain('company.pem holds:');
  });

  it('lists them again once a server\'s certificate is trusted from its dialog', async () => {
    const { fixture, http } = await opened([]);
    TestBed.inject(DialogsService).certificateWasTrusted();
    await fixture.whenStable();
    fixture.detectChanges();
    http.expectOne('api/certificates').flush({ certificates: [SERVERS_OWN] });
  });
});
