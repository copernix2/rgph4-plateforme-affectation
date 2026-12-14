"use client";

import { useState } from "react";
import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Chargement, dateHeure, EnTete, Erreur, nombre, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import type { TypeAnomalie } from "@/lib/types";

const ORDRE: TypeAnomalie[] = ["COMMUNE_SANS_CARTE", "PREZD_SANS_CARTE", "TABLETTE_SANS_SYNCHRO", "PREZD_SANS_DONNEES", "ILOT_TERMINE_SANS_STRUCTURE", "MENAGES_INFERIEURS",
  "MENAGES_SUPERIEURS", "STRUCTURES_SANS_GPS", "STRUCTURES_HORS_PREZD", "DOUBLONS", "ZD_HORS_FOURCHETTE", "COMMUNE_NON_AFFECTEE", "LIMITE_TROP_DETAILLEE"];
const GRAVE: TypeAnomalie[] = ["COMMUNE_SANS_CARTE", "PREZD_SANS_CARTE", "TABLETTE_SANS_SYNCHRO", "PREZD_SANS_DONNEES", "ILOT_TERMINE_SANS_STRUCTURE", "ZD_HORS_FOURCHETTE", "LIMITE_TROP_DETAILLEE"];
const UNITE: Partial<Record<TypeAnomalie, string>> = { MENAGES_INFERIEURS: "%", MENAGES_SUPERIEURS: "%", TABLETTE_SANS_SYNCHRO: "j", PREZD_SANS_DONNEES: "j", LIMITE_TROP_DETAILLEE: " sommets" };

/** Contrôles automatiques : listes d'anomalies (inspirées des rapports du PIGOR) et performance des agents. */
export default function PageControles() {
  const an = useQuery({ queryKey: ["anomalies"], queryFn: api.anomalies, refetchInterval: 120_000 });
  const cal = useQuery({ queryKey: ["calendrier"], queryFn: api.calendrier });
  const ag = useQuery({ queryKey: ["agents-performance"], queryFn: api.avancementTousAgents, refetchInterval: 120_000 });
  const [type, setType] = useState("");
  const [filtre, setFiltre] = useState("");
  const parType = (an.data ?? []).reduce<Record<string, { libelle: string; n: number }>>((m, a) => ({ ...m, [a.type]: { libelle: a.libelle, n: (m[a.type]?.n ?? 0) + 1 } }), {});
  const types = ORDRE.filter((t) => parType[t]);
  const liste = (an.data ?? []).filter((a) => (!type || a.type === type) && (!filtre || `${a.communeCode} ${a.communeNom} ${a.preZdCode} ${a.equipeCode} ${a.agent}`.toLowerCase().includes(filtre.toLowerCase())))
    .sort((a, b) => ORDRE.indexOf(a.type) - ORDRE.indexOf(b.type) || (a.communeCode ?? "").localeCompare(b.communeCode ?? "") || (a.preZdCode ?? "").localeCompare(b.preZdCode ?? ""));
  const agents = [...(ag.data ?? [])].sort((a, b) => (b.menagesParJour ?? -1) - (a.menagesParJour ?? -1));
  const seuils = cal.data ? `ZD de ${cal.data.zdMenagesMin} à ${cal.data.zdMenagesMax} ménages · alerte après ${cal.data.joursSansDonnees} jours sans données · ménages listés hors de 50 à 150 % de l'estimation` : "";

  return (
    <>
      <EnTete titre="Contrôles" description={`Anomalies détectées automatiquement à partir des affectations, des cartes publiées, des découpages soumis et des données reçues dans CSWeb. ${seuils}`} />
      {an.error ? <Erreur erreur={an.error} /> : !an.data ? <Chargement lignes={2} /> : (
        <div className="flex flex-wrap gap-2">
          <button type="button" onClick={() => setType("")} className={`rounded-md border px-3 py-1.5 text-sm ${!type ? "border-primary bg-primary/5 font-medium" : ""}`}>Toutes · {an.data.length}</button>
          {types.map((t) => <button key={t} type="button" onClick={() => setType(t)} className={`rounded-md border px-3 py-1.5 text-sm ${type === t ? "border-primary bg-primary/5 font-medium" : ""} ${GRAVE.includes(t) ? "text-orange-800" : ""}`}>{parType[t].libelle} · {parType[t].n}</button>)}
        </div>
      )}
      <Card>
        <CardHeader className="flex flex-row items-start justify-between gap-2"><div><CardTitle className="text-base">Anomalies</CardTitle>
          {cal.data && !cal.data.sourceBreakout && <CardDescription>La base de breakout CSWeb n&apos;est pas branchée : seuls les contrôles sur les cartes, les découpages et les synchronisations sont possibles.</CardDescription>}</div>
          <div className="flex gap-2"><input value={filtre} onChange={(e) => setFiltre(e.target.value)} placeholder="Commune, pré-ZD, équipe, agent" aria-label="Filtrer les anomalies" className="h-8 rounded-md border border-input bg-background px-2 text-sm" />
            <BoutonExport nomFichier="anomalies" disabled={!an.data} colonnes={["Type", "Anomalie", "Commune", "Nom commune", "Pré-ZD", "Équipe", "Agent", "Valeur", "Détail"]}
              lignes={() => liste.map((a) => [a.type, a.libelle, a.communeCode, a.communeNom, a.preZdCode, a.equipeCode, a.agent, a.valeur, a.detail])} /></div></CardHeader>
        <CardContent>
          {!an.data ? null : liste.length === 0 ? <Vide>{an.data.length === 0 ? "Aucune anomalie dans votre périmètre." : "Aucune anomalie pour ce filtre."}</Vide> : (
            <div className="overflow-x-auto"><Table>
              <TableHeader><TableRow><TableHead>Anomalie</TableHead><TableHead>Commune</TableHead><TableHead>Pré-ZD</TableHead><TableHead>Équipe</TableHead><TableHead>Agent</TableHead><TableHead className="text-right">Valeur</TableHead><TableHead>Détail</TableHead></TableRow></TableHeader>
              <TableBody>{liste.map((a, i) => (
                <TableRow key={i}>
                  <TableCell><Badge variant="outline" className={GRAVE.includes(a.type) ? "border-orange-300 text-orange-800" : ""}>{a.libelle}</Badge></TableCell>
                  <TableCell>{a.communeCode ? <Link href={`/communes/${a.communeCode}`} className="underline-offset-4 hover:underline">{a.communeNom}</Link> : "—"}</TableCell>
                  <TableCell className="font-medium">{a.preZdCode ?? "—"}</TableCell><TableCell>{a.equipeCode ?? "—"}</TableCell><TableCell>{a.agent ?? "—"}</TableCell>
                  <TableCell className="text-right tabular-nums">{a.valeur != null ? `${nombre(a.valeur)}${UNITE[a.type] ? ` ${UNITE[a.type]}` : ""}` : "—"}</TableCell>
                  <TableCell className="text-muted-foreground">{a.detail ?? ""}</TableCell>
                </TableRow>))}
              </TableBody></Table></div>)}
        </CardContent>
      </Card>
      <Card>
        <CardHeader className="flex flex-row items-start justify-between gap-2"><div><CardTitle className="text-base">Performance des agents</CardTitle><CardDescription>Ménages par jour depuis le premier lot d&apos;îlots confié à l&apos;agent (données de breakout CSWeb).</CardDescription></div>
          <BoutonExport nomFichier="performance_agents" disabled={!ag.data} colonnes={["Agent", "Login", "Équipe", "Îlots", "Terminés", "Structures", "Ménages", "Jours actifs", "Ménages par jour", "Dernière synchro"]}
            lignes={() => agents.map((a) => [a.nom, a.login, a.equipeCode, a.nbIlots, a.ilotsTermines, a.structures, a.menages, a.joursActifs, a.menagesParJour, a.derniereSynchro ? dateHeure(a.derniereSynchro) : ""])} /></CardHeader>
        <CardContent>
          {ag.error ? <Erreur erreur={ag.error} /> : !ag.data ? <Chargement /> : agents.length === 0 ? <Vide>Aucun agent dans votre périmètre.</Vide> : (
            <div className="overflow-x-auto"><Table>
              <TableHeader><TableRow><TableHead>Agent</TableHead><TableHead>Équipe</TableHead><TableHead className="text-right">Îlots</TableHead><TableHead className="text-right">Terminés</TableHead>
                <TableHead className="text-right">Structures</TableHead><TableHead className="text-right">Ménages</TableHead><TableHead className="text-right">Mén./jour</TableHead><TableHead>Dernière synchro</TableHead></TableRow></TableHeader>
              <TableBody>{agents.map((a) => (
                <TableRow key={a.agentId}>
                  <TableCell>{a.nom} <span className="text-muted-foreground">({a.login})</span></TableCell>
                  <TableCell><Link href={`/equipes/${a.equipeId}`} className="underline-offset-4 hover:underline">{a.equipeCode}</Link></TableCell>
                  <TableCell className="text-right tabular-nums">{a.nbIlots}</TableCell><TableCell className="text-right tabular-nums">{a.ilotsTermines}</TableCell>
                  <TableCell className="text-right tabular-nums">{nombre(a.structures)}</TableCell><TableCell className="text-right tabular-nums">{nombre(a.menages)}</TableCell>
                  <TableCell className="text-right tabular-nums">{a.menagesParJour != null ? a.menagesParJour.toLocaleString("fr-FR") : "—"}</TableCell>
                  <TableCell>{dateHeure(a.derniereSynchro)}</TableCell>
                </TableRow>))}
              </TableBody></Table></div>)}
        </CardContent>
      </Card>
    </>
  );
}
