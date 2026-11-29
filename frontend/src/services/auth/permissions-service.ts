import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map } from 'rxjs';
import { apiBaseUrl } from './api-config';

interface PermissionsResponse {
  aktiv: boolean;
  berechtigungen: string[];
}

@Injectable({ providedIn: 'root' })
export class PermissionsService {
  private readonly http = inject(HttpClient);

  kannBenutzerVerwalten() {
    return this.http.get<PermissionsResponse>(`${apiBaseUrl}/v1/me/permissions`).pipe(
      map((rechte) =>
        rechte.aktiv && rechte.berechtigungen.includes('benutzer.verwalten'),
      ),
    );
  }
}
