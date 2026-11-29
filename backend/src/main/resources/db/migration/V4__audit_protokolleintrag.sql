CREATE TABLE protokolleintrag (
    protokolleintrag_id UUID PRIMARY KEY,
    zeitpunkt TIMESTAMP WITH TIME ZONE NOT NULL,
    benutzer_id UUID NOT NULL REFERENCES benutzer(benutzer_id),
    aktion VARCHAR(255) NOT NULL,
    objekttyp VARCHAR(255) NOT NULL,
    objekt_id VARCHAR(255) NOT NULL,
    altwerte JSONB,
    neuwerte JSONB
);

CREATE FUNCTION audit_aenderung_verhindern() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Protokolleinträge dürfen nicht geändert oder gelöscht werden';
END;
$$;

CREATE TRIGGER protokolleintrag_unveraenderlich
BEFORE UPDATE OR DELETE ON protokolleintrag
FOR EACH ROW EXECUTE FUNCTION audit_aenderung_verhindern();
