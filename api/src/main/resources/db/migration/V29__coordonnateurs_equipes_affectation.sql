-- Demande d'Oumar du 14/12/2026 : les coordonnateurs (superviseurs national, régional, de district) créent les équipes de leur
-- territoire à partir du vivier et font les affectations des communes et des pré-ZD. Les rôles système déjà semés reçoivent
-- les deux permissions (sur une base neuve, la semence de Permission.java les donne déjà ; cette migration ne fait alors rien).
INSERT INTO role_permissions (role_id, permission)
SELECT r.id, p.permission
FROM roles r
CROSS JOIN (VALUES ('equipes.composer'), ('affectation.communes')) AS p(permission)
WHERE r.code IN ('ADMIN', 'SUPERVISEUR_NATIONAL', 'SUPERVISEUR_REGIONAL', 'SUPERVISEUR_DEPARTEMENTAL')
ON CONFLICT DO NOTHING;
