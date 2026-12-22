import { Component, input } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { CertificateFacts } from '../api.service';

/** A certificate as the user checks it before trusting it: whom it is for, who signed it, when it is valid, its fingerprint. */
@Component({
  selector: 'app-certificate-facts',
  imports: [TextPipe],
  template: `
    <dl class="facts">
      <dt>{{ 'certificate.subject' | t }}</dt>
      <dd>{{ facts().subject }}</dd>
      @if (facts().names.length) {
        <dt>{{ 'certificate.names' | t }}</dt>
        <dd>{{ facts().names.join(', ') }}</dd>
      }
      <dt>{{ 'certificate.issuer' | t }}</dt>
      <dd>{{ facts().selfSigned ? ('certificate.selfSigned' | t) : facts().issuer }}</dd>
      <dt>{{ 'certificate.valid' | t }}</dt>
      <dd>
        {{ 'certificate.validRange' | t: facts().validFrom : facts().validUntil }}
        @if (facts().expired) {
          <span class="badge failed">{{ 'certificate.expired' | t }}</span>
        }
      </dd>
      <dt>{{ 'certificate.fingerprint' | t }}</dt>
      <dd><code class="fingerprint">{{ facts().sha256 }}</code></dd>
    </dl>
  `,
  styles: `
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 0.25rem 1rem;
      margin: 0;
    }
    dt {
      color: var(--muted);
    }
    dd {
      margin: 0;
      overflow-wrap: anywhere;
    }
  `,
})
export class CertificateFactsView {
  readonly facts = input.required<CertificateFacts>();
}
