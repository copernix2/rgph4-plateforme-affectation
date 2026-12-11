# Déploie la branche suivie (par défaut origin/feat/plateforme-v1) sur le serveur de test :
# push vers le dépôt miroir du VPS (branche « deploiement »), pull dans /opt/rgph4/plateforme, reconstruction
# des conteneurs demandés, puis vérification de la sonde. À lancer depuis la racine du dépôt sur le PC d'Oumar.
#   .\deploy\scripts\deployer-vps.ps1                 # api + ui + nginx
#   .\deploy\scripts\deployer-vps.ps1 -Services api   # API seule (≈ 30 s)
param(
    [string]$Hote = "77.216.183.43",
    [string]$Branche = "feat/plateforme-v1",
    [string]$Services = "api ui nginx",
    [string]$Sonde = "https://affectation.77-216-183-43.sslip.io/api/systeme/sonde"
)
$ErrorActionPreference = "Stop"
$cible = "root@$Hote"
# Le 3e fichier (sous-domaine moto-taxis sur le même Nginx) n'est ajouté que s'il existe sur le VPS (évalué côté serveur)
$compose = "docker compose -f docker-compose.yml -f docker-compose.csweb.yml `$([ -f docker-compose.nginx-rgph.yml ] && echo -f docker-compose.nginx-rgph.yml)"

Write-Host "1/4 fetch + push de origin/$Branche vers $cible (branche deploiement)"
git fetch origin
git push "${cible}:/opt/rgph4/depot.git" "refs/remotes/origin/${Branche}:refs/heads/deploiement"
if ($LASTEXITCODE -ne 0) { throw "push refusé" }

Write-Host "2/4 pull sur le VPS"
ssh $cible "cd /opt/rgph4/plateforme && git pull --ff-only && git log --oneline -1"
if ($LASTEXITCODE -ne 0) { throw "pull en échec" }

Write-Host "3/4 reconstruction : $Services"
ssh $cible "cd /opt/rgph4/plateforme/deploy && $compose up -d --build $Services"
if ($LASTEXITCODE -ne 0) { throw "reconstruction en échec" }

Write-Host "4/4 vérification"
ssh $cible "cd /opt/rgph4/plateforme/deploy && $compose ps && for i in `$(seq 1 30); do s=`$(curl -sk $Sonde); case `$s in *etat*) echo `$s; exit 0;; esac; sleep 5; done; echo 'sonde muette'; exit 1"
