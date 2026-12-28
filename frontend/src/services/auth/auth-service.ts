import { DestroyRef, inject, Injectable, signal } from '@angular/core';
import type { Session } from '@supabase/supabase-js';
import { ApiAccessError } from './api-access-error';
import { SUPABASE_CLIENT } from './supabase-client';
import { HttpClient } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { authLoginUrl } from './api-config';


interface AnmeldeTokens {
  accessToken: string;
  refreshToken: string;
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly supabase = inject(SUPABASE_CLIENT);
  private readonly destroyRef = inject(DestroyRef);
  private readonly sitzung = signal<Session | null>(null);
  private sitzungGesperrt = false;
  private abmeldung: Promise<void> | null = null;
  private readonly recoveryAktiv = signal(false);
  private readonly http = inject(HttpClient);

  async init(): Promise<void> {
    const {data: {subscription}} = this.supabase.auth.onAuthStateChange(
      (ereignis, sitzung) => {
        if (ereignis === 'PASSWORD_RECOVERY') {
          this.recoveryAktiv.set(sitzung !== null);
        } else if (ereignis === 'SIGNED_OUT') {
          this.recoveryAktiv.set(false);
        }

        if (!this.sitzungGesperrt) {
          this.sitzung.set(sitzung);
        }
      },
    );
    this.destroyRef.onDestroy(() => subscription.unsubscribe());

    const {data, error} = await this.supabase.auth.getSession();
    this.sitzung.set(error ? null : data.session);
  }

  isAuthenticated(): boolean {
    return !this.sitzungGesperrt && !this.recoveryAktiv() && this.abmeldung === null && this.sitzung() !== null;
  }

  async login(email: string, password: string): Promise<void> {
    await this.abmeldung?.catch(() => undefined);

    const { data, error } = await this.supabase.auth.signInWithPassword({ email, password });
    this.uebernehmeAnmeldung(data.session, error);
  }

  async loginMitKennung(kennung: string, passwort: string): Promise<void> {
    await this.abmeldung?.catch(() => undefined);

    const tokens = await firstValueFrom(
      this.http.post<AnmeldeTokens>(authLoginUrl, { kennung, passwort }),
    );
    const { data, error } = await this.supabase.auth.setSession({
      access_token: tokens.accessToken,
      refresh_token: tokens.refreshToken,
    });

    this.uebernehmeAnmeldung(data.session, error);
  }

  private uebernehmeAnmeldung(sitzung: Session | null, fehler: Error | null): void {
    if (fehler || !sitzung) {
      throw fehler ?? new ApiAccessError('session');
    }

    this.sitzungGesperrt = false;
    this.recoveryAktiv.set(false);
    this.sitzung.set(sitzung);
  }

  async logout(): Promise<void> {
    await this.beendeSitzung();
    this.sitzung.set(null);
  }

  invalidateSession(): void {
    if (this.sitzungGesperrt) {
      return;
    }

    this.sitzungGesperrt = true;
    this.sitzung.set(null);
    void this.beendeSitzung().catch(() => undefined);
  }

  async getAccessToken(): Promise<string> {
    if (!this.isAuthenticated()) {
      throw new ApiAccessError('session');
    }

    try {
      const {data, error} = await this.supabase.auth.getSession();
      if (!error && data.session && this.isAuthenticated()) {
        return data.session.access_token;
      }
    } catch {
      // Ein fehlgeschlagener Sitzungsabruf wird unten behandelt.
    }

    if (this.abmeldung === null) {
      this.invalidateSession();
    }
    throw new ApiAccessError('session');
  }

  private beendeSitzung(): Promise<void> {
    this.abmeldung ??= this.supabase.auth.signOut({scope: 'local'})
      .then(({error}) => {
        if (error) {
          throw error;
        }
      })
      .finally(() => {
        this.abmeldung = null;
      });

    return this.abmeldung;
  }

  async aenderePasswort(aktuellesPasswort: string, neuesPasswort: string): Promise<void> {
    if (!this.isAuthenticated()) {
      throw new ApiAccessError('session');
    }

    const {error} = await this.supabase.auth.updateUser({
      current_password: aktuellesPasswort,
      password: neuesPasswort,
    });

    if (error) {
      throw error;
    }
  }

  async forderePasswortResetAn(email: string): Promise<void> {
    const { error } = await this.supabase.auth.resetPasswordForEmail(email, {
      redirectTo: `${window.location.origin}/passwort-zuruecksetzen`,
    });

    if (error) throw error
  }

  async bestaetigePasswortReset(code: string, flowId: string | null): Promise<void> {
    this.recoveryAktiv.set(false);

    const { data, error } = await this.supabase.auth.exchangeCodeForSession(
      code,
      flowId ? { flowId } : undefined,
    );

    if (error || !data.session || !this.recoveryAktiv()) {
      throw error ?? new ApiAccessError('session');
    }

    this.sitzungGesperrt = false;
    this.sitzung.set(data.session);
  }

  async bestaetigeEinladung(tokenHash: string): Promise<void> {
    this.recoveryAktiv.set(false);

    const { data, error } = await this.supabase.auth.verifyOtp({
      token_hash: tokenHash,
      type: 'recovery',
    });

    if (error || !data.session || !this.recoveryAktiv()) {
      throw error ?? new ApiAccessError('session');
    }

    this.sitzungGesperrt = false;
    this.sitzung.set(data.session);
  }

  async setzePasswortZurueck(passwort: string): Promise<void> {
    if (!this.recoveryAktiv() || this.sitzung() === null) {
      throw new ApiAccessError('session');
    }

    const { error } = await this.supabase.auth.updateUser({ password: passwort });
    if (error) throw error

    this.recoveryAktiv.set(false);
    this.invalidateSession();
  }
}
