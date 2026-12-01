"use client";

import { useState } from "react";
import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, Choix, dateHeure, EnTete, Erreur, nombre, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { useAuth } from "@/lib/auth";
import type { AvancementTerritoire } from "@/lib/types";

function Indicateur({ titre, valeur, detail, part }: { titre: string; valeur: string; detail?: string; part?: number }) {
  return (
    <Card className="gap-1 py-4">
      <CardHeader className="px-4"><CardDescription>{titre}</CardDescription><CardTitle className="text-2xl tabular-nums">{valeur}</CardTitle></CardHeader>
      <CardContent className="px-4">
        {part !== undefined && <div className="mb-1 h-1.5 overflow-hidden rounded-full bg-muted"><div className="h-full bg-primary" style={{ width: `${Math.min(100, part)}%` }} /></div>}
        {detail && <div className="text-xs text-muted-foreground">{detail}</div>}
      </CardContent>
    </Card>
  );
}

const Barre = ({ n, d }: { n: number; d: number }) => (
  <div className="flex items-center gap-2"><div className="h-2 w-24 overflow-hidden rounded-full bg-muted"><div className="h-full bg-primary" style={{ width: `${d ? (100 * n) / d : 0}%` }} /></div>
    <span className="text-xs tabular-nums text-muted-foreground">{d ? Math.round((100 * n) / d) : 0} %</span></div>);

export default function TableauDeBord() {
  const { utilisateur } = useAuth();
  const t = useQuery({ queryKey: ["territoires"], queryFn: api.avancementTerritoires, refetchInterval: 120_000 });
  const eq = useQuery({ queryKey: ["avancement-equipes"], queryFn: api.avancementEquipes, refetchInterval: 120_000 });
  const [region, setRegion] = useState("");
  const lignes = (t.data ?? []).filter((l) => !region || l.regionCode === region);
  const regions = (t.data ?? []).filter((l) => !l.districtCode);
  const total = lignes.filter((l) => !l.districtCode).reduce((s, l) => ({
    nbCommunes: s.nbCommunes + l.nbCommunes, communesAffectees: s.communesAffectees + l.communesAffectees, nbPreZd: s.nbPreZd + l.nbPreZd,
    preZdAvecCarte: s.preZdAvecCarte + l.preZdAvecCarte, preZdAvecDonnees: s.preZdAvecDonnees + l.preZdAvecDonnees, nbEquipes: s.nbEquipes + l.nbEquipes,
    nbTablettes: s.nbTablettes + l.nbTablettes, tablettesSansSynchro: (s.tablettesSansSynchro ?? 0) + (l.tablettesSansSynchro ?? 0), preZdValidees: s.preZdValidees + l.preZdValidees,
  }), { nbCommunes: 0, communesAffectees: 0, nbPreZd: 0, preZdAvecCarte: 0, preZdAvecDonnees: 0, nbEquipes: 0, nbTablettes: 0, tablettesSansSynchro: 0, preZdValidees: 0 });
  const synchroConnue = (t.data ?? []).some((l) => l.tablettesSansSynchro != null);
  const titre = utilisateur?.role === "SUPERVISEUR_DEPARTEMENTAL" ? "Tableau de bord du district" : utilisateur?.role === "SUPERVISEUR_REGIONAL" ? "Tableau de bord régional" : "Tableau de bord national";

  return (
    <>
      <EnTete titre={titre} description="Avancement de la cartographie par région, district et équipe. Les chiffres se mettent à jour toutes les deux minutes."
        actions={regions.length > 1 && <Choix value={region} onChange={setRegion} aria-label="Filtrer par région"><option value="">Toutes les régions</option>{regions.map((r) => <option key={r.regionCode} value={r.regionCode}>{r.regionNom}</option>)}</Choix>} />
      {t.error ? <Erreur erreur={t.error} /> : !t.data ? <Chargement lignes={2} /> : (
        <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
          <Indicateur titre="Communes affectées" valeur={`${nombre(total.communesAffectees)} / ${nombre(total.nbCommunes)}`} part={total.nbCommunes ? (100 * total.communesAffectees) / total.nbCommunes : 0} detail={`${nombre(total.nbEquipes)} équipes`} />
          <Indicateur titre="Pré-ZD avec carte publiée" valeur={`${nombre(total.preZdAvecCarte)} / ${nombre(total.nbPreZd)}`} part={total.nbPreZd ? (100 * total.preZdAvecCarte) / total.nbPreZd : 0} />
          <Indicateur titre="Pré-ZD avec données dans CSWeb" valeur={`${nombre(total.preZdAvecDonnees)} / ${nombre(total.nbPreZd)}`} part={total.nbPreZd ? (100 * total.preZdAvecDonnees) / total.nbPreZd : 0} detail={`${nombre(total.preZdValidees)} découpages en ZD validés`} />
          <Indicateur titre="Tablettes sans synchro depuis 48 h" valeur={synchroConnue ? nombre(total.tablettesSansSynchro) : "—"} detail={synchroConnue ? `sur ${nombre(total.nbTablettes)} tablettes` : "historique CSWeb non branché"} />
        </div>
      )}
      <Card>
        <CardHeader><CardTitle className="text-base">Avancement par région et district</CardTitle><CardDescription>Cliquez un district pour voir ses communes.</CardDescription></CardHeader>
        <CardContent>
          {t.error ? null : !t.data ? <Chargement /> : lignes.length === 0 ? <Vide>Aucun territoire dans votre périmètre. Importez le référentiel.</Vide> : (
            <div className="overflow-x-auto"><Table>
              <TableHeader><TableRow><TableHead>Région / district</TableHead><TableHead>Superviseur</TableHead><TableHead className="text-right">Équipes</TableHead>
                <TableHead className="text-right">Communes</TableHead><TableHead className="text-right">Pré-ZD cartes</TableHead><TableHead className="text-right">Pré-ZD données CSWeb</TableHead>
                <TableHead>Avancement</TableHead><TableHead>Alertes</TableHead></TableRow></TableHeader>
              <TableBody>{lignes.map((l) => <LigneTerritoire key={`${l.regionCode}-${l.districtCode ?? ""}`} l={l} />)}</TableBody>
            </Table></div>)}
        </CardContent>
      </Card>
      <Card>
        <CardHeader><CardTitle className="text-base">Avancement par équipe</CardTitle></CardHeader>
        <CardContent>
          {eq.error ? <Erreur erreur={eq.error} /> : !eq.data ? <Chargement /> : eq.data.length === 0 ? <Vide>Aucune équipe dans votre périmètre.</Vide> : (
            <div className="overflow-x-auto"><Table>
              <TableHeader><TableRow><TableHead>Équipe</TableHead><TableHead>Chef</TableHead><TableHead className="text-right">Agents</TableHead>
                <TableHead className="text-right">Pré-ZD</TableHead><TableHead className="text-right">Soumises</TableHead><TableHead className="text-right">Validées</TableHead>
                <TableHead className="text-right">Îlots affectés</TableHead><TableHead className="text-right">Terminés</TableHead>
                <TableHead className="text-right">Structures</TableHead><TableHead className="text-right">Ménages</TableHead><TableHead>Dernière synchro</TableHead></TableRow></TableHeader>
              <TableBody>{eq.data.map((e) => (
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

function LigneTerritoire({ l }: { l: AvancementTerritoire }) {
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
      <TableCell><Barre n={l.preZdAvecDonnees} d={l.nbPreZd} /></TableCell>
      <TableCell><div className="flex flex-wrap gap-1">{alertes.map((a) => <Badge key={a} variant="outline" className="border-orange-300 text-orange-800">{a}</Badge>)}</div></TableCell>
    </TableRow>
  );
}
