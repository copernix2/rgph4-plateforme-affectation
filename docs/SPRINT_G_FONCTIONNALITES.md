# Sprint G — fonctionnalités manquantes relevées le 4 décembre 2026

Relevé fait à la fin des sprints A à F de la revue ECC (voir `ARCHITECTURE.md` § 11 et le document de revue du 04/12).
Les sprints A à F ont corrigé ce que le code faisait mal ; ce sprint liste ce que la plateforme **ne fait pas encore** et qui
manquera pendant le pilote ou le déploiement national. Rien de cette liste n'est développé : chaque point est à retenir ou
à écarter par l'équipe nationale, puis à planifier.

Légende effort : F = moins d'un jour, M = 1 à 2 jours, G = 3 jours et plus.

## 1. Avant le terrain (pilote)

| # | Fonctionnalité | Constat aujourd'hui | Ce qu'il faut | Effort |
|---|----------------|---------------------|---------------|--------|
| G1 | **Contrôle « prêt pour le terrain » par commune** | La page Communes montre la situation d'affectation ; rien ne dit si l'équipe peut partir. | Un feu vert / orange / rouge par commune : équipe affectée, chef et agents créés dans CSWeb (synchro des comptes réussie), cartes de toutes les pré-ZD publiées **et déposées**, carte de commune déposée, au moins une synchronisation de chaque tablette. Liste des manques cliquable. | F |
| G2 | **Suivi du matériel** | Aucune trace des tablettes, power banks, GPS ou cartes SIM remis aux équipes. | Registre des équipements (type, numéro de série, état), remise et retour par agent ou équipe, pertes et pannes ; numéro de tablette lié au login CSPro pour retrouver un appareil à partir d'une synchro. | M |
| G3 | **Liste des localités par pré-ZD** | La table `fokontany` est importée avec le SIG, mais la pré-ZD ne porte pas la liste des localités attendues sur le terrain (manque relevé par le PIGOR : « absence de listes de localités »). | Import ou saisie des localités par pré-ZD, affichage dans la fiche pré-ZD et dans le manifeste des équipes, pour que l'agent sache ce qu'il doit trouver. | M |
| G4 | **Bascule de phase et purge des données de formation** | La phase (0 formation, 1 terrain) distingue les logins, mais rien ne clôt la formation. | Action « clore la phase 0 » : désactivation des comptes de formation dans CSWeb, archivage de leurs données, remise à zéro des compteurs ; journalisée. | F |

## 2. Pendant le terrain

| # | Fonctionnalité | Constat aujourd'hui | Ce qu'il faut | Effort |
|---|----------------|---------------------|---------------|--------|
| G5 | **Module de signalements (help desk léger)** | Les anomalies automatiques existent (page Contrôles), mais un chef d'équipe ne peut rien signaler lui-même (carte illisible, limite erronée, tablette en panne). | Signalement sur une pré-ZD ou une équipe : catégorie, commentaire, photo facultative ; affectation à un responsable (labo SIG, cellule carto, informatique) ; statut à traiter / en cours / résolu / rejeté ; ancienneté en jours ; compteur par district sur le tableau de bord ; saisie possible depuis la tablette (formulaire CSPro synchronisé) ou depuis le web. | G |
| G6 | **Alertes sortantes** | Les retards (équipe sans synchro depuis 48 h, pré-ZD sans donnée) ne se voient qu'en ouvrant la plateforme. | Règles d'alerte (seuils par profil) et envoi par e-mail ou WhatsApp au superviseur concerné ; résumé quotidien au national ; historique des alertes envoyées. | M |
| G7 | **Suivi des appareils et des versions** | La dernière synchro par login est connue ; ni la version de l'application CSPro installée ni l'appareil ne le sont. | Lire dans l'historique de synchronisation CSWeb l'identifiant d'appareil et la version de l'application ; tableau « tablettes en retard de mise à jour » ; lien avec le registre G2. | F |
| G8 | **Carte choroplèthe par région et district** | La carte de situation descend du pays à la pré-ZD avec des points et des contours ; les régions et districts ne sont pas colorés selon l'avancement. | Coloration des contours COD-AB (déjà chargés, migration V4) selon le pourcentage de pré-ZD avec données reçues ou terminées ; légende ; export PNG pour les réunions. | M |
| G9 | **Rapport de coordination imprimable** | Chaque tableau s'exporte en CSV ; il n'y a pas de synthèse prête à présenter. | Rapport PDF hebdomadaire (synthèse nationale, par région, anomalies ouvertes, signalements, rythme et date de fin projetée), généré à la demande et archivé. | M |
| G10 | **Supervision de terrain par le contrôleur** | Le contrôleur valide les découpages ; ses visites de contrôle ne sont pas tracées. | Fiche de visite (équipe, pré-ZD, date, constats, points vérifiés sur la carte) saisie sur tablette ou web, visible dans la fiche équipe. | M |

## 3. Après le terrain

| # | Fonctionnalité | Constat aujourd'hui | Ce qu'il faut | Effort |
|---|----------------|---------------------|---------------|--------|
| G11 | **Export des ZD validées vers le labo SIG** | Les découpages validés restent dans la base (tables `decoupages`, `zd`) ; rien ne les restitue. | Export GeoJSON / shapefile des ZD validées par commune ou district (numéro de ZD, îlots, ménages, population estimée), et table de correspondance pré-ZD → ZD, pour constituer le dictionnaire final du recensement. | M |
| G12 | **Retour des limites de ZD vers les tablettes** | Une ZD validée ne redescend pas dans CSWeb comme nouvelle limite. | Génération des fichiers `lim_` de chaque ZD validée et dépôt CSWeb (même file d'attente que les paquets), pour la phase de dénombrement. | M |
| G13 | **Export national des structures** | Le CSV de données existe par commune. | Export national ou par région des structures et ménages (CSV et GeoJSON), avec filtre de dates, pour les analyses du BCR. | F |

## 4. Exploitation

| # | Fonctionnalité | Constat aujourd'hui | Ce qu'il faut | Effort |
|---|----------------|---------------------|---------------|--------|
| G14 | **Sauvegarde hors site automatisée** | `DEPLOIEMENT.md` donne la commande `pg_dump` ; rien n'est planifié ni copié hors du serveur (recommandation faite au BCR le 04/12). | Script quotidien : sauvegarde PostgreSQL + volume des fichiers + base CSWeb, chiffrée, copiée vers un second site (VPS de l'autre région ou stockage objet) ; test de restauration documenté ; état de la dernière sauvegarde sur `/api/systeme/etat`. | F |
| G15 | **Réplication et bascule** | Un seul serveur. | PostgreSQL en réplication vers le second site, procédure de bascule testée, DNS commutable (recommandation BCR). | G |
| G16 | **Supervision technique** | Les pannes des sources sont désormais visibles dans l'interface ; aucune alerte technique n'est envoyée. | Sonde externe (uptime) sur `/api/systeme/etat`, alerte à l'informatique quand une source passe en panne, espace disque et certificat surveillés. | F |
| G17 | **Comptes web : mot de passe oublié et politique** | Réinitialisation par l'administrateur seulement ; longueur minimale configurable. | Réinitialisation par lien e-mail (si un serveur SMTP est disponible), expiration des mots de passe initiaux, verrouillage visible dans la page Utilisateurs avec déblocage manuel. | F |

## 5. Ordre proposé

1. G1, G14, G16 (prêt pour le terrain, sauvegarde, sonde) : indispensables avant le pilote, moins de trois jours au total.
2. G5, G6, G7 (signalements, alertes, appareils) : la supervision pendant le terrain.
3. G11, G12 (restitution des ZD) : avant la fin du pilote.
4. G2, G3, G4, G8, G9, G10, G13, G15, G17 : selon les retours du pilote.

## 6. État d'avancement

| Lot | Points | État |
|---|---|---|
| 1 | G1, G14, G16 | Livrés le 04/12/2026 (commit « Sprint G (1/4) ») : feu « prêt pour le terrain », sauvegarde chiffrée hors site + restauration, sonde et alertes techniques. |
| 2 | G5 | Livré le 04/12/2026 : module de signalements (`/api/signalements`, écran Signalements pour tous les profils, photo, synthèse par district). La saisie depuis la tablette (formulaire CSPro synchronisé) reste à faire côté appli CSPro : la plateforme pourra lire un fichier `RGPH4/signalements/<login>.json` déposé par syncfile. |
| 2 | G6 | Livré le 04/12/2026 : alertes métier (retards par district aux superviseurs, résumé quotidien au national, historique consigné, page Alertes envoyées). Envoi WhatsApp : par le webhook vers une passerelle (non fournie). |
| 2 | G7 | Livré le 04/12/2026 : page Appareils (identifiant d'appareil par login, changements, tablettes partagées, version déposée par l'appli vs `APP_VERSION_APPLI`). Le lien avec un registre du matériel attend G2. |
| 3 | G11, G12 | Livrés le 04/12/2026 : à la validation d'un découpage, limite de chaque ZD publiée dans CSWeb (`lim/zd_<pré-ZD>_<ZD>.geojson`, manifeste) ; menu ZD validées avec exports GeoJSON, shapefile (zip) et table de correspondance pré-ZD → ZD → îlots, par commune ou district. |
| 4 | G13 | Livré le 04/12/2026 : menu Export des structures : structures et ménages relevés, national / région / district / commune, filtre de dates de relevé, CSV et GeoJSON (points). |
| 5 | G4 | Livré le 04/12/2026 : bouton « Clore la phase 0 » (admin, menu Équipes) : archive JSON, libération des zones, suppression des comptes de formation (plateforme et CSWeb), journal `PHASE_FORMATION_CLOSE`. |
| 6 | G3 | Livré le 04/12/2026 : localités attendues par pré-ZD (saisie, import CSV avec modèle, proposition depuis les fokontany du SIG), reprises dans le manifeste des tablettes ; colonne Localités du menu Affectation des pré-ZD. |
| 7 | G2 | Livré le 04/12/2026 : menu Matériel : registre des équipements (import CSV avec modèle), remise/retour par agent ou équipe, pannes, pertes, retraits, historique ; identifiant d'appareil relié au menu Appareils. |
| 8 | G10 | Livré le 04/12/2026 : fiches de visite de contrôle dans la fiche équipe (pré-ZD, îlots vérifiés, structures recomptées, conformité, constats, recommandations), saisie web par le contrôleur et les superviseurs. |
| 9 | G17 | Livré le 04/12/2026 : « Mot de passe oublié » par lien e-mail à usage unique (si SMTP configuré, sinon message vers le superviseur), mot de passe initial à changer à la première connexion (expiré après `APP_SECURITE_MDP_INITIAL_JOURS`), badges Verrouillé / Mot de passe initial et bouton Débloquer dans le menu Comptes. |
| 10 | G9 | Livré le 04/12/2026 : menu Rapports : rapport de coordination hebdomadaire PDF (situation d'ensemble, points d'attention, avancement par région et district, équipes sans synchronisation, anomalies, signalements, rythme et fin projetée), généré à la demande sur le périmètre du profil, archivé dans le stockage (`rapports/`) et journalisé. |
| 11 | G8 | Livré le 04/12/2026 : carte de situation colorable en choroplèthe (part des pré-ZD avec données reçues, ou part des îlots terminés, 6 classes) sur les contours COD-AB des régions et districts comme sur les communes et pré-ZD ; légende ; export PNG (carte, titre, légende) pour les réunions. |
| 12 | G15 | Livré le 04/12/2026 : réplication PostgreSQL en flux vers un second site (`docker-compose.primaire.yml` / `docker-compose.secondaire.yml`, copie initiale automatique), rsync des fichiers, `replication.sh etat|fichiers|basculer|retour`, surveillance `REPLICATION_*`, état dans `/api/systeme/etat` ; procédure de bascule et retour documentée (DEPLOIEMENT § 6) et répétée sur deux conteneurs. |
