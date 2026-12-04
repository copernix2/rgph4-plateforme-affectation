"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ClipboardList, Pencil, Trash2 } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, Choix, Erreur, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import type { PreZd, Visite, VisiteSaisie } from "@/lib/types";

/** Sprint G10 : fiches de visite de contrôle d'une équipe, dans la fiche équipe. */
export function VisitesEquipe({ equipeId, preZd }: { equipeId: number; preZd: PreZd[] }) {
  const { a, utilisateur } = useAuth();
  const saisit = a("ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL", "CONTROLEUR");
  const admin = a("ADMIN");
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["visites", equipeId], queryFn: () => api.visites(equipeId) });
  const [edition, setEdition] = useState<{ ouvert: boolean; v: Visite | null }>({ ouvert: false, v: null });
  const [aSupprimer, setASupprimer] = useState<Visite | null>(null);
  const suppr = useMutation({
    mutationFn: (v: Visite) => api.supprimerVisite(v.id),
    onSuccess: () => { toast.success("Fiche de visite supprimée"); setASupprimer(null); qc.invalidateQueries({ queryKey: ["visites"] }); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const peutModifier = (v: Visite) => admin || (saisit && v.controleurLogin.toLowerCase() === (utilisateur?.login ?? "").toLowerCase());
  return (
    <Card>
      <CardHeader className="flex flex-row flex-wrap items-start justify-between gap-2">
        <div className="space-y-1.5"><CardTitle className="text-base">Visites de contrôle</CardTitle><CardDescription>Fiches consignées par le contrôleur ou un superviseur après une visite sur le terrain : pré-ZD vue, îlots vérifiés sur la carte, structures recomptées, constats et recommandations.</CardDescription></div>
        {saisit && <Button variant="outline" size="sm" onClick={() => setEdition({ ouvert: true, v: null })}><ClipboardList className="size-4" />Nouvelle visite</Button>}
      </CardHeader>
      <CardContent>
        {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement lignes={2} /> : q.data.length === 0 ? <Vide>Aucune visite consignée pour cette équipe.</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Date</TableHead><TableHead>Contrôleur</TableHead><TableHead>Pré-ZD</TableHead><TableHead>Îlots vérifiés</TableHead><TableHead className="text-right">Structures</TableHead><TableHead>Conformité</TableHead><TableHead>Constats</TableHead><TableHead>Recommandations</TableHead><TableHead /></TableRow></TableHeader>
            <TableBody>{q.data.map((v) => (
              <TableRow key={v.id}>
                <TableCell className="whitespace-nowrap">{v.dateVisite}</TableCell>
                <TableCell>{v.controleurNom ?? v.controleurLogin}</TableCell>
                <TableCell>{v.preZdCode ?? "—"}</TableCell>
                <TableCell>{v.ilotsVerifies.length ? v.ilotsVerifies.join(", ") : "—"}</TableCell>
                <TableCell className="text-right tabular-nums">{v.structuresVerifiees ?? "—"}</TableCell>
                <TableCell>{v.conforme === true ? <Badge variant="secondary">Conforme</Badge> : v.conforme === false ? <Badge variant="destructive">Non conforme</Badge> : "—"}</TableCell>
                <TableCell className="max-w-xs whitespace-pre-wrap text-sm">{v.constats}</TableCell>
                <TableCell className="max-w-xs whitespace-pre-wrap text-sm">{v.recommandations ?? ""}</TableCell>
                <TableCell className="whitespace-nowrap">{peutModifier(v) && <>
                  <Button size="icon" variant="ghost" aria-label="Modifier la fiche" onClick={() => setEdition({ ouvert: true, v })}><Pencil className="size-4" /></Button>
                  <Button size="icon" variant="ghost" aria-label="Supprimer la fiche" onClick={() => setASupprimer(v)}><Trash2 className="size-4" /></Button></>}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>
        )}
      </CardContent>
      {saisit && <DialogueVisite key={edition.v?.id ?? "nouvelle"} ouvert={edition.ouvert} visite={edition.v} equipeId={equipeId} preZd={preZd} onOpenChange={(o) => setEdition({ ouvert: o, v: o ? edition.v : null })} />}
      <Dialog open={!!aSupprimer} onOpenChange={(o) => { if (!o) setASupprimer(null); }}>
        <DialogContent>
          <DialogHeader><DialogTitle>Supprimer la fiche du {aSupprimer?.dateVisite} ?</DialogTitle><DialogDescription>La fiche est effacée ; l&apos;action reste dans le journal.</DialogDescription></DialogHeader>
          <DialogFooter><Button variant="outline" onClick={() => setASupprimer(null)}>Annuler</Button><Button variant="destructive" disabled={suppr.isPending} onClick={() => aSupprimer && suppr.mutate(aSupprimer)}>Supprimer</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </Card>
  );
}

function DialogueVisite({ ouvert, visite, equipeId, preZd, onOpenChange }: { ouvert: boolean; visite: Visite | null; equipeId: number; preZd: PreZd[]; onOpenChange: (o: boolean) => void }) {
  const qc = useQueryClient();
  const aujourdhui = new Date().toISOString().slice(0, 10);
  const [f, setF] = useState<VisiteSaisie>(visite ? { equipeId, preZdCode: visite.preZdCode ?? "", dateVisite: visite.dateVisite, ilotsVerifies: visite.ilotsVerifies, structuresVerifiees: visite.structuresVerifiees ?? null, conforme: visite.conforme ?? null, constats: visite.constats, recommandations: visite.recommandations ?? "" }
    : { equipeId, preZdCode: "", dateVisite: aujourdhui, ilotsVerifies: [], structuresVerifiees: null, conforme: null, constats: "", recommandations: "" });
  const ilots = useQuery({ queryKey: ["ilots", f.preZdCode], queryFn: () => api.ilots(f.preZdCode!), enabled: !!f.preZdCode });
  const m = useMutation({
    mutationFn: () => { const corps = { ...f, preZdCode: f.preZdCode || null, recommandations: f.recommandations || null }; return visite ? api.modifierVisite(visite.id, corps) : api.creerVisite(corps); },
    onSuccess: () => { toast.success(visite ? "Fiche de visite modifiée" : "Fiche de visite enregistrée"); qc.invalidateQueries({ queryKey: ["visites"] }); onOpenChange(false); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const maj = (p: Partial<VisiteSaisie>) => setF((x) => ({ ...x, ...p }));
  const bascule = (n: string) => maj({ ilotsVerifies: f.ilotsVerifies.includes(n) ? f.ilotsVerifies.filter((x) => x !== n) : [...f.ilotsVerifies, n] });
  return (
    <Dialog open={ouvert} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader><DialogTitle>{visite ? "Modifier la fiche de visite" : "Nouvelle fiche de visite"}</DialogTitle><DialogDescription>Ce que vous avez vérifié sur place : la pré-ZD visitée, les îlots contrôlés sur la carte, les structures recomptées, vos constats et recommandations.</DialogDescription></DialogHeader>
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1"><Label htmlFor="vi-date">Date de la visite</Label><Input id="vi-date" type="date" value={f.dateVisite} max={aujourdhui} onChange={(e) => maj({ dateVisite: e.target.value })} /></div>
          <div className="space-y-1"><Label htmlFor="vi-prezd">Pré-ZD visitée</Label><Choix id="vi-prezd" value={f.preZdCode ?? ""} onChange={(v) => maj({ preZdCode: v, ilotsVerifies: [] })} className="w-full"><option value="">—</option>{preZd.map((p) => <option key={p.code} value={p.code}>{p.code} · {p.communeNom}</option>)}</Choix></div>
          {f.preZdCode && <div className="space-y-1 sm:col-span-2"><Label>Îlots vérifiés sur la carte</Label>
            <div className="flex flex-wrap gap-1">{(ilots.data ?? []).map((i) => <Button key={i.id} type="button" size="sm" variant={f.ilotsVerifies.includes(i.numero) ? "default" : "outline"} onClick={() => bascule(i.numero)}>{i.numero}</Button>)}{ilots.data && ilots.data.length === 0 && <span className="text-sm text-muted-foreground">Aucun îlot importé pour cette pré-ZD.</span>}</div></div>}
          <div className="space-y-1"><Label htmlFor="vi-struct">Structures recomptées</Label><Input id="vi-struct" type="number" min={0} value={f.structuresVerifiees ?? ""} onChange={(e) => maj({ structuresVerifiees: e.target.value === "" ? null : Number(e.target.value) })} /></div>
          <div className="space-y-1"><Label htmlFor="vi-conf">Conformité</Label><Choix id="vi-conf" value={f.conforme === null || f.conforme === undefined ? "" : f.conforme ? "oui" : "non"} onChange={(v) => maj({ conforme: v === "" ? null : v === "oui" })} className="w-full"><option value="">Non évaluée</option><option value="oui">Conforme</option><option value="non">Non conforme</option></Choix></div>
          <div className="space-y-1 sm:col-span-2"><Label htmlFor="vi-constats">Constats</Label><textarea id="vi-constats" className="min-h-24 w-full rounded-md border bg-transparent px-3 py-2 text-sm" value={f.constats} onChange={(e) => maj({ constats: e.target.value })} /></div>
          <div className="space-y-1 sm:col-span-2"><Label htmlFor="vi-reco">Recommandations</Label><textarea id="vi-reco" className="min-h-16 w-full rounded-md border bg-transparent px-3 py-2 text-sm" value={f.recommandations ?? ""} onChange={(e) => maj({ recommandations: e.target.value })} /></div>
        </div>
        <DialogFooter><Button variant="outline" onClick={() => onOpenChange(false)}>Annuler</Button><Button disabled={!f.constats.trim() || !f.dateVisite || m.isPending} onClick={() => m.mutate()}>{visite ? "Enregistrer" : "Consigner la visite"}</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
