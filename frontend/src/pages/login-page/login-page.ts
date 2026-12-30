import { Component, inject, OnInit, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../services/auth/auth-service';

@Component({
  selector: 'app-login-page',
  templateUrl: './login-page.html',
  styleUrl: './login-page.css',
  imports: [RouterLink]
})
export class LoginPage implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly anmeldungLaeuft = signal(false);
  protected readonly loginFehlgeschlagen = signal(false);


  ngOnInit(): void {
    if (this.auth.isAuthenticated()) {
      void this.router.navigateByUrl('/dashboard', { replaceUrl: true });
    }
  }

  protected async anmelden(event: SubmitEvent, identifikation: string, passwort: string): Promise<void> {
    event.preventDefault();

    const eingabe = identifikation.trim();
    if (this.anmeldungLaeuft() || !eingabe) return;

    this.anmeldungLaeuft.set(true);
    this.loginFehlgeschlagen.set(false);

    try {
      if (eingabe.includes('@')) {
        await this.auth.login(eingabe, passwort);
      } else {
        await this.auth.loginMitKennung(eingabe, passwort);
      }

      await this.router.navigateByUrl('/dashboard', { replaceUrl: true });
    } catch {
      this.loginFehlgeschlagen.set(true);
    } finally {
      this.anmeldungLaeuft.set(false);
    }
  }
}
