"use client";

import { useMemo, useState } from "react";
import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Chargement, Choix, dateCourte, dateHeure, EnTete, Erreur, nombre, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { usePhaseParDefaut } from "@/lib/parametres";
import { useAuth } from "@/lib/auth";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import type { Anomalie, AvancementTerritoire, TypeAnomalie } from "@/lib/types";

/** Problèmes relevés par les contrôles automatiques derrière chaque indicateur (vide = tous les problèmes). */
const PROBLEMES: Record<string, TypeAnomalie[]> = {
  jour: [],
  menages: ["MENAGES_SUPERIEURS", "MENAGES_INFERIEURS", "DOUBLONS"],
  rythme: ["PREZD_SANS_DONNEES", "TABLETTE_SANS_SYNCHRO"],
  terminees: ["ILOT_TERMINE_SANS_STRUCTURE", "MENAGES_INFERIEURS", "ZD_HORS_FOURCHETTE"],
  communes: ["COMMUNE_NON_AFFECTEE", "COMMUNE_SANS_CARTE"],
  carteCommune: ["COMMUNE_SANS_CARTE"],
  cartes: ["PREZD_SANS_CARTE", "LIMITE_TROP_DETAILLEE"],
  donnees: ["PREZD_SANS_DONNEES", "STRUCTURES_SANS_GPS", "STRUCTURES_HORS_PREZD", "DOUBLONS"],
  tablettes: ["TABLETTE_SANS_SYNCHRO"],
};

function Indicateur({ titre, valeur, detail, part, ton, problemes, onClick }: {
  titre: string; valeur: string; detail?: string; part?: number; ton?: string; problemes?: number; onClick?: () => void;
}) {
  return (
    <Card className={`gap-1 py-4 ${onClick ? "cursor-pointer transition-colors hover:border-primary/60 focus-visible:ring-[3px] focus-visible:ring-ring/50 focus-visible:outline-none" : ""}`}
      role={onClick ? "button" : undefined} tabIndex={onClick ? 0 : undefined} onClick={onClick}
      onKeyDown={(e) => { if (onClick && (e.key === "Enter" || e.key === " ")) { e.preventDefault(); onClick(); } }}>
      <CardHeader className="px-4"><CardDescription className="flex items-start justify-between gap-2"><span>{titre}</span>
        {problemes !== undefined && <span className={`shrink-0 rounded-full px-1.5 text-xs font-medium tabular-nums ${problemes ? "bg-orange-100 text-orange-800" : "bg-muted text-muted-foreground"}`}
          title={`${problemes} problème(s) relevé(s)`}>{problemes ? `${problemes} pb` : "0 pb"}</span>}</CardDescription>
        <CardTitle className={`text-2xl tabular-nums ${ton ?? ""}`}>{valeur}</CardTitle></CardHeader>
      <CardContent className="px-4">
        {part !== undefined && <div className="mb-1 h-1.5 overflow-hidden rounded-full bg-muted"><div className="h-full bg-primary" style={{ width: `${Math.min(100, part)}%` }} /></div>}
        {detail && <div className="text-xs text-muted-foreground">{detail}</div>}
      </CardContent>
    </Card>
  );
}

/** Liste des problèmes relevés derrière un indicateur, dans le périmètre et les filtres en cours. */
function ListeProblemes({ titre, liste, onClose }: { titre: string | null; liste: Anomalie[]; onClose: () => void }) {
  return (
    <Sheet open={titre !== null} onOpenChange={(o) => !o && onClose()}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-2xl">
        <SheetHeader><SheetTitle>{titre}</SheetTitle>
          <SheetDescription>{liste.length === 0 ? "Aucun problème relevé pour cet indicateur." : `${liste.length} problème${liste.length > 1 ? "s" : ""} relevé${liste.length > 1 ? "s" : ""} par les contrôles automatiques.`}</SheetDescription></SheetHeader>
        {liste.length > 0 && <div className="space-y-3 px-4 pb-4">
          <div className="flex justify-end"><BoutonExport nomFichier="problemes" colonnes={["Problème", "Commune", "Code commune", "Pré-ZD", "Équipe", "Agent", "Valeur", "Détail"]}
            lignes={() => liste.map((a) => [a.libelle, a.communeNom ?? "", a.communeCode ?? "", a.preZdCode ?? "", a.equipeCode ?? "", a.agent ?? "", a.valeur ?? "", a.detail ?? ""])} /></div>
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Problème</TableHead><TableHead>Où</TableHead><TableHead>Qui</TableHead><TableHead>Détail</TableHead></TableRow></TableHeader>
            <TableBody>{liste.map((a, i) => (
              <TableRow key={`${a.type}-${a.communeCode ?? ""}-${a.preZdCode ?? ""}-${a.agent ?? ""}-${i}`}>
                <TableCell className="text-sm whitespace-normal">{a.libelle}</TableCell>
                <TableCell className="text-sm">{a.communeCode ? <Link href={`/communes/${a.communeCode}`} className="underline-offset-4 hover:underline">{a.communeNom ?? a.communeCode}</Link> : "—"}
                  {a.preZdCode && <div className="text-xs text-muted-foreground">pré-ZD {a.preZdCode}</div>}</TableCell>
                <TableCell className="text-sm">{a.equipeCode ?? "—"}{a.agent && <div className="font-mono text-xs text-muted-foreground">{a.agent}</div>}</TableCell>
                <TableCell className="text-xs whitespace-normal text-muted-foreground">{a.valeur != null ? <span className="font-medium text-foreground">{nombre(a.valeur)} </span> : null}{a.detail}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>
          <Link href="/controles" className="inline-block text-sm font-medium text-primary underline-offset-4 hover:underline">Ouvrir tous les contrôles →</Link>
        </div>}
      </SheetContent>
    </Sheet>
  );
}

const Barre = ({ n, d }: { n: number; d: number }) => (
  <div className="flex items-center gap-2"><div className="h-2 w-24 overflow-hidden rounded-full bg-muted"><div className="h-full bg-primary" style={{ width: `${d ? (100 * n) / d : 0}%` }} /></div>
    <span className="text-xs tabular-nums text-muted-foreground">{d ? Math.round((100 * n) / d) : 0} %</span></div>);

const pct = (n?: number | null, d?: number | null) => (n != null && d ? Math.round((100 * n) / d) : undefined);

export default function TableauDeBord() {
  const { utilisateur } = useAuth();
  const t = useQuery({ queryKey: ["territoires"], queryFn: api.avancementTerritoires, refetchInterval: 120_000 });
  const eq = useQuery({ queryKey: ["avancement-equipes"], queryFn: api.avancementEquipes, refetchInterval: 120_000 });
  const cal = useQuery({ queryKey: ["calendrier"], queryFn: api.calendrier });
  const an = useQuery({ queryKey: ["anomalies"], queryFn: api.anomalies, refetchInterval: 120_000 });
  const [region, setRegion] = useState("");
  const [district, setDistrict] = useState("");
  const phaseDefaut = usePhaseParDefaut();
  const [phaseChoisie, setPhase] = useState<string | null>(null);
  const phase = phaseChoisie ?? phaseDefaut;
  const [ouvert, setOuvert] = useState<{ cle: string; titre: string } | null>(null);
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const regions = (t.data ?? []).filter((l) => !l.districtCode);
  const districts = (t.data ?? []).filter((l) => l.districtCode && (!region || l.regionCode === region));
  const lignes = (t.data ?? []).filter((l) => (!region || l.regionCode === region) && (!district || l.districtCode === district || (!l.districtCode && !district)));
  // Totaux de la sélection : lignes de district si un district est choisi, sinon lignes de région
  const base = district ? lignes.filter((l) => l.districtCode === district) : lignes.filter((l) => !l.districtCode);
  const total = useMemo(() => base.reduce((s, l) => ({
    nbCommunes: s.nbCommunes + l.nbCommunes, communesAffectees: s.communesAffectees + l.communesAffectees, nbPreZd: s.nbPreZd + l.nbPreZd,
    preZdAvecCarte: s.preZdAvecCarte + l.preZdAvecCarte, preZdAvecDonnees: s.preZdAvecDonnees + l.preZdAvecDonnees, nbEquipes: s.nbEquipes + l.nbEquipes,
    nbTablettes: s.nbTablettes + l.nbTablettes, tablettesSansSynchro: s.tablettesSansSynchro + (l.tablettesSansSynchro ?? 0), preZdValidees: s.preZdValidees + l.preZdValidees,
    nbIlots: s.nbIlots + l.nbIlots, ilotsTermines: s.ilotsTermines + l.ilotsTermines, menagesEstimes: s.menagesEstimes + (l.menagesEstimes ?? 0),
    menagesListes: s.menagesListes + (l.menagesListes ?? 0), structuresListees: s.structuresListees + (l.structuresListees ?? 0),
    rythme: s.rythme + (l.rythmeMenagesParJour ?? 0),
  }), { nbCommunes: 0, communesAffectees: 0, nbPreZd: 0, preZdAvecCarte: 0, preZdAvecDonnees: 0, nbEquipes: 0, nbTablettes: 0, tablettesSansSynchro: 0, preZdValidees: 0,
    nbIlots: 0, ilotsTermines: 0, menagesEstimes: 0, menagesListes: 0, structuresListees: 0, rythme: 0 }), [base]);
  const synchroConnue = (t.data ?? []).some((l) => l.tablettesSansSynchro != null);
  const breakout = !!cal.data?.sourceBreakout;
  const rythmeConnu = !!cal.data?.sourceJour && total.rythme > 0;
  const maintenant = cal.dataUpdatedAt; // instant de la dernière lecture du calendrier : stable d'un rendu à l'autre, pas d'appel impur pendant le rendu
  const finProjetee = rythmeConnu && total.menagesEstimes > total.menagesListes ? new Date(maintenant + 86_400_000 * Math.ceil((total.menagesEstimes - total.menagesListes) / total.rythme)) : null;
  const equipes = (eq.data ?? []).filter((e) => (!region || e.regionCode === region) && (!district || e.districtCode === district) && (!phase || String(e.phase) === phase));
  const anomalies = (an.data ?? []).filter((a) => (!region || a.regionCode === region) && (!district || a.districtCode === district));
  const problemes = (cle: string) => { const types = PROBLEMES[cle]; return anomalies.filter((a) => types.length === 0 || types.includes(a.type)); };
  const nbPb = (cle: string) => (an.data ? problemes(cle).length : undefined);
  const ouvrir = (cle: string, titre: string) => () => setOuvert({ cle, titre });
  const decoupees = (communes.data ?? []).filter((c) => c.nbPreZd > 0 && (!region || c.regionCode === region) && (!district || c.districtCode === district));
  const avecCarte = decoupees.filter((c) => c.carteCommune).length;
  const titre = utilisateur?.role === "SUPERVISEUR_DEPARTEMENTAL" ? "Tableau de bord du district" : utilisateur?.role === "SUPERVISEUR_REGIONAL" ? "Tableau de bord régional" : "Tableau de bord national";
  const jour = cal.data?.jourN;
  const jourTexte = cal.data?.dateDebut ? (jour == null ? `Début prévu le ${dateCourte(cal.data.dateDebut)}` : jour > cal.data.dureeJours ? `Jour ${jour} : au-delà des ${cal.data.dureeJours} jours prévus` : `sur ${cal.data.dureeJours} jours · fin prévue le ${dateCourte(cal.data.dateFinPrevue)}`) : "date de début non renseignée (APP_TEST_DEBUT)";

  return (
    <>
      <EnTete titre={titre} description="Avancement de la cartographie par région, district et équipe. Les chiffres se mettent à jour toutes les deux minutes."
        actions={<>
          <Choix value={phase} onChange={setPhase} aria-label="Phase"><option value="1">Équipes terrain</option><option value="0">Équipes formation</option><option value="">Toutes les phases</option></Choix>
          {regions.length > 1 && <Choix value={region} onChange={(v) => { setRegion(v); setDistrict(""); }} aria-label="Filtrer par région"><option value="">Toutes les régions</option>{regions.map((r) => <option key={r.regionCode} value={r.regionCode}>{r.regionNom}</option>)}</Choix>}
          {districts.length > 1 && <Choix value={district} onChange={setDistrict} aria-label="Filtrer par district"><option value="">Tous les districts</option>{districts.map((d) => <option key={d.districtCode} value={d.districtCode!}>{d.districtNom}</option>)}</Choix>}
        </>} />
      {t.error ? <Erreur erreur={t.error} /> : !t.data ? <Chargement lignes={2} /> : (
        <div className="grid grid-cols-2 gap-3 lg:grid-cols-3">
          <Indicateur titre="Jour du test" valeur={jour == null ? "—" : `J${jour}`} detail={jourTexte} part={jour != null && cal.data ? (100 * jour) / cal.data.dureeJours : undefined}
            problemes={nbPb("jour")} onClick={ouvrir("jour", "Tous les problèmes relevés")} />
          <Indicateur titre="Ménages listés / estimés" valeur={breakout ? `${nombre(total.menagesListes)} / ${nombre(total.menagesEstimes)}` : `— / ${nombre(total.menagesEstimes)}`}
            part={breakout ? pct(total.menagesListes, total.menagesEstimes) : undefined}
            detail={breakout ? `${pct(total.menagesListes, total.menagesEstimes) ?? 0} % de couverture · ${nombre(total.structuresListees)} structures` : "base de breakout CSWeb non branchée"}
            problemes={nbPb("menages")} onClick={ouvrir("menages", "Ménages listés / estimés : problèmes relevés")} />
          <Indicateur titre="Rythme et fin projetée" valeur={rythmeConnu ? `${nombre(Math.round(total.rythme))} mén./jour` : "—"}
            detail={rythmeConnu ? (finProjetee ? `fin projetée le ${finProjetee.toLocaleDateString("fr-FR", { dateStyle: "medium" })}` : "estimation atteinte") : breakout ? "vue v_avancement_jour absente" : "moyenne des 3 derniers jours"}
            problemes={nbPb("rythme")} onClick={ouvrir("rythme", "Rythme : pré-ZD et tablettes à la traîne")} />
          <Indicateur titre="Pré-ZD terminées" valeur={`${nombre(total.preZdValidees)} / ${nombre(total.nbPreZd)}`} part={pct(total.preZdValidees, total.nbPreZd)} detail={`${nombre(total.ilotsTermines)} îlots terminés sur ${nombre(total.nbIlots)}`}
            problemes={nbPb("terminees")} onClick={ouvrir("terminees", "Pré-ZD terminées : problèmes relevés")} />
          <Indicateur titre="Communes affectées" valeur={`${nombre(total.communesAffectees)} / ${nombre(total.nbCommunes)}`} part={pct(total.communesAffectees, total.nbCommunes)} detail={`${nombre(total.nbEquipes)} équipes`}
            problemes={nbPb("communes")} onClick={ouvrir("communes", "Communes : non affectées ou sans carte")} />
          <Indicateur titre="Communes avec carte (map_xxxxx)" valeur={communes.data ? `${nombre(avecCarte)} / ${nombre(decoupees.length)}` : "—"} part={pct(avecCarte, decoupees.length)}
            ton={communes.data && avecCarte < decoupees.length ? "text-red-700" : undefined} detail="communes découpées en pré-ZD"
            problemes={nbPb("carteCommune")} onClick={ouvrir("carteCommune", "Communes sans carte map_xxxxx.mbtiles")} />
          <Indicateur titre="Pré-ZD avec carte publiée" valeur={`${nombre(total.preZdAvecCarte)} / ${nombre(total.nbPreZd)}`} part={pct(total.preZdAvecCarte, total.nbPreZd)}
            problemes={nbPb("cartes")} onClick={ouvrir("cartes", "Pré-ZD affectées sans carte")} />
          <Indicateur titre="Pré-ZD avec données dans CSWeb" valeur={`${nombre(total.preZdAvecDonnees)} / ${nombre(total.nbPreZd)}`} part={pct(total.preZdAvecDonnees, total.nbPreZd)}
            problemes={nbPb("donnees")} onClick={ouvrir("donnees", "Données reçues : problèmes relevés")} />
          <Indicateur titre="Tablettes sans synchro depuis 48 h" valeur={synchroConnue ? nombre(total.tablettesSansSynchro) : "—"} ton={synchroConnue && total.tablettesSansSynchro ? "text-orange-700" : undefined}
            detail={synchroConnue ? `sur ${nombre(total.nbTablettes)} tablettes` : "historique CSWeb non branché"}
            problemes={nbPb("tablettes")} onClick={ouvrir("tablettes", "Tablettes sans synchronisation")} />
        </div>
      )}
      <ListeProblemes titre={ouvert?.titre ?? null} liste={ouvert ? problemes(ouvert.cle) : []} onClose={() => setOuvert(null)} />
      {an.data && anomalies.length > 0 && (
        <Card className="border-orange-200 bg-orange-50/40 py-4"><CardContent className="flex flex-wrap items-center gap-2 px-4 text-sm">
          <span className="font-medium">{anomalies.length} anomalie{anomalies.length > 1 ? "s" : ""} détectée{anomalies.length > 1 ? "s" : ""}</span>
          {Object.entries(anomalies.reduce<Record<string, number>>((m, a) => ({ ...m, [a.libelle]: (m[a.libelle] ?? 0) + 1 }), {})).slice(0, 6).map(([l, n]) => <Badge key={l} variant="outline" className="border-orange-300 text-orange-800">{n} · {l}</Badge>)}
          <Link href="/controles" className="ms-auto font-medium text-primary underline-offset-4 hover:underline">Voir les contrôles →</Link>
        </CardContent></Card>
      )}
      <Card>
        <CardHeader className="flex flex-row items-start justify-between gap-2"><div><CardTitle className="text-base">Avancement par région et district</CardTitle><CardDescription>Cliquez un district pour voir ses communes.</CardDescription></div>
          <BoutonExport nomFichier="avancement_territoires" disabled={!t.data} colonnes={["Région", "District", "Superviseur", "Équipes", "Communes", "Communes affectées", "Pré-ZD", "Pré-ZD avec carte", "Pré-ZD avec données", "Pré-ZD validées", "Îlots", "Îlots terminés", "Ménages estimés", "Ménages listés", "Structures", "Rythme (mén./jour)", "Fin projetée", "Tablettes", "Tablettes sans synchro"]}
            lignes={() => lignes.map((l) => [l.regionNom, l.districtNom ?? "", l.superviseur ?? "", l.nbEquipes, l.nbCommunes, l.communesAffectees, l.nbPreZd, l.preZdAvecCarte, l.preZdAvecDonnees, l.preZdValidees, l.nbIlots, l.ilotsTermines, l.menagesEstimes, l.menagesListes, l.structuresListees, l.rythmeMenagesParJour, l.dateFinProjetee, l.nbTablettes, l.tablettesSansSynchro])} /></CardHeader>
        <CardContent>
          {t.error ? null : !t.data ? <Chargement /> : lignes.length === 0 ? <Vide>Aucun territoire dans votre périmètre. Importez le référentiel.</Vide> : (
            <div className="overflow-x-auto"><Table>
              <TableHeader><TableRow><TableHead>Région / district</TableHead><TableHead>Superviseur</TableHead><TableHead className="text-right">Équipes</TableHead>
                <TableHead className="text-right">Communes</TableHead><TableHead className="text-right">Pré-ZD cartes</TableHead><TableHead className="text-right">Pré-ZD données</TableHead>
                <TableHead className="text-right">Ménages listés / estimés</TableHead><TableHead>Avancement</TableHead><TableHead>Alertes</TableHead></TableRow></TableHeader>
              <TableBody>{lignes.map((l) => <LigneTerritoire key={`${l.regionCode}-${l.districtCode ?? ""}`} l={l} breakout={breakout} />)}</TableBody>
            </Table></div>)}
        </CardContent>
      </Card>
      <Card>
        <CardHeader className="flex flex-row items-start justify-between gap-2"><CardTitle className="text-base">Avancement par équipe</CardTitle>
          <BoutonExport nomFichier="avancement_equipes" disabled={!eq.data} colonnes={["Équipe", "Chef", "Agents", "Pré-ZD", "Soumises", "Validées", "Îlots", "Îlots affectés", "Terminés", "Structures", "Ménages", "Dernière synchro"]}
            lignes={() => equipes.map((e) => [e.equipeCode, e.chef ?? "", e.nbAgents, e.nbPreZd, e.preZdSoumises, e.preZdValidees, e.nbIlots, e.ilotsAffectes, e.ilotsTermines, e.structuresCollectees, e.menagesCollectes, e.derniereSynchro ? dateHeure(e.derniereSynchro) : ""])} /></CardHeader>
        <CardContent>
          {eq.error ? <Erreur erreur={eq.error} /> : !eq.data ? <Chargement /> : equipes.length === 0 ? <Vide>Aucune équipe dans votre périmètre.</Vide> : (
            <div className="overflow-x-auto"><Table>
              <TableHeader><TableRow><TableHead>Équipe</TableHead><TableHead>Chef</TableHead><TableHead className="text-right">Agents</TableHead>
                <TableHead className="text-right">Pré-ZD</TableHead><TableHead className="text-right">Soumises</TableHead><TableHead className="text-right">Validées</TableHead>
                <TableHead className="text-right">Îlots affectés</TableHead><TableHead className="text-right">Terminés</TableHead>
                <TableHead className="text-right">Structures</TableHead><TableHead className="text-right">Ménages</TableHead><TableHead>Dernière synchro</TableHead></TableRow></TableHeader>
              <TableBody>{equipes.map((e) => (
                <TableRow key={e.equipeId}>
                  <TableCell className="font-medium"><Link className="underline-offset-4 hover:underline" href={`/equipes/${e.equipeId}`}>{e.equipeCode}</Link></TableCell>
                  <TableCell>{e.chef ?? <span className="text-destructive">Sans chef</span>}</TableCell>
                  <TableCell className="text-right tabular-nums">{e.nbAgents}</TableCell><TableCell className="text-right tabular-nums">{e.nbPreZd}</TableCell>
                  <TableCell className="text-right tabular-nums">{e.preZdSoumises}</TableCell><TableCell className="text-right tabular-nums">{e.preZdValidees}</TableCell>
                  <TableCell className="text-right tabular-nums">{e.ilotsAffectes} / {e.nbIlots}</TableCell><TableCell className="text-right tabular-nums">{e.ilotsTermines}</TableCell>
                  <TableCell className="text-right tabular-nums">{nombre(e.structuresCollectees)}</TableCell><TableCell className="text-right tabular-nums">{nombre(e.menagesCollectes)}</TableCell>
                  <TableCell>{dateHeure(e.derniereSynchro)}</TableCell>
                </TableRow>))}
              </TableBody></Table></div>)}
        </CardContent>
      </Card>
    </>
  );
}

function LigneTerritoire({ l, breakout }: { l: AvancementTerritoire; breakout: boolean }) {
  const district = !!l.districtCode;
  const alertes: string[] = [];
  if (l.tablettesSansSynchro) alertes.push(`${l.tablettesSansSynchro} tablette${l.tablettesSansSynchro > 1 ? "s" : ""} sans synchro`);
  if (l.preZdAffectees > l.preZdAvecCarte) alertes.push(`${l.preZdAffectees - l.preZdAvecCarte} pré-ZD affectées sans carte`);
  if (l.nbCommunes > l.communesAffectees) alertes.push(`${l.nbCommunes - l.communesAffectees} commune${l.nbCommunes - l.communesAffectees > 1 ? "s" : ""} non affectée${l.nbCommunes - l.communesAffectees > 1 ? "s" : ""}`);
  return (
    <TableRow className={district ? undefined : "bg-muted/40"}>
      <TableCell className={district ? "ps-8" : "font-semibold"}>{district ? <Link href={`/communes?district=${l.districtCode}`} className="underline-offset-4 hover:underline">{l.districtNom}</Link> : l.regionNom}</TableCell>
      <TableCell>{l.superviseur ?? <span className="text-muted-foreground">—</span>}</TableCell>
      <TableCell className="text-right tabular-nums">{l.nbEquipes}</TableCell>
      <TableCell className="text-right tabular-nums">{l.communesAffectees} / {l.nbCommunes}</TableCell>
      <TableCell className="text-right tabular-nums">{l.preZdAvecCarte} / {l.nbPreZd}</TableCell>
      <TableCell className="text-right tabular-nums">{l.preZdAvecDonnees} / {l.nbPreZd}</TableCell>
      <TableCell className="text-right tabular-nums">{breakout ? nombre(l.menagesListes) : "—"} / {nombre(l.menagesEstimes)}{l.rythmeMenagesParJour ? <span className="block text-xs text-muted-foreground">{nombre(Math.round(l.rythmeMenagesParJour))}/jour{l.dateFinProjetee ? ` · fin ${dateCourte(l.dateFinProjetee)}` : ""}</span> : null}</TableCell>
      <TableCell><Barre n={breakout ? (l.menagesListes ?? 0) : l.preZdAvecDonnees} d={breakout ? (l.menagesEstimes ?? 0) : l.nbPreZd} /></TableCell>
      <TableCell><div className="flex flex-wrap gap-1">{alertes.map((a) => <Badge key={a} variant="outline" className="border-orange-300 text-orange-800">{a}</Badge>)}</div></TableCell>
    </TableRow>
  );
}
