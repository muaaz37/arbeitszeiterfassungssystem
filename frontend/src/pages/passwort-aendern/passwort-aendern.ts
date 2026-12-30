import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../services/auth/auth-service';

@Component({
  selector: 'app-passwort-aendern',
  imports: [RouterLink],
  templateUrl: './passwort-aendern.html',
  styleUrl: './passwort-aendern.css',
})
export class PasswortAendern {
  private readonly auth = inject(AuthService);

  protected readonly speichert = signal(false);
  protected readonly fehler = signal('');
  protected readonly gespeichert = signal(false);

  protected async speichern(
    event: SubmitEvent,
    formular: HTMLFormElement,
    aktuell: string,
    neu: string,
    wiederholt: string,
  ): Promise<void> {
    event.preventDefault();

    if (this.speichert()) {
      return;
    }

    this.fehler.set('');
    this.gespeichert.set(false);

    if (neu !== wiederholt) {
      this.fehler.set('Die neuen Passwörter stimmen nicht überein.');
      return;
    }

    this.speichert.set(true);

    try {
      await this.auth.aenderePasswort(aktuell, neu);
      formular.reset();
      this.gespeichert.set(true);
    } catch {
      this.fehler.set(
        'Das Passwort konnte nicht geändert werden. Prüfe dein aktuelles Passwort und wähle ein neues.',
      );
    } finally {
      this.speichert.set(false);
    }
  }
}
