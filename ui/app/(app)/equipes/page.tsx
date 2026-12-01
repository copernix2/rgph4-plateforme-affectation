"use client";

import Link from "next/link";
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Card, CardContent } from "@/components/ui/card";
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Badge } from "@/components/ui/badge";
import { Chargement, Choix, EnTete, Erreur, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";

export default function PageEquipes() {
  const { a } = useAuth();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["equipes"], queryFn: api.equipes });
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const [ouvert, setOuvert] = useState(false);
  const [f, setF] = useState({ code: "", nom: "", regionCode: "", districtCode: "" });
  const districts = useQuery({ queryKey: ["districts", f.regionCode], queryFn: () => api.districts(f.regionCode || undefined), enabled: !!f.regionCode });
  const creer = useMutation({
    mutationFn: () => api.creerEquipe({ code: f.code.trim().toUpperCase(), nom: f.nom.trim(), regionCode: f.regionCode || undefined, districtCode: f.districtCode || undefined }),
    onSuccess: (e) => { toast.success(`Équipe ${e.code} créée`); setOuvert(false); setF({ code: "", nom: "", regionCode: "", districtCode: "" }); qc.invalidateQueries({ queryKey: ["equipes"] }); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  return (
    <>
      <EnTete titre="Équipes" description="Chaque équipe a un chef et des agents cartographes. Les communes et les pré-ZD sont affectées à l'équipe."
        actions={a("ADMIN", "SUPERVISEUR_NATIONAL") && <><Button asChild variant="outline"><Link href="/equipes/import">Importer équipes et agents</Link></Button><Button onClick={() => setOuvert(true)}><Plus className="size-4" />Créer une équipe</Button></>} />
      <Card><CardContent>
        {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : q.data.length === 0 ? <Vide>Aucune équipe. Créez la première équipe pour commencer les affectations.</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Code</TableHead><TableHead>Nom</TableHead><TableHead>Région / district</TableHead><TableHead>Chef</TableHead>
              <TableHead className="text-right">Agents</TableHead><TableHead>Communes</TableHead><TableHead className="text-right">Pré-ZD</TableHead><TableHead>État</TableHead></TableRow></TableHeader>
            <TableBody>{q.data.map((e) => (
              <TableRow key={e.id}>
                <TableCell className="font-medium"><Link className="hover:underline underline-offset-4" href={`/equipes/${e.id}`}>{e.code}</Link></TableCell>
                <TableCell>{e.nom}</TableCell><TableCell>{e.districtCode ? `${e.regionCode} / ${e.districtCode}` : e.regionCode ?? "—"}</TableCell>
                <TableCell>{e.chef ?? <span className="text-destructive">Sans chef</span>}</TableCell>
                <TableCell className="text-right tabular-nums">{e.nbAgents}</TableCell>
                <TableCell>{e.communes.join(", ") || "—"}</TableCell>
                <TableCell className="text-right tabular-nums">{e.nbPreZd}</TableCell>
                <TableCell>{e.actif ? <Badge variant="secondary">Active</Badge> : <Badge variant="outline">Désactivée</Badge>}</TableCell>
              </TableRow>))}
            </TableBody>
          </Table></div>
        )}
      </CardContent></Card>
      <Dialog open={ouvert} onOpenChange={setOuvert}>
        <DialogContent>
          <DialogHeader><DialogTitle>Créer une équipe</DialogTitle></DialogHeader>
          <form id="f-equipe" className="space-y-4" onSubmit={(e) => { e.preventDefault(); creer.mutate(); }}>
            <div className="space-y-2"><Label htmlFor="code">Code</Label><Input id="code" value={f.code} onChange={(e) => setF({ ...f, code: e.target.value })} required pattern="[A-Za-z0-9_-]{2,20}" />
              <p className="text-xs text-muted-foreground">Exemple : EQ-01. Lettres, chiffres, tiret ; 2 à 20 caractères.</p></div>
            <div className="space-y-2"><Label htmlFor="nom">Nom</Label><Input id="nom" value={f.nom} onChange={(e) => setF({ ...f, nom: e.target.value })} required /></div>
            <div className="space-y-2"><Label htmlFor="region">Région</Label>
              <Choix id="region" className="w-full" value={f.regionCode} onChange={(v) => setF({ ...f, regionCode: v, districtCode: "" })}>
                <option value="">Choisir…</option>{regions.data?.map((r) => <option key={r.code} value={r.code}>{r.nom}</option>)}
              </Choix></div>
            {f.regionCode && <div className="space-y-2"><Label htmlFor="district">District</Label>
              <Choix id="district" className="w-full" value={f.districtCode} onChange={(v) => setF({ ...f, districtCode: v })}>
                <option value="">Choisir…</option>{districts.data?.map((d) => <option key={d.code} value={d.code}>{d.nom}</option>)}
              </Choix></div>}
          </form>
          <DialogFooter><Button variant="outline" onClick={() => setOuvert(false)}>Annuler</Button>
            <Button type="submit" form="f-equipe" disabled={creer.isPending}>{creer.isPending ? "Création…" : "Créer l'équipe"}</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}
