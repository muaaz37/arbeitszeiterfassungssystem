import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  provideRouter,
  Router,
  RouterStateSnapshot,
  UrlTree,
} from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { authGuard } from './auth-guard';
import { AuthService } from './auth-service';

describe('authGuard', () => {
  const auth = { isAuthenticated: vi.fn() };

  beforeEach(() => {
    auth.isAuthenticated.mockReset();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: AuthService, useValue: auth }],
    });
  });

  function runGuard() {
    return TestBed.runInInjectionContext(() =>
      authGuard(
        new ActivatedRouteSnapshot(),
        { url: '/dashboard' } as RouterStateSnapshot,
      ),
    );
  }

  it('erlaubt angemeldeten Benutzern den Zugriff', async () => {
    auth.isAuthenticated.mockReturnValue(true);

    expect(await runGuard()).toBe(true);
  });

  it('leitet anonyme Benutzer zur Angular-Anmeldung', async () => {
    auth.isAuthenticated.mockReturnValue(false);

    const ziel = await runGuard();

    expect(ziel).toBeInstanceOf(UrlTree);
    expect(TestBed.inject(Router).serializeUrl(ziel as UrlTree)).toBe('/');
  });
});
