<#
 Charge dans la plateforme le dossier SIG d'une commune (zip de shapefiles du labo) et ses cartes MBTiles (une par pré-ZD).
 Usage : .\charger-commune.ps1 [-Communes communes_madagascar.csv] -Zip D:\madagascar\SHP_COM_MASINDRAY.zip -Mbtiles D:\madagascar\mbtiles [-Url https://localhost:8443] [-Login national.demo]
 -Communes : liste nationale des communes (CSV region_code;…;commune_nom;milieu;longitude;latitude;nb_fokontany;nb_zd), importée d'abord.
 Le mot de passe est demandé à l'écran, ou lu dans la variable d'environnement RGPH4_MDP. Les fichiers map_<code>.mbtiles
 sont déposés sur la pré-ZD <commune>_<ppp> (ex. map_11614004.mbtiles → 11614_004). Rejouable : chaque nouveau dépôt crée une version du fichier.
#>
param(
  [string]$Communes,
  [string]$Zip,
  [string]$Mbtiles,
  [string]$Url = "https://localhost:8443",
  [string]$Login = "national.demo",
  [int]$ZoneTamponM = 150
)
$ErrorActionPreference = "Stop"
if (-not $Zip -and -not $Mbtiles -and -not $Communes) { throw "Indiquez -Communes (liste des communes), -Zip (dossier SIG) et/ou -Mbtiles (dossier des cartes)" }
$mdp = $env:RGPH4_MDP
if (-not $mdp) { $sec = Read-Host "Mot de passe de $Login" -AsSecureString; $mdp = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)) }
$curl = "curl.exe"
# Corps JSON passé par fichier : Windows PowerShell 5.1 retire les guillemets des arguments donnés à un exécutable natif
$corps = [IO.Path]::GetTempFileName()
[IO.File]::WriteAllText($corps, (@{login=$Login; motDePasse=$mdp} | ConvertTo-Json -Compress), (New-Object Text.UTF8Encoding $false))
try { $jeton = (& $curl -sk "$Url/api/auth/login" -H "Content-Type: application/json" --data-binary "@$corps" | ConvertFrom-Json).jetonAcces }
finally { Remove-Item $corps -ErrorAction SilentlyContinue }
if (-not $jeton) { throw "Connexion refusée pour $Login" }
$h = "Authorization: Bearer $jeton"

if ($Communes) {
  Write-Host "Import de la liste des communes $Communes …"
  $r = & $curl -sk -X POST "$Url/api/referentiel/import/communes" -H $h -F "fichier=@$Communes" | ConvertFrom-Json
  if ($r.message) { throw "Import refusé : $($r.message)" }
  Write-Host ("Créées : {0} régions, {1} districts, {2} communes ; {3} communes positionnées" -f $r.regions, $r.districts, $r.communes, $r.points)
}

if ($Zip) {
  Write-Host "Import du dossier SIG $Zip …"
  $r = & $curl -sk -X POST "$Url/api/referentiel/import/sig-commune" -H $h -F "fichier=@$Zip" | ConvertFrom-Json
  if ($r.message) { throw "Import refusé : $($r.message)" }
  Write-Host ("Commune {0} ({1}) : {2} fokontany, {3} pré-ZD, {4} îlots, {5} bâtis, {6} limites publiées" -f $r.communeNom, $r.commune, $r.fokontany, $r.preZd, $r.ilots, $r.batiments, $r.limitesPubliees)
  $r.avertissements | ForEach-Object { Write-Warning $_ }
}

if ($Mbtiles) {
  Get-ChildItem -Path $Mbtiles -Filter "map_*.mbtiles" | Sort-Object Name | ForEach-Object {
    if ($_.BaseName -notmatch '^map_(\w+?)(\d{3})$') { Write-Warning "Nom ignoré : $($_.Name)"; return }
    $code = "$($Matches[1])_$($Matches[2])"
    $r = & $curl -sk -X POST "$Url/api/paquets/pre-zd/$code" -H $h -F "fichiers=@$($_.FullName)" -F "zoneTamponM=$ZoneTamponM" | ConvertFrom-Json
    if ($r.message) { Write-Warning "$($_.Name) → $code : $($r.message)" } else { Write-Host ("{0} → {1} : {2} (v{3}, {4:N1} Mo)" -f $_.Name, $code, $r[0].cheminCsweb, $r[0].version, ($r[0].tailleOctets/1MB)) }
  }
}
