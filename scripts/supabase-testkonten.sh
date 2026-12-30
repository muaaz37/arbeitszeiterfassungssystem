#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."

if [[ ! -f .env || ! -f supabase/.env ]]; then
  echo "Lege zuerst die beiden lokalen .env-Dateien aus den Vorlagen an." >&2
  exit 1
fi

docker compose up -d --wait db auth api-gw

testkonto() {
  local kennung="$1" variable="$2" id="$3"

  if node --env-file=.env -e 'process.exit(process.env[process.argv[1]]?.trim() ? 0 : 1)' "$variable"; then
    echo "$kennung ist bereits zugeordnet."
    return
  fi

  node --env-file=supabase/.env --input-type=module - "$kennung" "$variable" "$id" <<'JS'
import { readFileSync, renameSync, writeFileSync } from 'node:fs';

const [kennung, variable, id] = process.argv.slice(2);
const { SUPABASE_PUBLIC_URL, SUPABASE_SECRET_KEY } = process.env;
const url = new URL('/auth/v1/admin/users', SUPABASE_PUBLIC_URL);

if (!SUPABASE_SECRET_KEY || !['localhost', '127.0.0.1', '[::1]'].includes(url.hostname) ||
    !['http:', 'https:'].includes(url.protocol)) {
  throw new Error('Prüfe die lokale Supabase-URL und den Supabase-Schlüssel.');
}

const optionen = {
  headers: { apikey: SUPABASE_SECRET_KEY, 'Content-Type': 'application/json' },
  redirect: 'error',
  signal: AbortSignal.timeout(8000),
};

let antwort = await fetch(`${url}/${id}`, optionen);
if (antwort.status === 404) {
  const testkonten = {
    'test-app-admin': { email: 'admin@example.de', password: 'admin123' },
    'test-user': { email: 'user@example.de', password: 'test123' },
  };

  antwort = await fetch(url, {
    ...optionen,
    method: 'POST',
    body: JSON.stringify({
      id,
      ...testkonten[kennung],
      email_confirm: true,
      app_metadata: { lokales_testkonto: kennung },
    }),
  });
}

if (!antwort.ok) {
  const fehler = await antwort.json().catch(() => null);
  if (['email_exists', 'user_already_exists'].includes(fehler?.error_code)) {
    throw new Error(`E-Mail-Adresse für ${kennung} bereits vergeben. Trage ${variable} in .env ein.`);
  }
  throw new Error(`Supabase konnte ${kennung} nicht einrichten (${antwort.status}).`);
}
const konto = await antwort.json();
if (konto.id !== id || konto.app_metadata?.lokales_testkonto !== kennung) {
  throw new Error(`Die vorhandene Identität konnte ${kennung} nicht zugeordnet werden.`);
}

const eintrag = new RegExp(`^[ \\t]*${variable}=.*\\r?\\n?`, 'gm');
const inhalt = readFileSync('.env', 'utf8').replace(eintrag, '').trimEnd();
const temporaer = `.env.testkonten-${process.pid}`;
writeFileSync(temporaer, `${inhalt}\n${variable}=${id}\n`, { mode: 0o600, flag: 'wx' });
renameSync(temporaer, '.env');
console.log(`${kennung} ist eingerichtet.`);
JS
}

testkonto test-app-admin LOKALER_ADMIN_SUPABASE_ID 286d77c7-f26b-48c7-8eba-1880c820edb8
testkonto test-user LOKALER_MITARBEITER_SUPABASE_ID fa77ac52-dba0-4e56-958a-f54898ac4ab9
