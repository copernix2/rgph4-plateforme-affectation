"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Download, FilePlus2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, EnTete, Erreur, Vide, dateCourte, dateHeure, telechargerDepuisApi } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import type { Rapport } from "@/lib/types";

/** Rapports de coordination hebdomadaires (sprint G9) : générés à la demande, archivés, téléchargeables en PDF. */
export default function PageRapports() {
  const { utilisateur } = useAuth();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["rapports"], queryFn: () => api.rapports() });
  // Période : la semaine écoulée par défaut, modifiable
  const [[du, au, aujourdHui], setPeriode] = useState(() => { const j = new Date(); const iso = (d: Date) => d.toISOString().slice(0, 10); return [iso(new Date(j.getTime() - 6 * 86400000)), iso(j), iso(j)]; });
  const setDu = (v: string) => setPeriode([v, au, aujourdHui]);
  const setAu = (v: string) => setPeriode([du, v, aujourdHui]);
  const periodeInvalide = !du || !au || du > au || au > aujourdHui;
  const generer = useMutation({
    mutationFn: () => api.genererRapportHebdo(du, au),
    onSuccess: (r) => { toast.success("Rapport généré"); qc.invalidateQueries({ queryKey: ["rapports"] }); telecharger(r); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const telecharger = (r: Rapport) => telechargerDepuisApi(api.urlRapport(r.id), `rapport_hebdo_${r.regionCode ?? "national"}_${r.periodeAu}.pdf`).catch((e) => toast.error(messageErreur(e)));
  const perimetre = utilisateur?.role === "SUPERVISEUR_REGIONAL" ? `votre région (${utilisateur.regionCode})` : "l'ensemble du pays";
  return (
    <>
      <EnTete titre="Rapports de coordination" description={`Rapport prêt à présenter (PDF), sur la semaine écoulée par défaut ou sur la période de votre choix : situation d'ensemble, points d'attention, avancement par région et district, équipes sans synchronisation, anomalies, signalements, rythme et date de fin projetée. Généré sur ${perimetre} et archivé ; chaque génération est journalisée.`}
        actions={<div className="flex flex-wrap items-end gap-2">
          <div className="space-y-1"><Label htmlFor="du" className="text-xs">Du</Label><Input id="du" type="date" className="h-9" value={du} max={au || aujourdHui} onChange={(e) => setDu(e.target.value)} /></div>
          <div className="space-y-1"><Label htmlFor="au" className="text-xs">Au</Label><Input id="au" type="date" className="h-9" value={au} min={du} max={aujourdHui} onChange={(e) => setAu(e.target.value)} /></div>
          <Button onClick={() => generer.mutate()} disabled={generer.isPending || periodeInvalide} title={periodeInvalide ? "Période invalide" : "Par défaut, les 7 derniers jours"}><FilePlus2 className="size-4" />{generer.isPending ? "Génération…" : "Générer le rapport"}</Button>
        </div>} />
      <Card><CardContent>
        {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : q.data.length === 0 ? <Vide>Aucun rapport archivé. Générez le premier avec le bouton ci-dessus.</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Rapport</TableHead><TableHead>Période</TableHead><TableHead>Périmètre</TableHead><TableHead>Généré le</TableHead><TableHead>Par</TableHead><TableHead className="text-right">Taille</TableHead><TableHead /></TableRow></TableHeader>
            <TableBody>{q.data.map((r) => (
              <TableRow key={r.id}>
                <TableCell className="font-medium">{r.titre}</TableCell>
                <TableCell className="whitespace-nowrap">{dateCourte(r.periodeDu)} → {dateCourte(r.periodeAu)}</TableCell>
                <TableCell>{r.regionCode ? `Région ${r.regionCode}` : "National"}</TableCell>
                <TableCell className="whitespace-nowrap">{dateHeure(r.genereLe)}</TableCell>
                <TableCell>{r.generePar ?? "—"}</TableCell>
                <TableCell className="text-right">{Math.round(r.tailleOctets / 1024)} Ko</TableCell>
                <TableCell className="text-right"><Button size="sm" variant="ghost" onClick={() => telecharger(r)}><Download className="size-4" />PDF</Button></TableCell>
              </TableRow>))}
            </TableBody></Table></div>
        )}
      </CardContent></Card>
    </>
  );
}
