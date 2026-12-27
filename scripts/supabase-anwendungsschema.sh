#!/usr/bin/env bash
set -euo pipefail

# Run Compose from the project root.
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."

# Start the database and local mail service.
docker compose --profile mail up -d --wait db mailpit

# Apply schema changes in one transaction.
docker compose exec -T db psql -X -U supabase_admin -d postgres \
  --set=ON_ERROR_STOP=1 <<'SQL'
BEGIN;

DO $$
BEGIN
    -- Check for the Supabase Auth table.
    IF to_regclass('auth.users') IS NULL THEN
        RAISE EXCEPTION 'Keine Supabase-Datenbank gefunden.';
    END IF;

    -- Reuse the application role on subsequent runs.
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'aze_lokal') THEN
        CREATE ROLE aze_lokal LOGIN NOINHERIT;
    END IF;

    -- Verify ownership before reusing the schema.
    IF EXISTS (
        SELECT 1 FROM pg_namespace
        WHERE nspname = 'arbeitszeiterfassung'
          AND nspowner <> 'aze_lokal'::regrole
    ) THEN
        RAISE EXCEPTION 'Das Anwendungsschema hat bereits einen anderen Eigentuemer.';
    END IF;
END;
$$;

CREATE SCHEMA IF NOT EXISTS arbeitszeiterfassung AUTHORIZATION aze_lokal;

-- Revoke schema access from public and API roles.
REVOKE ALL ON SCHEMA arbeitszeiterfassung
    FROM PUBLIC, anon, authenticated, service_role, authenticator;

COMMIT;
SQL
