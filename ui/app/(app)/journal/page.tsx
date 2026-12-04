"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Card, CardContent } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, EnTete, Erreur, Vide, dateHeure } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";

export default function PageJournal() {
  const [page, setPage] = useState(0);
  const [utilisateur, setUtilisateur] = useState("");
  const [filtre, setFiltre] = useState("");
  const q = useQuery({ queryKey: ["journal", page, filtre], queryFn: () => api.journal(page, filtre || undefined) });
  return (
    <>
      <EnTete titre="Journal" description="Toutes les connexions et actions d'écriture, en ajout seul : aucune entrée ne peut être modifiée ni effacée." />
      <Card><CardContent className="space-y-4">
        <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); setPage(0); setFiltre(utilisateur.trim()); }}>
          <Input className="max-w-xs" placeholder="Identifiant" aria-label="Filtrer par identifiant" value={utilisateur} onChange={(e) => setUtilisateur(e.target.value)} />
          <Button type="submit" variant="outline">Filtrer</Button>
        </form>
        {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : q.data.content.length === 0 ? <Vide>Aucune entrée.</Vide> : (
          <>
            <div className="tableau-cartes overflow-x-auto"><Table>
              <TableHeader><TableRow><TableHead>Date</TableHead><TableHead>Compte</TableHead><TableHead>Action</TableHead><TableHead>Objet</TableHead><TableHead>Détails</TableHead><TableHead>Adresse IP</TableHead></TableRow></TableHeader>
              <TableBody>{q.data.content.map((e) => (
                <TableRow key={e.id}><TableCell data-label="Date" className="whitespace-nowrap">{dateHeure(e.horodatage)}</TableCell><TableCell data-label="Compte">{e.utilisateur ?? "—"}</TableCell>
                  <TableCell data-label="Action" className="font-mono text-xs">{e.action}</TableCell><TableCell data-label="Objet">{e.objetType ? `${e.objetType} ${e.objetId ?? ""}` : "—"}</TableCell>
                  <TableCell data-label="Détails" className="max-w-md truncate font-mono text-xs" title={e.details ? JSON.stringify(e.details) : ""}>{e.details ? JSON.stringify(e.details) : ""}</TableCell>
                  <TableCell data-label="Adresse IP" className="text-xs">{e.ip}</TableCell></TableRow>))}
              </TableBody></Table></div>
            <div className="flex items-center justify-between text-sm">
              <span className="text-muted-foreground">Page {q.data.number + 1} sur {Math.max(1, q.data.totalPages)} · {q.data.totalElements} entrées</span>
              <div className="flex gap-2"><Button size="sm" variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>Précédente</Button>
                <Button size="sm" variant="outline" disabled={page + 1 >= q.data.totalPages} onClick={() => setPage(page + 1)}>Suivante</Button></div>
            </div>
          </>
        )}
      </CardContent></Card>
    </>
  );
}
