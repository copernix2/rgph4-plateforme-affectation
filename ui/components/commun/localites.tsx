"use client";

import { useState } from "react";
import Link from "next/link";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Download, Plus, Sparkles, Trash2 } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, Choix, Erreur, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { LIBELLES_TYPE_LOCALITE, type Localite, type PreZd, type ResultatImportLocalites, type TypeLocalite } from "@/lib/types";

const TYPES = Object.keys(LIBELLES_TYPE_LOCALITE) as TypeLocalite[];

/** Sprint G3 : liste des localités attendues d'une pré-ZD, en lecture pour tous et en saisie pour le central et le labo. */
export function DialogueLocalites({ preZd, onOpenChange, modifiable }: { preZd: PreZd | null; onOpenChange: (o: boolean) => void; modifiable: boolean }) {
  const code = preZd?.code ?? "";
  const q = useQuery({ queryKey: ["localites", code], queryFn: () => api.localites(code), enabled: !!code });
  return (
    <Sheet open={!!preZd} onOpenChange={onOpenChange}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-2xl">
        <SheetHeader>
          <SheetTitle>Localités attendues · pré-ZD {code}</SheetTitle>
          <SheetDescription>{preZd?.communeNom} · ce que l&apos;agent cartographe doit trouver sur le terrain (villages, hameaux, quartiers). La liste est reprise dans le manifeste de l&apos;équipe sur la tablette.</SheetDescription>
        </SheetHeader>
        <div className="px-4 pb-4">
          {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : modifiable ? <Editeur key={code + q.dataUpdatedAt} code={code} initiales={q.data} onEnregistre={() => onOpenChange(false)} /> : q.data.length === 0 ? <Vide>Aucune localité renseignée pour cette pré-ZD.</Vide> : <Liste localites={q.data} />}
        </div>
      </SheetContent>
    </Sheet>
  );
}

function Liste({ localites }: { localites: Localite[] }) {
  return (
    <Table>
      <TableHeader><TableRow><TableHead>Localité</TableHead><TableHead>Type</TableHead><TableHead className="text-right">Ménages est.</TableHead><TableHead>Position</TableHead></TableRow></TableHeader>
      <TableBody>{localites.map((l) => (
        <TableRow key={l.id ?? l.nom}><TableCell className="font-medium">{l.nom}</TableCell><TableCell>{LIBELLES_TYPE_LOCALITE[l.type]}</TableCell>
          <TableCell className="text-right tabular-nums">{l.menagesEstimes ?? "—"}</TableCell><TableCell className="text-xs text-muted-foreground">{l.latitude != null ? `${l.latitude.toFixed(5)}, ${l.longitude?.toFixed(5)}` : "—"}</TableCell></TableRow>
      ))}</TableBody>
    </Table>
  );
}

function Editeur({ code, initiales, onEnregistre }: { code: string; initiales: Localite[]; onEnregistre: () => void }) {
  const qc = useQueryClient();
  const [lignes, setLignes] = useState<Localite[]>(initiales.map((l) => ({ ...l })));
  const [modifie, setModifie] = useState(false);
  const maj = (i: number, patch: Partial<Localite>) => { setLignes((l) => l.map((x, j) => (j === i ? { ...x, ...patch } : x))); setModifie(true); };
  const proposer = useMutation({
    mutationFn: () => api.propositionLocalites(code),
    onSuccess: (p) => {
      const existants = new Set(lignes.map((l) => l.nom.trim().toLowerCase()));
      const nouvelles = p.filter((x) => !existants.has(x.nom.trim().toLowerCase()));
      if (nouvelles.length === 0) { toast.info(p.length ? "Les fokontany du SIG sont déjà dans la liste." : "Aucun fokontany du SIG ne croise cette pré-ZD (contours manquants ?)."); return; }
      setLignes((l) => [...l, ...nouvelles.map((x) => ({ ...x, source: "SIG" as const }))]); setModifie(true);
      toast.success(`${nouvelles.length} fokontany proposé(s) depuis le SIG : vérifiez puis enregistrez.`);
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const enregistrer = useMutation({
    mutationFn: () => api.enregistrerLocalites(code, lignes.map((l) => ({ nom: l.nom.trim(), type: l.type, menagesEstimes: l.menagesEstimes ?? null, longitude: l.longitude ?? null, latitude: l.latitude ?? null }))),
    onSuccess: (r) => { toast.success(`${r.length} localité(s) enregistrée(s) pour ${code}`); qc.invalidateQueries({ queryKey: ["localites", code] }); qc.invalidateQueries({ queryKey: ["pre-zd"] }); onEnregistre(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const num = (v: string) => (v.trim() === "" ? null : Number(v.replace(",", ".")));
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap gap-2">
        <Button variant="outline" size="sm" onClick={() => { setLignes((l) => [...l, { nom: "", type: "VILLAGE" }]); setModifie(true); }}><Plus className="size-4" />Ajouter une localité</Button>
        <Button variant="outline" size="sm" disabled={proposer.isPending} onClick={() => proposer.mutate()} title="Ajoute les fokontany du dossier SIG dont le contour croise la pré-ZD"><Sparkles className="size-4" />Proposer depuis le SIG</Button>
      </div>
      {lignes.length === 0 ? <Vide>Aucune localité : ajoutez-en ou proposez-les depuis le SIG.</Vide> : (
        <div className="overflow-x-auto"><Table>
          <TableHeader><TableRow><TableHead>Localité</TableHead><TableHead>Type</TableHead><TableHead>Ménages est.</TableHead><TableHead>Longitude</TableHead><TableHead>Latitude</TableHead><TableHead /></TableRow></TableHeader>
          <TableBody>{lignes.map((l, i) => (
            <TableRow key={i}>
              <TableCell><Input value={l.nom} onChange={(e) => maj(i, { nom: e.target.value })} aria-label={`Nom de la localité ${i + 1}`} className="min-w-40" />{l.source === "SIG" && <Badge variant="outline" className="mt-1">SIG</Badge>}</TableCell>
              <TableCell><Choix value={l.type} onChange={(v) => maj(i, { type: v as TypeLocalite })} aria-label="Type">{TYPES.map((t) => <option key={t} value={t}>{LIBELLES_TYPE_LOCALITE[t]}</option>)}</Choix></TableCell>
              <TableCell><Input type="number" min={0} value={l.menagesEstimes ?? ""} onChange={(e) => maj(i, { menagesEstimes: num(e.target.value) })} className="w-24" aria-label="Ménages estimés" /></TableCell>
              <TableCell><Input value={l.longitude ?? ""} onChange={(e) => maj(i, { longitude: num(e.target.value) })} className="w-28" aria-label="Longitude" /></TableCell>
              <TableCell><Input value={l.latitude ?? ""} onChange={(e) => maj(i, { latitude: num(e.target.value) })} className="w-28" aria-label="Latitude" /></TableCell>
              <TableCell><Button size="icon" variant="ghost" aria-label="Retirer" onClick={() => { setLignes((x) => x.filter((_, j) => j !== i)); setModifie(true); }}><Trash2 className="size-4" /></Button></TableCell>
            </TableRow>
          ))}</TableBody>
        </Table></div>
      )}
      <div className="flex justify-end gap-2">
        <Button disabled={!modifie || enregistrer.isPending || lignes.some((l) => !l.nom.trim())} onClick={() => enregistrer.mutate()}>Enregistrer la liste</Button>
      </div>
    </div>
  );
}

/** Import CSV des localités (pre_zd_code;nom;type;menages_estimes;longitude;latitude) avec modèle téléchargeable. */
export function DialogueImportLocalites({ ouvert, onOpenChange }: { ouvert: boolean; onOpenChange: (o: boolean) => void }) {
  const qc = useQueryClient();
  const [f, setF] = useState<File | null>(null);
  const [res, setRes] = useState<ResultatImportLocalites | null>(null);
  const importer = useMutation({
    mutationFn: (fichier: File) => api.importerLocalites(fichier),
    onSuccess: (r) => { setRes(r); qc.invalidateQueries({ queryKey: ["pre-zd"] }); qc.invalidateQueries({ queryKey: ["localites"] }); toast.success(`${r.localites} localité(s) importée(s) pour ${r.preZd} pré-ZD${r.erreurs ? `, ${r.erreurs} ligne(s) en erreur` : ""}`); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  return (
    <Dialog open={ouvert} onOpenChange={(o) => { onOpenChange(o); if (!o) { setF(null); setRes(null); } }}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>Importer des localités</DialogTitle>
          <DialogDescription>CSV avec en-tête pre_zd_code;nom;type;menages_estimes;longitude;latitude (type : VILLAGE, HAMEAU, QUARTIER, AUTRE). Pour chaque pré-ZD présente dans le fichier, la liste est remplacée.</DialogDescription>
        </DialogHeader>
        <div className="flex flex-wrap items-end gap-3">
          <div className="space-y-1"><Label htmlFor="csv-localites">Fichier CSV</Label><Input id="csv-localites" type="file" accept=".csv,.txt" className="w-80 max-w-full" onChange={(e) => setF(e.target.files?.[0] ?? null)} /></div>
          <Button asChild variant="outline" size="sm"><Link href={api.urlModele("localites")} target="_blank"><Download className="size-4" />Modèle CSV</Link></Button>
        </div>
        {res && (
          <div className="max-h-64 overflow-y-auto rounded-md border">
            <Table>
              <TableHeader><TableRow><TableHead>Ligne</TableHead><TableHead>État</TableHead><TableHead>Pré-ZD</TableHead><TableHead>Localité</TableHead><TableHead>Message</TableHead></TableRow></TableHeader>
              <TableBody>{res.lignes.map((l) => <TableRow key={l.ligne} className={l.etat === "ERREUR" ? "bg-red-50" : undefined}><TableCell>{l.ligne}</TableCell><TableCell>{l.etat}</TableCell><TableCell>{l.preZd}</TableCell><TableCell>{l.nom}</TableCell><TableCell className="text-xs">{l.message ?? ""}</TableCell></TableRow>)}</TableBody>
            </Table>
          </div>
        )}
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Fermer</Button>
          <Button disabled={!f || importer.isPending} onClick={() => f && importer.mutate(f)}>Importer</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
