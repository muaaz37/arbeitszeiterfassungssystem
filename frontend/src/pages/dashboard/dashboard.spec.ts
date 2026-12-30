import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of, throwError } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { ApiAccessError } from '../../services/auth/api-access-error';
import { AuthMeService } from '../../services/auth/auth-me-service';
import { AuthService } from '../../services/auth/auth-service';
import { PermissionsService } from '../../services/auth/permissions-service';
import { Dashboard } from './dashboard';

describe('Dashboard', () => {
  function erstelleDashboard(angemeldet: boolean, sitzungsfehler = false) {
    const logout = vi.fn().mockResolvedValue(undefined);

    TestBed.configureTestingModule({
      imports: [Dashboard],
      providers: [
        provideRouter([]),
        {
          provide: AuthService,
          useValue: {
            isAuthenticated: () => angemeldet,
            logout,
          },
        },
        {
          provide: AuthMeService,
          useValue: {
            getMe: () => sitzungsfehler
              ? throwError(() => new ApiAccessError('session'))
              : of({ subject: 'test-id', username: 'test-user' }),
          },
        },
        {
          provide: PermissionsService,
          useValue: {
            kannBenutzerVerwalten: () => of(false),
          },
        },
      ],
    });

    const navigation = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const fixture = TestBed.createComponent(Dashboard);
    fixture.detectChanges();

    const host: HTMLElement = fixture.nativeElement;
    return { fixture, host, logout, navigation };
  }

  it('verlinkt bei abgelaufener Sitzung die Angular-Anmeldung', () => {
    const { host } = erstelleDashboard(false, true);
    const link = host.querySelector<HTMLAnchorElement>('.anmeldebutton');

    expect(link?.textContent?.trim()).toBe('Erneut anmelden');
    expect(link?.getAttribute('href')).toBe('/');
  });

  it('zeigt die gespeicherte Kennung bei aktiver Sitzung', () => {
    const { host } = erstelleDashboard(true);

    expect(host.querySelector('.kontodaten dd')?.textContent?.trim()).toBe('test-user');
    expect(host.querySelector('.anmeldebutton')).toBeNull();
  });

  it('ruft beim Klick auf Abmelden den AuthService auf', async () => {
    const { fixture, host, logout, navigation } = erstelleDashboard(true);
    const button = Array.from(host.querySelectorAll('button'))
      .find((element) => element.textContent?.trim() === 'Abmelden');

    expect(button).toBeDefined();
    button?.click();

    await fixture.whenStable();
    expect(logout).toHaveBeenCalledOnce();
    expect(navigation).toHaveBeenCalledExactlyOnceWith('/', { replaceUrl: true });
  });
});
