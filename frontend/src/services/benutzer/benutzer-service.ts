import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { apiBaseUrl } from '../auth/api-config';
import { Observable } from 'rxjs';

export interface Benutzer {
  id: string;
  kennung: string;
  email: string;
  aktiv: boolean;
  mitarbeiterId: string;
  rollen: string[];
}

export interface BenutzerAnlage {
  kennung: string;
  email: string;
  mitarbeiterId: string;
}

@Injectable({ providedIn: 'root' })
export class BenutzerService {
  private readonly http = inject(HttpClient);
  private readonly benutzerUrl = `${apiBaseUrl}/v1/benutzer`;

  liste(): Observable<Benutzer[]> {
    return this.http.get<Benutzer[]>(this.benutzerUrl);
  }

  anlegen(anfrage: BenutzerAnlage): Observable<{ id: string; einladungVersendet: boolean }> {
    return this.http.post<{ id: string; einladungVersendet: boolean }>(
      this.benutzerUrl,
      anfrage,
    );
  }

  sendeEinladung(id: string): Observable<void> {
    const url = `${this.benutzerUrl}/${encodeURIComponent(id)}/einladung`;
    return this.http.post<void>(url, null);
  }

  aendereEmail(id: string, email: string): Observable<void> {
    const url = `${this.benutzerUrl}/${encodeURIComponent(id)}`;
    const anfrage = {
      email: email,
    };

    return this.http.patch<void>(url, anfrage);
  }

  aendereStatus(id: string, aktiv: boolean): Observable<void> {
    const url = `${this.benutzerUrl}/${encodeURIComponent(id)}/status`;
    const anfrage = {
      aktiv: aktiv,
    };

    return this.http.patch<void>(url, anfrage);
  }
}
