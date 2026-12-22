import { Component, computed, inject, signal } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { ApiService, ServerCertificates } from '../api.service';
import { CallStatus } from '../shared/call-status';
import { Dialog } from '../shared/dialog';
import { DialogsService } from '../shared/dialogs.service';
import { ViewCall } from '../shared/view-call';
import { CertificateFactsView } from './certificate-facts';

/**
 * The certificate a model's server shows, which this computer does not trust: read by a handshake alone — nothing is
 * sent to the server —, shown, and trusted on a click by the fingerprint shown, the server asked again.
 */
@Component({
  selector: 'app-certificate-dialog',
  imports: [CallStatus, CertificateFactsView, Dialog, TextPipe],
  template: `
    <app-dialog [title]="'certificate.title' | t: origin()" [wide]="true" (closed)="dialogs.close()">
      @if (shown(); as shown) {
        <p>{{ 'certificate.intro' | t }}</p>
        <app-certificate-facts [facts]="shown.chain[0]" />
        @if (shown.chain.length > 1) {
          <details>
            <summary>{{ 'certificate.signedBy' | t }}</summary>
            <div class="stack">
              @for (signer of shown.chain.slice(1); track signer.sha256) {
                <app-certificate-facts [facts]="signer" />
              }
            </div>
          </details>
        }
        <p class="notice">{{ 'certificate.trustNotice' | t: shown.origin }}</p>
      }
      <app-call-status [call]="call" />
      <div class="row end">
        @if (shown(); as shown) {
          <button type="button" (click)="trust(shown)" [disabled]="!!call.busy()">{{ 'certificate.trustIt' | t }}</button>
        }
        <button type="button" class="secondary" (click)="dialogs.close()">{{ 'common.cancel' | t }}</button>
      </div>
    </app-dialog>
  `,
})
export class CertificateDialog {
  private readonly api = inject(ApiService);
  protected readonly dialogs = inject(DialogsService);
  protected readonly call = new ViewCall();
  protected readonly origin = computed(() => {
    const open = this.dialogs.open();
    return open?.kind === 'server-certificate' ? open.origin : '';
  });
  protected readonly shown = signal<ServerCertificates | undefined>(undefined);

  constructor() {
    this.call.send('certificate.reading', this.api.serverCertificates(this.origin()), (shown) => this.shown.set(shown));
  }

  protected trust(shown: ServerCertificates): void {
    this.call.send('certificate.trusting', this.api.trustServerCertificate(shown.origin, shown.chain[0].sha256), () => {
      this.dialogs.certificateWasTrusted();
      this.dialogs.close();
    });
  }
}
