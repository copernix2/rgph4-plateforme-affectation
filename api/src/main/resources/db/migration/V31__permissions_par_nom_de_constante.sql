-- Correctif de V29 (14/12/2026) : role_permissions stocke le NOM de la constante Permission (EQUIPES_COMPOSER), pas son code
-- (equipes.composer). V29 a écrit les codes : l'API refusait de démarrer (No enum constant). Idempotent.
DELETE FROM role_permissions f WHERE f.permission = 'equipes.composer'
  AND EXISTS (SELECT 1 FROM role_permissions o WHERE o.role_id = f.role_id AND o.permission = 'EQUIPES_COMPOSER');
UPDATE role_permissions SET permission = 'EQUIPES_COMPOSER' WHERE permission = 'equipes.composer';
DELETE FROM role_permissions f WHERE f.permission = 'affectation.communes'
  AND EXISTS (SELECT 1 FROM role_permissions o WHERE o.role_id = f.role_id AND o.permission = 'AFFECTATION_COMMUNES');
UPDATE role_permissions SET permission = 'AFFECTATION_COMMUNES' WHERE permission = 'affectation.communes';
-- Les rôles système qui n'avaient pas encore ces permissions (V29 sans effet) les reçoivent sous le bon nom.
INSERT INTO role_permissions (role_id, permission)
SELECT r.id, p.permission
FROM roles r
CROSS JOIN (VALUES ('EQUIPES_COMPOSER'), ('AFFECTATION_COMMUNES')) AS p(permission)
WHERE r.code IN ('ADMIN', 'SUPERVISEUR_NATIONAL', 'SUPERVISEUR_REGIONAL', 'SUPERVISEUR_DEPARTEMENTAL')
ON CONFLICT DO NOTHING;
