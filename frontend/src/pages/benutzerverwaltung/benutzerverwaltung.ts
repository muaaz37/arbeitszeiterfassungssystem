import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { finalize, Observable } from 'rxjs';
import { ApiAccessError } from '../../services/auth/api-access-error';
import { Benutzer, BenutzerService } from '../../services/benutzer/benutzer-service';

// Vorläufige Auswahl für die lokale Entwicklung, bis Modul B Mitarbeiter bereitstellt.
const entwicklungsmitarbeiter = [
  {
    id: '6ed50520-94db-418c-b26e-6a6323025095',
    name: 'Entwicklungsmitarbeiter 1',
  },
  {
    id: 'ffc537c6-4571-4760-b68c-04ea459278e4',
    name: 'Entwicklungsmitarbeiter 2',
  },
  {
    id: 'fd4d8c88-6050-4b9b-99e9-133c04baca89',
    name: 'Entwicklungsmitarbeiter 3',
  }
];

@Component({
  selector: 'app-benutzerverwaltung',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './benutzerverwaltung.html',
  styleUrl: './benutzerverwaltung.css',
})
export class Benutzerverwaltung {
  private readonly api = inject(BenutzerService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly builder = inject(FormBuilder).nonNullable;

  protected readonly benutzer = signal<Benutzer[]>([]);
  protected readonly laedt = signal(true);
  protected readonly speichert = signal(false);
  protected readonly ladefehler = signal('');
  protected readonly schreibfehler = signal('');
  protected readonly erfolg = signal('');
  protected readonly anlageOffen = signal(false);
  protected readonly bearbeitung = signal<Benutzer | null>(null);

  protected readonly freieMitarbeiter = computed(() => {
    const belegt = new Set(this.benutzer().map((konto) => konto.mitarbeiterId));
    return entwicklungsmitarbeiter.filter((mitarbeiter) => !belegt.has(mitarbeiter.id));
  });

  protected readonly anlageForm = this.builder.group({
    kennung: ['', [Validators.required, Validators.pattern(/^[^@]*[^\s@][^@]*$/), Validators.maxLength(255)]],
    email: ['', [Validators.required, Validators.email, Validators.maxLength(255)]],
    mitarbeiterId: ['', Validators.required],
  });

  protected readonly emailForm = this.builder.group({
    email: ['', [Validators.required, Validators.email, Validators.maxLength(255)]],
  });

  constructor() {
    this.ladeBenutzer();
  }

  protected ladeBenutzer(): void {
    this.laedt.set(true);
    this.ladefehler.set('');

    this.api.liste().pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.laedt.set(false)),
    ).subscribe({
      next: (konten) => this.benutzer.set(konten),
      error: (fehler: unknown) => {
        this.ladefehler.set(this.fehlermeldung(fehler, 'Die Benutzerliste konnte nicht geladen werden.'));
      },
    });
  }

  protected oeffneAnlage(): void {
    this.schliesseFormulare();
    this.erfolg.set('');
    this.anlageForm.reset();
    this.anlageOffen.set(true);
  }

  protected oeffneBearbeitung(konto: Benutzer): void {
    this.schliesseFormulare();
    this.erfolg.set('');
    this.emailForm.reset({ email: konto.email });
    this.bearbeitung.set(konto);
  }

  protected schliesseFormulare(): void {
    this.anlageOffen.set(false);
    this.bearbeitung.set(null);
    this.schreibfehler.set('');
  }

  protected anlegen(): void {
    this.anlageForm.markAllAsTouched();

    if (this.anlageForm.invalid || this.speichert()) {
      return;
    }

    const daten = this.anlageForm.getRawValue();
    if (!this.freieMitarbeiter().some((mitarbeiter) => mitarbeiter.id === daten.mitarbeiterId)) {
      this.schreibfehler.set('Wähle einen verfügbaren Entwicklungsmitarbeiter.');
      return;
    }

    this.speichere(
      this.api.anlegen({ ...daten, kennung: daten.kennung.trim() }),
      (antwort) => antwort.einladungVersendet
        ? 'Das Benutzerkonto wurde angelegt und die Einladung versendet.'
        : 'Das Benutzerkonto wurde angelegt. Der Versand konnte nicht bestätigt werden. Du kannst die Einladung in der Benutzerliste erneut senden.',
    );
  }

  protected emailSpeichern(): void {
    this.emailForm.markAllAsTouched();
    const konto = this.bearbeitung();

    if (!konto || this.emailForm.invalid || this.speichert()) {
      return;
    }

    this.speichere(
      this.api.aendereEmail(konto.id, this.emailForm.getRawValue().email),
      'Die E-Mail-Adresse wurde gespeichert.',
    );
  }

  protected sendeEinladung(konto: Benutzer): void {
    if (this.speichert() || !konto.aktiv) {
      return;
    }

    this.speichere(
      this.api.sendeEinladung(konto.id),
      'Die Einladung wurde versendet.',
    );
  }

  protected statusWechseln(konto: Benutzer): void {
    if (this.speichert()) {
      return;
    }

    if (konto.aktiv && !window.confirm(`Konto „${konto.kennung}“ deaktivieren?`)) {
      return;
    }

    this.speichere(
      this.api.aendereStatus(konto.id, !konto.aktiv),
      konto.aktiv ? 'Das Konto wurde deaktiviert.' : 'Das Konto wurde aktiviert.',
    );
  }

  private speichere<T>(aufruf: Observable<T>, meldung: string | ((antwort: T) => string)): void {
    this.speichert.set(true);
    this.schreibfehler.set('');
    this.erfolg.set('');

    aufruf.pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.speichert.set(false)),
    ).subscribe({
      next: (antwort) => {
        this.schliesseFormulare();
        this.erfolg.set(typeof meldung === 'function' ? meldung(antwort) : meldung);
        this.ladeBenutzer();
      },
      error: (fehler: unknown) => {
        this.schreibfehler.set(this.fehlermeldung(fehler, 'Die Änderung konnte nicht gespeichert werden.'));
      },
    });
  }

  private fehlermeldung(fehler: unknown, standardtext: string): string {
    if (fehler instanceof ApiAccessError) {
      return fehler.message;
    }

    if (fehler instanceof HttpErrorResponse) {
      const antwort: unknown = fehler.error;
      if (antwort && typeof antwort === 'object' &&
        'message' in antwort && typeof antwort.message === 'string') {
        return antwort.message;
      }

      if (fehler.status === 409) {
        return 'Die Änderung wurde wegen eines Konflikts abgelehnt.';
      }
    }

    return standardtext;
  }
}
