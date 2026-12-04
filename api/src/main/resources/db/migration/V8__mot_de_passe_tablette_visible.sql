-- Code à 4 chiffres des comptes de tablette (chef d'équipe, agent, contrôleur) gardé en clair (03/12/2026) :
-- les superviseurs doivent pouvoir le relire sur la plateforme pour le redonner à un agent qui l'a perdu.
-- Le hachage de mot_de_passe reste la référence pour la connexion. Les comptes créés avant cette version
-- n'ont pas de code lisible : « Nouveau mot de passe » en attribue un.
ALTER TABLE utilisateurs ADD COLUMN mot_de_passe_tablette varchar(10);
