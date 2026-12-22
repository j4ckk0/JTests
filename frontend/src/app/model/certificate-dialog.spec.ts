import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { DialogsService } from '../shared/dialogs.service';
import { SELF_SIGNED } from '../testing';
import { CertificateDialog } from './certificate-dialog';

describe('CertificateDialog', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [CertificateDialog], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  it('shows the certificate the server shows, and trusts it by the fingerprint shown', async () => {
    const dialogs = TestBed.inject(DialogsService);
    dialogs.serverCertificate('https://llm.example:8443');
    const fixture = TestBed.createComponent(CertificateDialog);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    const read = http.expectOne('api/certificates/server');
    expect(read.request.body).toEqual({ url: 'https://llm.example:8443' });
    read.flush({ origin: 'https://llm.example:8443', chain: [{ ...SELF_SIGNED, expired: true }] });
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('The certificate of https://llm.example:8443');
    expect(page.textContent).toContain('CN=not-this-host');
    expect(page.textContent).toContain('elsewhere.example');
    expect(page.textContent).toContain('itself (self-signed)');
    expect(page.textContent).toContain('out of date');
    expect(page.textContent).toContain('AB:CD:EF');
    expect(page.textContent).toContain('even if it names another host');

    ([...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Trust this certificate') as HTMLButtonElement).click();
    const trusted = http.expectOne('api/certificates/trust');
    expect(trusted.request.body).toEqual({ url: 'https://llm.example:8443', sha256: 'AB:CD:EF' });
    const before = dialogs.certificateTrusted();
    trusted.flush({ certificates: [] });
    expect(dialogs.certificateTrusted()).toBe(before + 1);
    expect(dialogs.open()).toBeUndefined();
  });

  it('says why the certificate could not be read', async () => {
    TestBed.inject(DialogsService).serverCertificate('https://llm.example');
    const fixture = TestBed.createComponent(CertificateDialog);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('api/certificates/server')
      .flush({ error: 'JTests could not read the certificate of https://llm.example: Connection refused' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('Connection refused');
    expect([...page.querySelectorAll('button')].some((b) => b.textContent?.trim() === 'Trust this certificate')).toBe(false);
  });
});
