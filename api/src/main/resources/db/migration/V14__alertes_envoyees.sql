-- Alertes métier sortantes (sprint G6, 04/12/2026) : historique de chaque alerte émise (retard par district, résumé quotidien,
-- test), avec ses destinataires, les canaux utilisés et le résultat, pour que le central sache ce qui a été envoyé et à qui.
CREATE TABLE alertes_envoyees (
    id            BIGSERIAL PRIMARY KEY,
    type          VARCHAR(30)  NOT NULL,          -- RETARD_DISTRICT, RESUME_QUOTIDIEN, TEST
    cle           VARCHAR(120) NOT NULL,          -- clé d'unicité sur la période de rappel (ex. RETARD:116, RESUME:2026-12-05)
    region_code   VARCHAR(4),
    district_code VARCHAR(10),
    sujet         VARCHAR(300) NOT NULL,
    texte         TEXT         NOT NULL,
    destinataires TEXT,                            -- adresses courriel, séparées par des virgules
    canaux        VARCHAR(100),                    -- canaux ayant accepté l'envoi (courriel, webhook)
    statut        VARCHAR(20)  NOT NULL,           -- ENVOYEE, SANS_CANAL, ECHEC
    erreur        TEXT,
    nb_anomalies  INTEGER      NOT NULL DEFAULT 0,
    envoye_le     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_alertes_cle_date ON alertes_envoyees (cle, envoye_le DESC);
CREATE INDEX idx_alertes_date ON alertes_envoyees (envoye_le DESC);
