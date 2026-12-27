import { Location } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../services/auth/auth-service';

@Component({
  selector: 'app-passwort-wiederherstellen',
  imports: [RouterLink],
  templateUrl: './passwort-wiederherstellen.html',
  styleUrl: '../passwort-aendern/passwort-aendern.css',
})
export class PasswortWiederherstellen implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly location = inject(Location);

  private einladungstoken: string | null = null;

  protected readonly rueckkehr = this.route.snapshot.data['rueckkehr'] === true;
  protected readonly einladung = this.route.snapshot.data['einladung'] === true;
  protected readonly arbeitet = signal(false);
  protected readonly linkGueltig = signal(false);
  protected readonly gesendet = signal(false);
  protected readonly gespeichert = signal(false);
  protected readonly fehler = signal('');

  ngOnInit(): void {
    if (this.einladung) {
      const fragment = this.route.snapshot.fragment ?? '';
      this.einladungstoken = new URLSearchParams(fragment).get('token_hash') || null;
      this.location.replaceState('/konto/erstes-passwort');

      this.linkGueltig.set(this.einladungstoken !== null);
      if (!this.einladungstoken) {
        this.fehler.set('Die Einladung ist ungültig. Bitte einen Administrator um eine neue Einladung.');
      }
    } else if (this.rueckkehr) {
      void this.pruefeLink();
    }
  }

  protected async anfordern(event: SubmitEvent, email: string): Promise<void> {
    event.preventDefault();

    if (this.arbeitet()) {
      return;
    }

    this.fehler.set('');
    this.arbeitet.set(true);

    try {
      await this.auth.forderePasswortResetAn(email.trim());
      this.gesendet.set(true);
    } catch {
      this.fehler.set('Der Link konnte nicht angefordert werden. Versuche es später erneut.');
    } finally {
      this.arbeitet.set(false);
    }
  }

  protected async speichern(
    event: SubmitEvent,
    formular: HTMLFormElement,
    passwort: string,
    wiederholt: string,
  ): Promise<void> {
    event.preventDefault();

    if (this.arbeitet() || !this.linkGueltig()) {
      return;
    }

    this.fehler.set('');
    if (passwort !== wiederholt) {
      this.fehler.set('Die Passwörter stimmen nicht überein.');
      return;
    }

    this.arbeitet.set(true);

    try {
      if (this.einladungstoken) {
        try {
          await this.auth.bestaetigeEinladung(this.einladungstoken);
          this.einladungstoken = null;
        } catch {
          this.einladungstoken = null;
          this.linkGueltig.set(false);
          this.fehler.set('Die Einladung ist ungültig oder abgelaufen. Bitte einen Administrator um eine neue Einladung.');
          return;
        }
      }

      await this.auth.setzePasswortZurueck(passwort);
      formular.reset();
      this.gespeichert.set(true);
    } catch {
      this.fehler.set('Das Passwort konnte nicht gespeichert werden. Prüfe das neue Passwort.');
    } finally {
      this.arbeitet.set(false);
    }
  }

  private async pruefeLink(): Promise<void> {
    const parameter = this.route.snapshot.queryParamMap;
    const code = parameter.get('code');
    const flowId = parameter.get('sb_flow_id');

    this.location.replaceState('/passwort-zuruecksetzen');
    this.arbeitet.set(true);

    try {
      if (!code) {
        this.fehler.set('Der Link ist ungültig oder abgelaufen. Fordere einen neuen Link an.');
        return;
      }

      await this.auth.bestaetigePasswortReset(code, flowId);
      this.linkGueltig.set(true);
    } catch {
      this.fehler.set('Der Link ist ungültig oder abgelaufen. Fordere einen neuen Link an.');
    } finally {
      this.arbeitet.set(false);
    }
  }
}
