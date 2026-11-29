import { Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ApiAccessError } from '../../services/auth/api-access-error';
import { AuthMeService } from '../../services/auth/auth-me-service';
import { AuthService } from '../../services/auth/auth-service';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { PermissionsService } from '../../services/auth/permissions-service';

@Component({
  selector: 'app-dashboard',
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.css',
  imports: [RouterLink],
})
export class Dashboard {
  private readonly auth = inject(AuthService);
  private readonly authMe = inject(AuthMeService);

  protected readonly username = signal('');
  protected readonly problem = signal<{ message: string; showLogin: boolean } | null>(null);

  protected readonly abmeldungLaeuft = signal(false);
  protected readonly abmeldungFehlgeschlagen = signal(false);

  protected readonly kannBenutzerVerwalten = signal(false);

  protected readonly verwaltungszugriff = toSignal(
    inject(ActivatedRoute).queryParamMap.pipe(map((params) => params.get('zugriff'))),
    { initialValue: null },
  );

  constructor() {
    this.authMe.getMe().pipe(takeUntilDestroyed()).subscribe({
      next: (user) => this.username.set(user.username),
      error: (error: unknown) => {
        const apiError = error instanceof ApiAccessError ? error : null;

        this.problem.set({
          message: apiError?.message ?? 'Die Benutzeridentität konnte nicht geladen werden.',
          showLogin: apiError?.kind === 'session',
        });
      },
    });
    inject(PermissionsService).kannBenutzerVerwalten().pipe(
      takeUntilDestroyed(),
    ).subscribe({
      next: (erlaubt) => this.kannBenutzerVerwalten.set(erlaubt),
      error: () => this.kannBenutzerVerwalten.set(false),
    });
  }

  protected kannAbmelden(): boolean {
    return this.auth.isAuthenticated();
  }

  protected async abmelden(): Promise<void> {
    this.abmeldungLaeuft.set(true);
    this.abmeldungFehlgeschlagen.set(false);

    try {
      await this.auth.logout();
    } catch {
      this.abmeldungFehlgeschlagen.set(true);
      this.abmeldungLaeuft.set(false);
    }
  }

  protected async login(): Promise<void> {
    try {
      await this.auth.login(true);
    } catch {
      this.problem.set({
        message: 'Die Anmeldung konnte nicht gestartet werden. Bitte versuche es erneut.',
        showLogin: true,
      });
    }
  }

  protected getAccountUrl(): string {
    return this.auth.getAccountUrl();
  }
}
