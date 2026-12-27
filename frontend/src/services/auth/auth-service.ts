import { DestroyRef, inject, Injectable, signal } from '@angular/core';
import type { Session } from '@supabase/supabase-js';
import { ApiAccessError } from './api-access-error';
import { SUPABASE_CLIENT } from './supabase-client';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly supabase = inject(SUPABASE_CLIENT);
  private readonly destroyRef = inject(DestroyRef);
  private readonly sitzung = signal<Session | null>(null);
  private sitzungGesperrt = false;
  private abmeldung: Promise<void> | null = null;

  async init(): Promise<void> {
    const {data: {subscription}} = this.supabase.auth.onAuthStateChange(
      (_ereignis, sitzung) => {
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
    return !this.sitzungGesperrt && this.abmeldung === null && this.sitzung() !== null;
  }

  async login(email: string, password: string): Promise<void> {
    await this.abmeldung?.catch(() => undefined);

    const {data, error} = await this.supabase.auth.signInWithPassword({email, password});
    if (error || !data.session) {
      throw error ?? new ApiAccessError('session');
    }

    this.sitzungGesperrt = false;
    this.sitzung.set(data.session);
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
}
