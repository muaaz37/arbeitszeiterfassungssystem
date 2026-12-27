import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { apiAuthInterceptor } from './api-auth-interceptor';
import { ApiAccessError } from './api-access-error';
import { AuthService } from './auth-service';

describe('apiAuthInterceptor', () => {
  const apiUrl = '/api/v1/auth/me';
  const auth = {
    getAccessToken: vi.fn<() => Promise<string>>(),
    invalidateSession: vi.fn(),
  };

  let client: HttpClient;
  let http: HttpTestingController;

  beforeEach(() => {
    auth.getAccessToken.mockReset().mockResolvedValue('old-token');
    auth.invalidateSession.mockReset();

    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([apiAuthInterceptor])),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: auth },
      ],
    });

    client = TestBed.inject(HttpClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('ergänzt das Bearer-Token bei der eigenen API', async () => {
    const result = firstValueFrom(client.get(apiUrl));
    const request = await vi.waitFor(() => http.expectOne(apiUrl));

    expect(auth.getAccessToken).toHaveBeenCalledOnce();
    expect(request.request.headers.get('Authorization')).toBe('Bearer old-token');

    request.flush({ subject: 'test-id', username: 'test-user' });
    await expect(result).resolves.toEqual({ subject: 'test-id', username: 'test-user' });
  });

  it.each(['https://example.invalid/api/v1/auth/me', '/apiary/example'])(
    'sendet kein Token an %s',
    async (url) => {
      const result = firstValueFrom(client.get(url));
      const request = http.expectOne(url);

      expect(request.request.headers.has('Authorization')).toBe(false);
      expect(auth.getAccessToken).not.toHaveBeenCalled();

      request.flush({});
      await result;
    },
  );

  it('wartet bei parallelen Anfragen auf das erneuerte Token', async () => {
    const permissionsUrl = '/api/v1/me/permissions';
    let finishRefresh!: (token: string) => void;

    const token = new Promise<string>((resolve) => {
      finishRefresh = resolve;
    });
    auth.getAccessToken.mockReturnValue(token);

    const first = firstValueFrom(client.get(apiUrl));
    const second = firstValueFrom(client.get(permissionsUrl));

    http.expectNone(apiUrl);
    http.expectNone(permissionsUrl);

    finishRefresh('new-token');

    const firstRequest = await vi.waitFor(() => http.expectOne(apiUrl));
    const secondRequest = await vi.waitFor(() => http.expectOne(permissionsUrl));

    for (const request of [firstRequest, secondRequest]) {
      expect(request.request.headers.get('Authorization')).toBe('Bearer new-token');
      request.flush({});
    }

    await Promise.all([first, second]);
  });

  it('hält die Anfrage bei fehlgeschlagenem Tokenabruf zurück', async () => {
    auth.getAccessToken.mockRejectedValue(new ApiAccessError('session'));

    await expect(firstValueFrom(client.get(apiUrl))).rejects.toMatchObject({
      kind: 'session',
    });

    http.expectNone(apiUrl);
  });

  it('meldet bei 401 einen Sitzungsfehler und wiederholt den Schreibaufruf nicht', async () => {
    const result = firstValueFrom(client.post(apiUrl, {}));
    const request = await vi.waitFor(() => http.expectOne(apiUrl));

    request.flush(null, { status: 401, statusText: 'Unauthorized' });

    await expect(result).rejects.toMatchObject({ kind: 'session' });
    expect(auth.invalidateSession).toHaveBeenCalledOnce();
    http.expectNone(apiUrl);
  });

  it('meldet bei 403 fehlende Berechtigung', async () => {
    const result = firstValueFrom(client.get(apiUrl));
    const request = await vi.waitFor(() => http.expectOne(apiUrl));

    request.flush(null, { status: 403, statusText: 'Forbidden' });

    await expect(result).rejects.toMatchObject({ kind: 'forbidden' });
    expect(auth.invalidateSession).not.toHaveBeenCalled();
  });

  it('erhält die konkrete Backend-Meldung bei einem Identitätsanbieterfehler', async () => {
    const result = firstValueFrom(client.post('/api/v1/benutzer', {}));
    const request = await vi.waitFor(() => http.expectOne('/api/v1/benutzer'));
    const body = {
      code: 'IDENTITAETSANBIETER_FEHLER',
      message: 'Der Identitätsanbieter hat den Vorgang nicht bestätigt.',
      status: 502,
    };

    request.flush(body, { status: 502, statusText: 'Bad Gateway' });

    await expect(result).rejects.toMatchObject({ status: 502, error: body });
  });

  it('meldet einen Gateway-Ausfall ohne API-Fehlerantwort als Netzwerkfehler', async () => {
    const result = firstValueFrom(client.get(apiUrl));
    const request = await vi.waitFor(() => http.expectOne(apiUrl));
    request.flush('Bad Gateway', { status: 502, statusText: 'Bad Gateway' });

    await expect(result).rejects.toMatchObject({ kind: 'network' });
  });

  it('meldet einen Netzwerkfehler', async () => {
    const result = firstValueFrom(client.get(apiUrl));
    const request = await vi.waitFor(() => http.expectOne(apiUrl));

    request.error(new ProgressEvent('error'));

    await expect(result).rejects.toMatchObject({ kind: 'network' });
  });
});
