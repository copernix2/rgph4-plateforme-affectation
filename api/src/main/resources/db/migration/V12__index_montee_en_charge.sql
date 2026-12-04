-- Montée en charge (sprint C, 04/12/2026) : index sur les clés étrangères et les colonnes de filtrage lues à chaque requête
-- (périmètre des profils, reporting, affectations), et clé étrangère des bâtiments vers les îlots.
CREATE INDEX IF NOT EXISTS idx_districts_region            ON districts (region_code);
CREATE INDEX IF NOT EXISTS idx_equipes_region              ON equipes (region_code);
CREATE INDEX IF NOT EXISTS idx_equipes_district            ON equipes (district_code);
CREATE INDEX IF NOT EXISTS idx_utilisateurs_region         ON utilisateurs (region_code);
CREATE INDEX IF NOT EXISTS idx_utilisateurs_district       ON utilisateurs (district_code);
CREATE INDEX IF NOT EXISTS idx_utilisateurs_equipe_role    ON utilisateurs (equipe_id, role);
CREATE INDEX IF NOT EXISTS idx_affectations_equipe         ON affectations_commune (equipe_id);
CREATE INDEX IF NOT EXISTS idx_jetons_utilisateur          ON jetons_rafraichissement (utilisateur_id);
CREATE INDEX IF NOT EXISTS idx_prezd_commune               ON pre_zd (commune_code);
CREATE INDEX IF NOT EXISTS idx_prezd_statut                ON pre_zd (statut);
CREATE INDEX IF NOT EXISTS idx_ilots_statut                ON ilots (pre_zd_code, statut);
CREATE INDEX IF NOT EXISTS idx_paquets_statut_type         ON paquets_cartes (statut, type);
CREATE INDEX IF NOT EXISTS idx_decoupages_statut           ON decoupages (statut, soumis_le);
CREATE INDEX IF NOT EXISTS idx_zd_decoupage                ON zd (decoupage_id);
CREATE INDEX IF NOT EXISTS idx_journal_objet               ON journal (objet_type, objet_id);
-- La clé étrangère bâtiments → îlots n'est pas posée : un dossier SIG peut livrer des bâtis dont l'îlot manque dans la couche ILOT,
-- et l'import doit rester possible (les bâtis orphelins sont signalés dans les avertissements de l'import).
