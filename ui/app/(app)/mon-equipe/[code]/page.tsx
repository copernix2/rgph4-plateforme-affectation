"use client";

import { use, useState } from "react";
import Link from "next/link";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ArrowLeft } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Checkbox } from "@/components/ui/checkbox";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, Choix, EnTete, Erreur, Statut, Vide, dateHeure } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import { LIBELLES_ILOT, type StatutIlot } from "@/lib/types";

export default function PreZdChef({ params }: { params: Promise<{ code: string }> }) {
  const code = decodeURIComponent(use(params).code);
  const { utilisateur } = useAuth();
  const qc = useQueryClient();
  const pz = useQuery({ queryKey: ["pre-zd", { equipeId: utilisateur?.equipeId }], queryFn: () => api.preZd({ equipeId: utilisateur?.equipeId }) });
  const ilots = useQuery({ queryKey: ["ilots", code], queryFn: () => api.ilots(code) });
  const membres = useQuery({ queryKey: ["utilisateurs", utilisateur?.equipeId], queryFn: () => api.utilisateurs(utilisateur?.equipeId) });
  const p = pz.data?.find((x) => x.code === code);
  // découpage en ZD par commune (07/12/2026) : composé sur la tablette du chef pour toute la commune
  const histo = useQuery({ queryKey: ["decoupages", p?.communeCode], queryFn: () => api.decoupages({ commune: p!.communeCode }), enabled: !!p });
  const agents = (membres.data ?? []).filter((u) => u.role === "AGENT" && u.actif);
  const close = p?.statut === "DECOUPAGE_SOUMIS" || p?.statut === "VALIDEE";

  const [sel, setSel] = useState<Set<number>>(new Set());
  const [agent, setAgent] = useState("");
  const [nouveaux, setNouveaux] = useState("");

  const maj = () => { qc.invalidateQueries({ queryKey: ["ilots", code] }); qc.invalidateQueries({ queryKey: ["pre-zd"] }); qc.invalidateQueries({ queryKey: ["avancement-agents"] }); };
  const affecter = useMutation({
    mutationFn: (agentId: number | null) => api.affecterIlots([...sel], agentId),
    onSuccess: (r, agentId) => { toast.success(agentId ? `${r.length} îlot(s) confié(s)` : `${r.length} îlot(s) repris`); setSel(new Set()); maj(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const statut = useMutation({
    mutationFn: ({ id, s }: { id: number; s: StatutIlot }) => api.statutIlot(id, s),
    onSuccess: maj, onError: (e) => toast.error(messageErreur(e)),
  });
  const creer = useMutation({
    mutationFn: () => api.creerIlots(code, nouveaux.split(/[\s,;]+/).filter(Boolean)),
    onSuccess: (r) => { toast.success(`${r.length} îlot(s) ajouté(s)`); setNouveaux(""); maj(); },
    onError: (e) => toast.error(messageErreur(e)),
  });

  if (ilots.error) return <Erreur erreur={ilots.error} />;
  const liste = ilots.data ?? [];
  const bascule = (id: number) => setSel((s) => { const n = new Set(s); if (n.has(id)) n.delete(id); else n.add(id); return n; });
  return (
    <>
      <Link href="/mon-equipe" className="inline-flex w-fit items-center gap-1 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" />Mon équipe</Link>
      <EnTete titre={`Pré-ZD ${code}`} description={p ? `${p.communeNom} · ${liste.length} îlots · ${p.nbIlotsTermines} terminés` : undefined}
        actions={p && <Statut valeur={p.statut} />} />
      {close && <Alert><AlertDescription>{p?.statut === "VALIDEE" ? "Le découpage est validé : la pré-ZD est close." : "Le découpage est en attente de validation : les affectations sont figées."}</AlertDescription></Alert>}

      <Card><CardHeader><CardTitle className="text-base">Lots d&apos;îlots</CardTitle><CardDescription>Cochez des îlots puis choisissez l&apos;agent qui les cartographie.</CardDescription></CardHeader>
        <CardContent className="space-y-4">
          {!close && (
            <div className="flex flex-wrap items-center gap-2">
              <Choix value={agent} onChange={setAgent} aria-label="Agent"><option value="">Agent…</option>{agents.map((a) => <option key={a.id} value={a.id}>{a.prenom} {a.nom}</option>)}</Choix>
              <Button size="sm" disabled={!sel.size || !agent || affecter.isPending} onClick={() => affecter.mutate(Number(agent))}>Confier {sel.size || ""} îlot(s)</Button>
              <Button size="sm" variant="outline" disabled={!sel.size || affecter.isPending} onClick={() => affecter.mutate(null)}>Reprendre</Button>
            </div>
          )}
          {!ilots.data ? <Chargement /> : liste.length === 0 ? <Vide>Aucun îlot. Ajoutez les îlots identifiés sur le terrain ci-dessous.</Vide> : (
            <div className="overflow-x-auto"><Table>
              <TableHeader><TableRow>
                {!close && <TableHead className="w-8"><Checkbox aria-label="Tout sélectionner" checked={sel.size === liste.length} onCheckedChange={(v) => setSel(v ? new Set(liste.map((i) => i.id)) : new Set())} /></TableHead>}
                <TableHead>Îlot</TableHead><TableHead>Agent</TableHead><TableHead>Confié le</TableHead><TableHead className="text-right">Structures attendues</TableHead><TableHead>Statut</TableHead>
              </TableRow></TableHeader>
              <TableBody>{liste.map((i) => (
                <TableRow key={i.id} data-state={sel.has(i.id) ? "selected" : undefined}>
                  {!close && <TableCell><Checkbox aria-label={`Sélectionner l'îlot ${i.numero}`} checked={sel.has(i.id)} onCheckedChange={() => bascule(i.id)} /></TableCell>}
                  <TableCell className="font-medium">{i.numero}</TableCell><TableCell>{i.agentNom ?? <span className="text-muted-foreground">Non confié</span>}</TableCell>
                  <TableCell>{dateHeure(i.affecteLe)}</TableCell><TableCell className="text-right tabular-nums">{i.structuresAttendues ?? "—"}</TableCell>
                  <TableCell>{close ? <Statut valeur={i.statut} /> : (
                    <Choix value={i.statut} onChange={(v) => statut.mutate({ id: i.id, s: v as StatutIlot })} aria-label={`Statut de l'îlot ${i.numero}`}>
                      {Object.entries(LIBELLES_ILOT).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
                    </Choix>)}</TableCell>
                </TableRow>))}
              </TableBody></Table></div>
          )}
          {!close && (
            <form className="flex flex-wrap items-end gap-2" onSubmit={(e) => { e.preventDefault(); creer.mutate(); }}>
              <div className="space-y-1"><Label htmlFor="nouveaux">Ajouter des îlots</Label>
                <Input id="nouveaux" className="w-64" placeholder="07 08 09" value={nouveaux} onChange={(e) => setNouveaux(e.target.value)} /></div>
              <Button type="submit" variant="outline" size="sm" disabled={!nouveaux.trim() || creer.isPending}>Ajouter</Button>
            </form>
          )}
        </CardContent></Card>

      <Alert><AlertDescription>
        Le découpage en ZD se compose sur la tablette (CARTO2027), pour toute la commune : une ZD peut réunir des îlots de plusieurs pré-ZD.
        Il remonte à la synchronisation et la cellule centrale le valide pour la commune entière.
        {p?.cloture?.cloturee && <> Pré-ZD clôturée{p.cloture.le ? ` le ${dateHeure(p.cloture.le)}` : ""}{p.cloture.par ? ` par ${p.cloture.par}` : ""}.</>}
      </AlertDescription></Alert>

      {histo.data && histo.data.length > 0 && (
        <Card><CardHeader><CardTitle className="text-base">Découpages de la commune {p?.communeNom}</CardTitle></CardHeader><CardContent>
          <Table><TableHeader><TableRow><TableHead>Version</TableHead><TableHead>Soumis le</TableHead><TableHead>Statut</TableHead><TableHead>ZD</TableHead><TableHead>Motif du rejet</TableHead></TableRow></TableHeader>
            <TableBody>{histo.data.map((d) => <TableRow key={d.id}><TableCell>v{d.version}</TableCell><TableCell>{dateHeure(d.soumisLe)}</TableCell>
              <TableCell><Statut valeur={d.statut} /></TableCell><TableCell>{d.zds.length}</TableCell><TableCell className="max-w-md whitespace-normal">{d.motifRejet ?? "—"}</TableCell></TableRow>)}</TableBody></Table>
        </CardContent></Card>
      )}
    </>
  );
}
