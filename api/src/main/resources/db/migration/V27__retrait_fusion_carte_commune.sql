-- 09/12/2026 : la plateforme ne fusionne pas les cartes de pré-ZD (c'est la tablette qui affiche ensemble les cartes de pré-ZD) ;
-- le réglage carte_commune_fusion posé par V26 est retiré.
DELETE FROM parametres WHERE cle = 'carte_commune_fusion';
