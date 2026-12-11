"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { RefreshCw } from "lucide-react";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle, DialogDescription } from "@/components/ui/dialog";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, Choix, EnTete, Erreur, Statut, Vide, dateHeure, nombre } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import type { Decoupage } from "@/lib/types";

export default function PageDecoupages() {
  const { a } = useAuth();
  const decider = a("SUPERVISEUR_NATIONAL", "CONTROLEUR");
  const relire = a("ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL", "CONTROLEUR");
  const qc = useQueryClient();
  const [statut, setStatut] = useState("SOUMIS");
  const q = useQuery({ queryKey: ["decoupages", { statut }], queryFn: () => api.decoupages({ statut: statut || undefined }) });
  const [rejet, setRejet] = useState<Decoupage | null>(null);
  const [motif, setMotif] = useState("");
  const remontee = useMutation({ mutationFn: api.remonteeTablettes,
    onSuccess: (r) => { toast.success(r.cswebActif ? `Tablettes relues : ${r.decoupagesRecus} découpage(s) reçu(s), ${r.clotures} clôture(s)` : "CSWeb n'est pas branché"); maj(); },
    onError: (e) => toast.error(messageErreur(e)) });
  const maj = () => { qc.invalidateQueries({ queryKey: ["decoupages"] }); qc.invalidateQueries({ queryKey: ["synthese"] }); };
  const valider = useMutation({ mutationFn: (id: number) => api.validerDecoupage(id),
    onSuccess: (d) => { toast.success(`Découpage de ${d.communeNom ?? d.communeCode} validé`); maj(); }, onError: (e) => toast.error(messageErreur(e)) });
  const rejeter = useMutation({ mutationFn: () => api.rejeterDecoupage(rejet!.id, motif),
    onSuccess: (d) => { toast.success(`Découpage de ${d.communeNom ?? d.communeCode} renvoyé au chef d'équipe`); setRejet(null); setMotif(""); maj(); }, onError: (e) => toast.error(messageErreur(e)) });
  return (
    <>
      <EnTete titre="Découpages en ZD" description="Le chef d'équipe compose sur la tablette les ZD de toute la commune (une ZD peut réunir des îlots de plusieurs pré-ZD) ; la proposition remonte à la synchronisation (relue toutes les 10 minutes) et la cellule centrale la valide ou la renvoie avec un motif."
        actions={<>{relire && <Button variant="outline" disabled={remontee.isPending} onClick={() => remontee.mutate()}><RefreshCw className="size-4" />{remontee.isPending ? "Lecture…" : "Relire les tablettes"}</Button>}<Choix value={statut} onChange={setStatut} aria-label="Statut"><option value="SOUMIS">En attente</option><option value="VALIDE">Validés</option><option value="REJETE">Rejetés</option><option value="">Tous</option></Choix></>} />
      {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : q.data.length === 0 ? <Vide>Aucun découpage pour ce filtre.</Vide> : q.data.map((d) => (
        <Card key={d.id}>
          <CardHeader><div className="flex flex-wrap items-center justify-between gap-2">
            <div><CardTitle className="text-base">Commune {d.communeNom ?? d.communeCode} ({d.communeCode}) · version {d.version}</CardTitle>
              <CardDescription>Équipe {d.equipeCode} · pré-ZD {d.preZds.join(", ") || "—"} · {d.source === "TABLETTE" ? "envoyé de la tablette" : "saisi sur le web"} par {d.soumisPar} le {dateHeure(d.soumisLe)}{d.decidePar && ` · décidé par ${d.decidePar} le ${dateHeure(d.decideLe)}`}</CardDescription></div>
            <div className="flex items-center gap-2"><Statut valeur={d.statut} />
              {decider && d.statut === "SOUMIS" && <>
                <Button size="sm" disabled={valider.isPending} onClick={() => valider.mutate(d.id)}>Valider</Button>
                <Button size="sm" variant="outline" onClick={() => setRejet(d)}>Rejeter</Button></>}
            </div></div></CardHeader>
          <CardContent className="space-y-2">
            {d.commentaire && <p className="text-sm"><span className="text-muted-foreground">Commentaire du chef : </span>{d.commentaire}</p>}
            {d.motifRejet && <p className="text-sm text-destructive">Motif du rejet : {d.motifRejet}</p>}
            {d.anomalies && <Alert variant="destructive"><AlertDescription>À vérifier avant de valider : {d.anomalies}</AlertDescription></Alert>}
            <Table><TableHeader><TableRow><TableHead>ZD</TableHead><TableHead>Îlots</TableHead><TableHead className="text-right">Ménages</TableHead><TableHead className="text-right">Population</TableHead></TableRow></TableHeader>
              <TableBody>{d.zds.map((z) => <TableRow key={z.numero}><TableCell className="font-medium">{z.numero}</TableCell><TableCell>{z.ilots.join(", ")}</TableCell>
                <TableCell className="text-right tabular-nums">{nombre(z.menages)}</TableCell><TableCell className="text-right tabular-nums">{nombre(z.population)}</TableCell></TableRow>)}</TableBody></Table>
          </CardContent>
        </Card>
      ))}
      <Dialog open={!!rejet} onOpenChange={(o) => !o && setRejet(null)}>
        <DialogContent>
          <DialogHeader><DialogTitle>Rejeter le découpage de {rejet?.communeNom ?? rejet?.communeCode}</DialogTitle>
            <DialogDescription>Le chef d&apos;équipe verra ce motif et pourra soumettre une nouvelle version.</DialogDescription></DialogHeader>
          <div className="space-y-2"><Label htmlFor="motif">Motif</Label><Textarea id="motif" value={motif} onChange={(e) => setMotif(e.target.value)} /></div>
          <DialogFooter><Button variant="outline" onClick={() => setRejet(null)}>Annuler</Button>
            <Button variant="destructive" disabled={!motif.trim() || rejeter.isPending} onClick={() => rejeter.mutate()}>Rejeter le découpage</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}
