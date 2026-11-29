import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';
import { ApiAccessError } from './api-access-error';
import { PermissionsService } from './permissions-service';

export const benutzerverwaltungGuard: CanActivateFn = () => {
  const permissions = inject(PermissionsService);
  const router = inject(Router);

  const zurueckZumDashboard = (zugriff: string) =>
    router.createUrlTree(['/dashboard'], { queryParams: { zugriff } });

  return permissions.kannBenutzerVerwalten().pipe(
    map((erlaubt) => erlaubt ? true : zurueckZumDashboard('verweigert')),
    catchError((fehler: unknown) => {
      if (fehler instanceof ApiAccessError && fehler.kind === 'session') {
        return of(router.createUrlTree(['/']));
      }

      const zugriff =
        fehler instanceof ApiAccessError && fehler.kind === 'forbidden'
          ? 'verweigert'
          : 'pruefung-fehlgeschlagen';

      return of(zurueckZumDashboard(zugriff));
    }),
  );
};
