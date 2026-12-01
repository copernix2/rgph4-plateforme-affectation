"use client";

import { use } from "react";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, dateHeure, EnTete, Erreur, nombre, Statut, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";

export default function DetailEquipe({ params }: { params: Promise<{ id: string }> }) {
  const id = Number(use(params).id);
  const e = useQuery({ queryKey: ["equipe", id], queryFn: () => api.equipe(id) });
  const agents = useQuery({ queryKey: ["avancement-agents", id], queryFn: () => api.avancementAgents(id) });
  const pz = useQuery({ queryKey: ["pre-zd", { equipeId: id }], queryFn: () => api.preZd({ equipeId: id }) });
  const man = useQuery({ queryKey: ["manifeste", id], queryFn: () => api.manifeste(id) });
  if (e.error) return <Erreur erreur={e.error} />;
  if (!e.data) return <Chargement />;
  return (
    <>
      <EnTete titre={`${e.data.code} · ${e.data.nom}`} description={`Chef : ${e.data.chef ?? "non désigné"} · ${e.data.nbAgents} agents · communes : ${e.data.communes.join(", ") || "aucune"}`} />
      <Card><CardHeader><CardTitle className="text-base">Agents</CardTitle></CardHeader><CardContent>
        {!agents.data ? <Chargement /> : agents.data.length === 0 ? <Vide>Aucun agent dans cette équipe.</Vide> : (
          <Table><TableHeader><TableRow><TableHead>Agent</TableHead><TableHead className="text-right">Îlots</TableHead><TableHead className="text-right">Terminés</TableHead>
            <TableHead className="text-right">Structures</TableHead><TableHead className="text-right">Ménages</TableHead><TableHead className="text-right">Mén./jour</TableHead><TableHead>Dernière synchro</TableHead></TableRow></TableHeader>
            <TableBody>{agents.data.map((a) => (
              <TableRow key={a.agentId}><TableCell>{a.nom} <span className="text-muted-foreground">({a.login})</span></TableCell>
                <TableCell className="text-right tabular-nums">{a.nbIlots}</TableCell><TableCell className="text-right tabular-nums">{a.ilotsTermines}</TableCell>
                <TableCell className="text-right tabular-nums">{nombre(a.structures)}</TableCell><TableCell className="text-right tabular-nums">{nombre(a.menages)}</TableCell>
                <TableCell className="text-right tabular-nums">{a.menagesParJour != null ? a.menagesParJour.toLocaleString("fr-FR") : "—"}</TableCell>
                <TableCell>{dateHeure(a.derniereSynchro)}</TableCell></TableRow>))}
            </TableBody></Table>)}
      </CardContent></Card>
      <Card><CardHeader><CardTitle className="text-base">Pré-ZD de l&apos;équipe</CardTitle></CardHeader><CardContent>
        {!pz.data ? <Chargement /> : pz.data.length === 0 ? <Vide>Aucune pré-ZD affectée.</Vide> : (
          <Table><TableHeader><TableRow><TableHead>Pré-ZD</TableHead><TableHead>Commune</TableHead><TableHead>Statut</TableHead>
            <TableHead className="text-right">Îlots affectés</TableHead><TableHead className="text-right">Terminés</TableHead><TableHead>Raster publié</TableHead></TableRow></TableHeader>
            <TableBody>{pz.data.map((p) => (
              <TableRow key={p.code}><TableCell className="font-medium">{p.code}</TableCell><TableCell>{p.communeNom}</TableCell><TableCell><Statut valeur={p.statut} /></TableCell>
                <TableCell className="text-right tabular-nums">{p.nbIlotsAffectes} / {p.nbIlots}</TableCell><TableCell className="text-right tabular-nums">{p.nbIlotsTermines}</TableCell>
                <TableCell>{p.versionRaster ? `v${String(p.versionRaster).padStart(2, "0")}` : <span className="text-destructive">Aucun</span>}</TableCell></TableRow>))}
            </TableBody></Table>)}
      </CardContent></Card>
      <Card><CardHeader><CardTitle className="text-base">Manifeste de l&apos;équipe</CardTitle>
        <CardDescription>Fichier lu par l&apos;application CSPro du chef d&apos;équipe dans CSWeb (RGPH4/equipes/{e.data.code}/manifest.json).</CardDescription></CardHeader>
        <CardContent>{man.data ? <pre className="max-h-96 overflow-auto rounded-md bg-muted p-3 text-xs">{JSON.stringify(man.data, null, 2)}</pre> : <Chargement lignes={2} />}</CardContent></Card>
    </>
  );
}
