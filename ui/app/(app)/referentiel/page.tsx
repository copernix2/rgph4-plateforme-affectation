"use client";

import { useState } from "react";
import Link from "next/link";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { BoutonModele, EnTete } from "@/components/commun/commun";
import { AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle } from "@/components/ui/alert-dialog";
import type { IlotEntame } from "@/lib/types";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";

const IMPORTS = [
  { type: "communes", titre: "Communes", format: "region_code;region_nom;district_code;district_nom;commune_code;commune_nom;milieu[;longitude;latitude;nb_fokontany;nb_zd]", accept: ".csv" },
  { type: "pre-zd", titre: "Pré-ZD", format: "pre_zd_code;population_estimee;menages_estimes   (code COMMUNE_PPP, ex. 1101_007)", accept: ".csv" },
  { type: "ilots", titre: "Îlots", format: "pre_zd_code;ilot_numero;structures_attendues", accept: ".csv" },
  { type: "geometries-communes", titre: "Limites des communes", format: "GeoJSON WGS84, propriété « code » sur chaque entité", accept: ".geojson,.json" },
  { type: "geometries-prezd", titre: "Limites des pré-ZD", format: "GeoJSON WGS84, propriété « code » sur chaque entité", accept: ".geojson,.json" },
];

function Import({ type, titre, format, accept }: (typeof IMPORTS)[number]) {
  const qc = useQueryClient();
  const [f, setF] = useState<File | null>(null);
  const m = useMutation({
    mutationFn: () => api.importer(type, f!),
    onSuccess: (r) => { toast.success(`${titre} : ${Object.entries(r).map(([k, v]) => `${v} ${k}`).join(", ")}`); qc.invalidateQueries(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  return (
    <Card>
      <CardHeader><CardTitle className="text-base">{titre}</CardTitle><CardDescription className="font-mono text-xs">{format}</CardDescription></CardHeader>
      <CardContent className="flex flex-wrap items-center gap-2">
        <Input type="file" accept={accept} className="w-80" aria-label={`Fichier ${titre}`} onChange={(e) => setF(e.target.files?.[0] ?? null)} />
        <Button disabled={!f || m.isPending} onClick={() => m.mutate()}>{m.isPending ? "Import…" : `Importer ${titre.toLowerCase()}`}</Button>
        <BoutonModele type={type} />
      </CardContent>
    </Card>
  );
}

/** Barre de progression de l'envoi, puis « traitement » tant que le serveur lit les shapefiles. */
function Progression({ pct }: { pct: number }) {
  const traitement = pct >= 100;
  return (
    <div className="w-full space-y-1" role="progressbar" aria-valuemin={0} aria-valuemax={100} aria-valuenow={pct} aria-label="Progression de l'import">
      <div className="h-2 w-full overflow-hidden rounded bg-muted"><div className={`h-2 rounded bg-primary transition-all ${traitement ? "animate-pulse" : ""}`} style={{ width: `${pct}%` }} /></div>
      <div className="text-xs text-muted-foreground">{traitement ? "Fichier reçu (100 %) · traitement en cours : lecture des shapefiles, contours, bâtis…" : `Envoi du fichier : ${pct} %`}</div>
    </div>
  );
}

function ImportSig() {
  const qc = useQueryClient();
  const [f, setF] = useState<File | null>(null);
  const [pct, setPct] = useState(0);
  const [entames, setEntames] = useState<IlotEntame[] | null>(null);
  const m = useMutation({
    mutationFn: (confirmer: boolean) => { setPct(0); return api.importerSig(f!, setPct, confirmer); },
    onSuccess: (r) => {
      if (!r.applique) { setEntames(r.ilotsEntames); return; } // rien n'est écrit tant que l'utilisateur n'a pas confirmé
      setEntames(null);
      toast.success(`Commune ${r.communeNom} (${r.commune}) : ${r.fokontany} fokontany, ${r.preZd} pré-ZD, ${r.ilots} îlots, ${r.batiments} bâtis, ${r.limitesPubliees} limites en base (envoyées dans les cas à l'affectation)`);
      r.avertissements.slice(0, 5).forEach((a) => toast.warning(a));
      qc.invalidateQueries();
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  return (
    <Card className="border-primary/40 lg:col-span-2">
      <CardHeader>
        <CardTitle className="text-base">Dossier SIG d&apos;une commune (zip de shapefiles)</CardTitle>
        <CardDescription>Le dossier complet du labo en un seul import : lim_com, lim_fkt, lim_pzd (ou lim_zdp), lim_ilot et bati_com (.shp + .dbf, WGS84). Crée la commune, ses fokontany, pré-ZD et îlots avec leurs contours et charge les bâtis comme données test des concessions. Rien n&apos;est publié dans CSWeb à l&apos;import : les limites partent dans les cas REF_PREZD et ILOT à l&apos;affectation. Une mise à jour ne touche jamais aux statuts de collecte ; si des îlots déjà entamés changent de limite, l&apos;import demande confirmation.</CardDescription>
      </CardHeader>
      <CardContent className="flex flex-wrap items-center gap-2">
        <Input type="file" accept=".zip" className="w-80" aria-label="Fichier dossier SIG" onChange={(e) => setF(e.target.files?.[0] ?? null)} />
        <Button disabled={!f || m.isPending} onClick={() => m.mutate(false)}>{m.isPending ? (pct >= 100 ? "Traitement en cours…" : `Envoi ${pct} %`) : "Importer le dossier SIG"}</Button>
        <BoutonModele type="sig-commune" />
        {m.isPending && <Progression pct={pct} />}
      </CardContent>
      <AlertDialog open={!!entames} onOpenChange={(o) => { if (!o) setEntames(null); }}>
        <AlertDialogContent className="max-w-2xl">
          <AlertDialogHeader>
            <AlertDialogTitle>{entames?.length} îlot(s) déjà entamé(s) changeraient de limite</AlertDialogTitle>
            <AlertDialogDescription>
              La collecte a commencé dans ces îlots. Si vous confirmez, seule leur limite est remplacée : leur statut de collecte, l&apos;agent et ce que
              la tablette a saisi sont conservés. Un îlot déjà validé ou redessiné sur la tablette garde la limite de la tablette.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <div className="max-h-64 overflow-auto rounded border text-sm">
            <table className="w-full">
              <thead className="bg-muted text-left text-xs"><tr><th className="p-2">Pré-ZD</th><th className="p-2">Îlot</th><th className="p-2">Équipe</th><th className="p-2">Statut</th></tr></thead>
              <tbody>{entames?.map((x) => (
                <tr key={`${x.preZd}-${x.ilot}`} className="border-t"><td className="p-2 font-mono">{x.preZd}</td><td className="p-2 font-mono">{x.ilot}</td><td className="p-2">{x.equipe ?? "—"}</td>
                  <td className="p-2">{x.reprisParTablette ? "repris par la tablette (limite gardée)" : x.statut === "TERMINE" ? "terminé" : x.statut === "EN_COURS" ? "en cours" : x.statut}</td></tr>
              ))}</tbody>
            </table>
          </div>
          <AlertDialogFooter>
            <AlertDialogCancel>Annuler l&apos;import</AlertDialogCancel>
            <AlertDialogAction onClick={() => m.mutate(true)}>Importer quand même</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </Card>
  );
}

export default function PageReferentiel() {
  return (
    <>
      <EnTete titre="Référentiel géographique" description="Fichiers produits par le labo SIG. Le plus simple : le dossier SIG d'une commune en zip. Sinon, importez dans l'ordre : communes, pré-ZD, îlots, puis les limites. Un import peut être rejoué : les lignes existantes sont mises à jour. Chaque import a son modèle à télécharger."
        actions={<Button asChild variant="outline"><Link href="/equipes/import">Import des équipes, chefs et agents →</Link></Button>} />
      <div className="grid gap-4 lg:grid-cols-2"><ImportSig />{IMPORTS.map((i) => <Import key={i.type} {...i} />)}</div>
    </>
  );
}
