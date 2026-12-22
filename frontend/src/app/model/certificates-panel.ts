import { Component, effect, inject, signal, untracked } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { ApiService, CertificateFacts, TrustedCertificate } from '../api.service';
import { CallStatus } from '../shared/call-status';
import { DeleteButton } from '../shared/delete-button';
import { DialogsService } from '../shared/dialogs.service';
import { ViewCall } from '../shared/view-call';
import { CertificateFactsView } from './certificate-facts';

/**
 * The certificates JTests trusts beyond the Java runtime's: the servers' own, trusted from their certificate's dialog,
 * and the authorities imported from a file — read and shown first, trusted on a click. Each can be removed.
 */
@Component({
  selector: 'app-certificates',
  imports: [CallStatus, CertificateFactsView, DeleteButton, TextPipe],
  template: `
    <section class="panel stack" [attr.aria-label]="'certificates.title' | t">
      <h2>{{ 'certificates.title' | t }}</h2>
      <p class="muted">{{ 'certificates.intro' | t }}</p>
      @if (list(); as list) {
        @if (list.length) {
          <table class="list">
            <tbody>
              @for (one of list; track one.sha256 + one.server) {
                <tr>
                  <td>
                    <strong>{{ one.server ? ('certificates.server' | t: one.server) : ('certificates.authority' | t: one.file) }}</strong>
                    <div class="muted">
                      {{ one.subject }} · {{ 'certificates.until' | t: one.validUntil }}
                      @if (one.expired) {
                        <span class="badge failed">{{ 'certificate.expired' | t }}</span>
                      }
                    </div>
                    <code class="muted fingerprint">{{ one.sha256 }}</code>
                  </td>
                  <td class="actions">
                    <app-delete-button [what]="'delete.certificate' | t: (one.server || one.subject)" [consequence]="'certificates.deleteConsequence' | t"
                                       [disabled]="!!call.busy()" (confirmed)="remove(one.sha256)" />
                  </td>
                </tr>
              }
            </tbody>
          </table>
        } @else {
          <p class="muted">{{ 'certificates.none' | t }}</p>
        }
      }
      @if (file(); as file) {
        <div class="stack chosen-file">
          <strong>{{ 'certificates.inFile' | t: file.name }}</strong>
          @for (facts of read(); track facts.sha256) {
            <app-certificate-facts [facts]="facts" />
          }
          <p class="notice">{{ 'certificates.trustFileNotice' | t }}</p>
          <div class="row">
            <button type="button" (click)="trustFile(file)" [disabled]="!!call.busy()">{{ 'certificates.trustFile' | t }}</button>
            <button type="button" class="secondary" (click)="forgetFile()">{{ 'common.cancel' | t }}</button>
          </div>
        </div>
      } @else {
        <div class="row">
          <button type="button" class="secondary" (click)="picker.click()" [disabled]="!!call.busy()">{{ 'certificates.import' | t }}</button>
          <span class="muted small">{{ 'certificates.formats' | t }}</span>
        </div>
      }
      <input #picker type="file" accept=".pem,.crt,.cer,.der" hidden [attr.aria-label]="'certificates.fileLabel' | t" (change)="choose(picker)" />
      <app-call-status [call]="call" />
    </section>
  `,
  styles: `
    .chosen-file {
      border: 1px solid var(--border);
      border-radius: 6px;
      padding: 0.5rem 0.75rem;
    }
    .fingerprint {
      overflow-wrap: anywhere;
      font-size: 0.8rem;
    }
  `,
})
export class CertificatesPanel {
  private readonly api = inject(ApiService);
  private readonly dialogs = inject(DialogsService);
  protected readonly call = new ViewCall();
  protected readonly list = signal<TrustedCertificate[] | undefined>(undefined);
  /** The file chosen, and the certificates it holds, before they are trusted. */
  protected readonly file = signal<File | undefined>(undefined);
  protected readonly read = signal<CertificateFacts[]>([]);
  private trustedSeen: number;

  constructor() {
    this.trustedSeen = this.dialogs.certificateTrusted();
    this.refresh();
    // a server's certificate trusted from its dialog: the list shows it
    effect(() => {
      const trusted = this.dialogs.certificateTrusted();
      if (trusted === this.trustedSeen) return;
      this.trustedSeen = trusted;
      untracked(() => this.refresh());
    });
  }

  /** A file chosen: read by the server, shown before it is trusted; the picker emptied, so that the same file can be chosen again. */
  protected choose(picker: HTMLInputElement): void {
    const file = picker.files?.[0];
    picker.value = '';
    if (!file) return;
    this.call.send('certificates.readingFile', this.api.readCertificates(file), (answer) => {
      this.read.set(answer.certificates);
      this.file.set(file);
    });
  }

  protected trustFile(file: File): void {
    this.call.send('certificates.importing', this.api.importCertificates(file), (answer) => {
      this.list.set(answer.certificates);
      this.forgetFile();
    });
  }

  protected forgetFile(): void {
    this.file.set(undefined);
    this.read.set([]);
  }

  protected remove(sha256: string): void {
    this.call.send('certificates.removing', this.api.removeCertificate(sha256), (answer) => this.list.set(answer.certificates));
  }

  private refresh(): void {
    this.call.send('certificates.reading', this.api.certificates(), (answer) => this.list.set(answer.certificates));
  }
}
