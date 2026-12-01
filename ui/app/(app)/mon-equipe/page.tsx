"use client";

import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { ChevronRight } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, EnTete, Erreur, Statut, Vide, dateHeure } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { useAuth } from "@/lib/auth";

export default function MonEquipe() {
  const { utilisateur } = useAuth();
  const id = utilisateur?.equipeId;
  const pz = useQuery({ queryKey: ["pre-zd", { equipeId: id }], queryFn: () => api.preZd({ equipeId: id }), enabled: !!id });
  const agents = useQuery({ queryKey: ["avancement-agents", id], queryFn: () => api.avancementAgents(id!), enabled: !!id });
  if (!id) return <Vide>Votre compte n&apos;est rattaché à aucune équipe. Contactez la cellule centrale.</Vide>;
  return (
    <>
      <EnTete titre={`Mon équipe · ${utilisateur?.equipeCode}`} description="Ouvrez une pré-ZD pour confier ses îlots à vos agents, suivre l'avancement puis soumettre le découpage en ZD." />
      <Card><CardHeader><CardTitle className="text-base">Pré-ZD confiées à l&apos;équipe</CardTitle></CardHeader><CardContent>
        {pz.error ? <Erreur erreur={pz.error} /> : !pz.data ? <Chargement /> : pz.data.length === 0 ? <Vide>Aucune pré-ZD n&apos;est encore affectée à votre équipe.</Vide> : (
          <Table><TableHeader><TableRow><TableHead>Pré-ZD</TableHead><TableHead>Commune</TableHead><TableHead>Statut</TableHead>
            <TableHead className="text-right">Îlots affectés</TableHead><TableHead className="text-right">Terminés</TableHead><TableHead>Carte</TableHead><TableHead /></TableRow></TableHeader>
            <TableBody>{pz.data.map((p) => (
              <TableRow key={p.code}>
                <TableCell className="font-medium">{p.code}</TableCell><TableCell>{p.communeNom}</TableCell><TableCell><Statut valeur={p.statut} /></TableCell>
                <TableCell className="text-right tabular-nums">{p.nbIlotsAffectes} / {p.nbIlots}</TableCell><TableCell className="text-right tabular-nums">{p.nbIlotsTermines}</TableCell>
                <TableCell>{p.versionRaster ? `v${String(p.versionRaster).padStart(2, "0")}` : <span className="text-destructive">Pas encore publiée</span>}</TableCell>
                <TableCell className="text-right"><Link href={`/mon-equipe/${p.code}`} className="inline-flex items-center gap-1 text-sm font-medium text-primary hover:underline underline-offset-4">Ouvrir<ChevronRight className="size-4" /></Link></TableCell>
              </TableRow>))}
            </TableBody></Table>)}
      </CardContent></Card>
      <Card><CardHeader><CardTitle className="text-base">Agents</CardTitle></CardHeader><CardContent>
        {!agents.data ? <Chargement lignes={2} /> : agents.data.length === 0 ? <Vide>Aucun agent dans l&apos;équipe.</Vide> : (
          <Table><TableHeader><TableRow><TableHead>Agent</TableHead><TableHead className="text-right">Îlots</TableHead><TableHead className="text-right">Terminés</TableHead><TableHead>Dernière synchro</TableHead></TableRow></TableHeader>
            <TableBody>{agents.data.map((a) => <TableRow key={a.agentId}><TableCell>{a.nom}</TableCell><TableCell className="text-right tabular-nums">{a.nbIlots}</TableCell>
              <TableCell className="text-right tabular-nums">{a.ilotsTermines}</TableCell><TableCell>{dateHeure(a.derniereSynchro)}</TableCell></TableRow>)}</TableBody></Table>)}
      </CardContent></Card>
    </>
  );
}
