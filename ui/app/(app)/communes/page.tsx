"use client";

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, Choix, EnTete, Erreur, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";

export default function PageCommunes() {
  const qc = useQueryClient();
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const equipes = useQuery({ queryKey: ["equipes"], queryFn: api.equipes });
  const [filtre, setFiltre] = useState("");
  const [choix, setChoix] = useState<Record<string, string>>({});
  const idParCode = useMemo(() => Object.fromEntries((equipes.data ?? []).map((e) => [e.code, e.id])), [equipes.data]);
  const rafraichir = () => { qc.invalidateQueries({ queryKey: ["communes"] }); qc.invalidateQueries({ queryKey: ["equipes"] }); };
  const affecter = useMutation({
    mutationFn: ({ c, e }: { c: string; e: number }) => api.affecterCommune(c, e),
    onSuccess: (_, v) => { toast.success(`Commune ${v.c} affectée`); setChoix((s) => ({ ...s, [v.c]: "" })); rafraichir(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const retirer = useMutation({
    mutationFn: ({ c, e }: { c: string; e: number }) => api.retirerCommune(c, e),
    onSuccess: (_, v) => { toast.success(`Équipe retirée de la commune ${v.c}`); rafraichir(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const liste = (communes.data ?? []).filter((c) => !filtre || `${c.code} ${c.nom} ${c.districtNom}`.toLowerCase().includes(filtre.toLowerCase()));
  return (
    <>
      <EnTete titre="Affectation des communes" description="Étape 1 : la cellule centrale affecte chaque commune à une ou plusieurs équipes. Une pré-ZD ne peut ensuite être confiée qu'à une équipe de sa commune." />
      <Card><CardContent className="space-y-4">
        <Input placeholder="Code, commune ou district" value={filtre} onChange={(e) => setFiltre(e.target.value)} className="max-w-sm" aria-label="Filtrer les communes" />
        {communes.error ? <Erreur erreur={communes.error} /> : !communes.data ? <Chargement /> : liste.length === 0 ? <Vide>Aucune commune. Importez le référentiel depuis la page Référentiel.</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Code</TableHead><TableHead>Commune</TableHead><TableHead>District</TableHead><TableHead className="text-right">Pré-ZD</TableHead><TableHead>Équipes</TableHead><TableHead>Ajouter une équipe</TableHead></TableRow></TableHeader>
            <TableBody>{liste.map((c) => (
              <TableRow key={c.code}>
                <TableCell className="font-medium">{c.code}</TableCell><TableCell>{c.nom}</TableCell><TableCell>{c.districtNom}</TableCell>
                <TableCell className="text-right tabular-nums">{c.nbPreZd}</TableCell>
                <TableCell><div className="flex flex-wrap gap-1">{c.equipes.length === 0 ? <span className="text-muted-foreground">Aucune</span> : c.equipes.map((eq) => (
                  <Badge key={eq} variant="secondary" className="gap-1">{eq}
                    <button type="button" aria-label={`Retirer ${eq} de ${c.nom}`} className="rounded hover:text-destructive" onClick={() => retirer.mutate({ c: c.code, e: idParCode[eq] })}><X className="size-3" /></button>
                  </Badge>))}</div></TableCell>
                <TableCell><div className="flex gap-2">
                  <Choix value={choix[c.code] ?? ""} onChange={(v) => setChoix((s) => ({ ...s, [c.code]: v }))} aria-label={`Équipe pour ${c.nom}`}>
                    <option value="">Équipe…</option>
                    {equipes.data?.filter((e) => e.actif && !c.equipes.includes(e.code)).map((e) => <option key={e.id} value={e.id}>{e.code}</option>)}
                  </Choix>
                  <Button size="sm" disabled={!choix[c.code] || affecter.isPending} onClick={() => affecter.mutate({ c: c.code, e: Number(choix[c.code]) })}>Affecter</Button>
                </div></TableCell>
              </TableRow>))}
            </TableBody></Table></div>
        )}
      </CardContent></Card>
    </>
  );
}
