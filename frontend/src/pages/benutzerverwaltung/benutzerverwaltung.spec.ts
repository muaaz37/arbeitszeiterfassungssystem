import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { Benutzer, BenutzerService } from '../../services/benutzer/benutzer-service';
import { Benutzerverwaltung } from './benutzerverwaltung';

describe('Benutzerverwaltung', () => {
  const freieMitarbeiterId = '6ed50520-94db-418c-b26e-6a6323025095';

  const aktivesKonto: Benutzer = {
    id: 'konto-1',
    kennung: 'aktiver-benutzer',
    email: 'aktiv@example.test',
    aktiv: true,
    mitarbeiterId: 'mitarbeiter-1',
    rollen: ['MITARBEITER'],
  };

  const deaktiviertesKonto: Benutzer = {
    id: 'konto-2',
    kennung: 'deaktivierter-benutzer',
    email: 'deaktiviert@example.test',
    aktiv: false,
    mitarbeiterId: 'mitarbeiter-2',
    rollen: ['MITARBEITER'],
  };

  const neuesKonto: Benutzer = {
    id: 'konto-3',
    kennung: 'neuer-benutzer',
    email: 'neu@example.test',
    aktiv: true,
    mitarbeiterId: freieMitarbeiterId,
    rollen: ['MITARBEITER'],
  };

  const api = {
    liste: vi.fn(),
    anlegen: vi.fn(),
  };

  let fixture: ComponentFixture<Benutzerverwaltung>;
  let host: HTMLElement;

  beforeEach(() => {
    vi.resetAllMocks();
    api.liste.mockReturnValue(of([aktivesKonto, deaktiviertesKonto]));

    TestBed.configureTestingModule({
      imports: [Benutzerverwaltung],
      providers: [
        provideRouter([]),
        { provide: BenutzerService, useValue: api },
      ],
    });

    fixture = TestBed.createComponent(Benutzerverwaltung);
    host = fixture.nativeElement;
    fixture.detectChanges();
  });

  function oeffneAnlage(): void {
    const button = Array.from(host.querySelectorAll('button'))
      .find((element) => element.textContent?.trim() === 'Benutzer anlegen');

    expect(button).toBeDefined();
    button!.click();
    fixture.detectChanges();
  }

  function fuelleAnlageAus(email: string): void {
    for (const [id, wert] of [
      ['kennung', 'neuer-benutzer'],
      ['anlage-email', email],
    ]) {
      const input = host.querySelector<HTMLInputElement>(`#${id}`)!;
      input.value = wert;
      input.dispatchEvent(new Event('input', { bubbles: true }));
    }

    const select = host.querySelector<HTMLSelectElement>('#mitarbeiter')!;
    select.value = freieMitarbeiterId;
    select.dispatchEvent(new Event('change', { bubbles: true }));
  }

  function sendeAnlageAb(): void {
    host.querySelector('form')!.dispatchEvent(
      new Event('submit', { bubbles: true, cancelable: true }),
    );
    fixture.detectChanges();
  }

  it('zeigt aktive und deaktivierte Benutzer mit ihren Rollen', () => {
    const zeilen = host.querySelectorAll('tbody tr');

    expect(zeilen).toHaveLength(2);
    expect(zeilen[0].textContent).toContain('aktiver-benutzer');
    expect(zeilen[0].textContent).toContain('Aktiv');
    expect(zeilen[0].textContent).toContain('MITARBEITER');
    expect(zeilen[1].textContent).toContain('deaktivierter-benutzer');
    expect(zeilen[1].textContent).toContain('Deaktiviert');
  });

  it('zeigt eine ungültige E-Mail an und sendet das Formular nicht ab', () => {
    oeffneAnlage();
    fuelleAnlageAus('keine-email');
    sendeAnlageAb();

    expect(host.textContent).toContain('Gib eine gültige E-Mail-Adresse ein.');
    expect(api.anlegen).not.toHaveBeenCalled();
  });

  it('lädt nach erfolgreicher Anlage die aktualisierte Benutzerliste', () => {
    api.anlegen.mockReturnValue(of({ id: neuesKonto.id, einladungVersendet: true }));
    api.liste.mockReturnValue(of([aktivesKonto, deaktiviertesKonto, neuesKonto]));

    oeffneAnlage();
    fuelleAnlageAus('neu@example.test');
    sendeAnlageAb();

    expect(api.anlegen).toHaveBeenCalledWith({
      kennung: 'neuer-benutzer',
      email: 'neu@example.test',
      mitarbeiterId: freieMitarbeiterId,
    });
    expect(api.liste).toHaveBeenCalledTimes(2);
    expect(host.querySelector('tbody')?.textContent).toContain('neuer-benutzer');
    expect(host.textContent).toContain('Das Benutzerkonto wurde angelegt und die Einladung versendet.');
  });

  it('zeigt bei erfolgreicher Anlage ohne bestätigten Versand den Hinweis zum erneuten Versand', () => {
    api.anlegen.mockReturnValue(of({ id: neuesKonto.id, einladungVersendet: false }));
    api.liste.mockReturnValue(of([aktivesKonto, deaktiviertesKonto, neuesKonto]));

    oeffneAnlage();
    fuelleAnlageAus(neuesKonto.email);
    sendeAnlageAb();

    const meldung = host.querySelector('.meldung-erfolg')?.textContent;
    expect(meldung).toContain('Das Benutzerkonto wurde angelegt.');
    expect(meldung).toContain('Du kannst die Einladung in der Benutzerliste erneut senden.');
    expect(host.querySelector('[role="alert"]')).toBeNull();
    expect(host.querySelector('form')).toBeNull();
    expect(api.liste).toHaveBeenCalledTimes(2);

    const zeile = Array.from(host.querySelectorAll('tbody tr'))
      .find((element) => element.textContent?.includes(neuesKonto.kennung));
    expect(zeile?.textContent).toContain('Einladung senden');
  });

  it('zeigt die Konfliktmeldung des Backends bei HTTP 409', () => {
    api.anlegen.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 409,
      error: { code: 'KENNUNG_VERGEBEN', message: 'Die Benutzerkennung ist bereits vergeben.' },
    })));

    oeffneAnlage();
    fuelleAnlageAus('neu@example.test');
    sendeAnlageAb();

    expect(host.querySelector('[role="alert"]')?.textContent)
      .toContain('Die Benutzerkennung ist bereits vergeben.');
    expect(host.querySelector('form')).not.toBeNull();
    expect(api.liste).toHaveBeenCalledOnce();
  });
});
