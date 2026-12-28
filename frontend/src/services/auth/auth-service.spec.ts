import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthService } from './auth-service';
import { SUPABASE_CLIENT } from './supabase-client';

describe('AuthService', () => {
  let auth: AuthService;
  const sitzung = { access_token: 'test-token' };
  const supabaseAuth = {
    getSession: vi.fn(),
    onAuthStateChange: vi.fn(),
    signInWithPassword: vi.fn(),
    signOut: vi.fn(),
  };

  beforeEach(async () => {
    supabaseAuth.getSession.mockReset().mockResolvedValue({
      data: { session: sitzung },
      error: null,
    });
    supabaseAuth.onAuthStateChange.mockReset().mockReturnValue({
      data: { subscription: { unsubscribe: vi.fn() } },
    });
    supabaseAuth.signInWithPassword.mockReset().mockResolvedValue({
      data: { session: sitzung },
      error: null,
    });
    supabaseAuth.signOut.mockReset().mockResolvedValue({ error: null });

    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: SUPABASE_CLIENT, useValue: { auth: supabaseAuth } },
      ],
    });

    auth = TestBed.inject(AuthService);
    await auth.init();
  });

  it('meldet den Benutzer mit E-Mail-Adresse und Passwort an', async () => {
    await auth.logout();

    await auth.login('mitarbeiter@example.test', 'test-passwort');

    expect(supabaseAuth.signInWithPassword).toHaveBeenCalledWith({
      email: 'mitarbeiter@example.test',
      password: 'test-passwort',
    });
    expect(auth.isAuthenticated()).toBe(true);
  });

  it('beendet die lokale Supabase-Sitzung und sperrt den Token-Zugriff', async () => {
    await auth.logout();

    expect(supabaseAuth.signOut).toHaveBeenCalledExactlyOnceWith({ scope: 'local' });
    expect(auth.isAuthenticated()).toBe(false);
    await expect(auth.getAccessToken()).rejects.toMatchObject({ kind: 'session' });
  });

  it('gibt einen fehlgeschlagenen Logout zurück und behält die Sitzung bei', async () => {
    const fehler = new Error('Abmeldung fehlgeschlagen');
    supabaseAuth.signOut.mockResolvedValue({ error: fehler });

    await expect(auth.logout()).rejects.toBe(fehler);
    expect(auth.isAuthenticated()).toBe(true);
  });

  it('liefert das aktuelle Zugriffstoken aus der Supabase-Sitzung', async () => {
    supabaseAuth.getSession.mockResolvedValue({
      data: { session: { access_token: 'erneuertes-token' } },
      error: null,
    });

    await expect(auth.getAccessToken()).resolves.toBe('erneuertes-token');
  });

  it('sperrt den Token-Zugriff nach einem fehlgeschlagenen Sitzungsabruf', async () => {
    supabaseAuth.getSession.mockResolvedValue({
      data: { session: null },
      error: new Error('Sitzung konnte nicht erneuert werden'),
    });

    await expect(auth.getAccessToken()).rejects.toMatchObject({ kind: 'session' });

    expect(supabaseAuth.signOut).toHaveBeenCalledExactlyOnceWith({ scope: 'local' });
    expect(auth.isAuthenticated()).toBe(false);
  });
});
