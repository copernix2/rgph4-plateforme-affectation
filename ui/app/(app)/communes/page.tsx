"use client";

import { useState } from "react";
import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, EnTete, Erreur, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";

export default function PageCommunes() {
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const [filtre, setFiltre] = useState("");
  const liste = (communes.data ?? []).filter((c) => !filtre || `${c.code} ${c.nom} ${c.districtNom}`.toLowerCase().includes(filtre.toLowerCase()));
  return (
    <>
      <EnTete titre="Communes" description="Ouvrez une commune pour voir, pré-ZD par pré-ZD, l'équipe, la carte publiée et les données arrivées dans CSWeb." />
      <Card><CardContent className="space-y-4">
        <Input placeholder="Code, commune ou district" value={filtre} onChange={(e) => setFiltre(e.target.value)} className="max-w-sm" aria-label="Filtrer les communes" />
        {communes.error ? <Erreur erreur={communes.error} /> : !communes.data ? <Chargement /> : liste.length === 0 ? <Vide>Aucune commune dans votre périmètre.</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Code</TableHead><TableHead>Commune</TableHead><TableHead>District</TableHead><TableHead>Milieu</TableHead><TableHead className="text-right">Pré-ZD</TableHead><TableHead>Équipes</TableHead></TableRow></TableHeader>
            <TableBody>{liste.map((c) => (
              <TableRow key={c.code}>
                <TableCell className="font-medium"><Link className="text-primary underline-offset-4 hover:underline" href={`/communes/${c.code}`}>{c.code}</Link></TableCell>
                <TableCell><Link className="underline-offset-4 hover:underline" href={`/communes/${c.code}`}>{c.nom}</Link></TableCell>
                <TableCell>{c.districtNom}</TableCell><TableCell>{c.milieu ?? "—"}</TableCell>
                <TableCell className="text-right tabular-nums">{c.nbPreZd}</TableCell>
                <TableCell>{c.equipes.length === 0 ? <Badge variant="outline">non affectée</Badge> : c.equipes.map((e) => <Badge key={e} variant="secondary" className="me-1">{e}</Badge>)}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>)}
      </CardContent></Card>
    </>
  );
}
