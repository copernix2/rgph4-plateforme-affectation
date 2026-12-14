"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, EnTete, Erreur, Vide, dateHeure } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import type { AlerteEnvoyee } from "@/lib/types";

const TYPE: Record<AlerteEnvoyee["type"], string> = { RETARD_DISTRICT: "Retard de district", RESUME_QUOTIDIEN: "Résumé quotidien", TEST: "Test" };
const STATUT: Record<AlerteEnvoyee["statut"], { l: string; v: "default" | "secondary" | "outline" | "destructive" }> = {
  ENVOYEE: { l: "Envoyée", v: "default" }, SANS_CANAL: { l: "Consignée (aucun canal)", v: "outline" }, ECHEC: { l: "Échec", v: "destructive" },
};
const LIBELLES_TYPES: Record<string, string> = {
  TABLETTE_SANS_SYNCHRO: "tablette sans synchro (48 h)", PREZD_SANS_DONNEES: "pré-ZD sans donnée", PREZD_SANS_CARTE: "pré-ZD sans carte", LIMITE_TROP_DETAILLEE: "limite de plus de 2 000 sommets", COMMUNE_SANS_CARTE: "commune sans carte map_",
  COMMUNE_NON_AFFECTEE: "commune sans équipe", ILOT_TERMINE_SANS_STRUCTURE: "îlot terminé sans structure", MENAGES_SUPERIEURS: "ménages très au-dessus", MENAGES_INFERIEURS: "ménages sous la moitié",
  STRUCTURES_SANS_GPS: "structures sans GPS", STRUCTURES_HORS_PREZD: "structures hors pré-ZD", DOUBLONS: "doublons",
};

export default function PageAlertes() {
  const { peut } = useAuth();
  const admin = peut("alertes.configurer");
  const qc = useQueryClient();
  const regles = useQuery({ queryKey: ["alertes-regles"], queryFn: api.reglesAlertes });
  const alertes = useQuery({ queryKey: ["alertes"], queryFn: api.alertes, refetchInterval: 60_000 });
  const [ouverte, setOuverte] = useState<AlerteEnvoyee | null>(null);
  const maj = () => qc.invalidateQueries({ queryKey: ["alertes"] });
  const verifier = useMutation({ mutationFn: api.verifierAlertes, onSuccess: (b) => { toast.success(`${b.alertes.length} alerte(s) : ${b.envoyees} envoyée(s), ${b.sansCanal} consignée(s) sans canal, ${b.echecs} échec(s)`); maj(); }, onError: (e) => toast.error(messageErreur(e)) });
  const tester = useMutation({ mutationFn: api.testerAlertes, onSuccess: (b) => { toast.success(b.envoyees ? `Message de test envoyé par ${b.alertes[0]?.canaux}` : "Aucun canal configuré : le test est seulement consigné"); maj(); }, onError: (e) => toast.error(messageErreur(e)) });
  const r = regles.data;
  return (
    <>
      <EnTete titre="Alertes envoyées" description="Les retards (tablettes sans synchro, pré-ZD sans donnée, cartes absentes) partent aux superviseurs du district et de la région, et un résumé quotidien au national. Tout envoi est consigné ici."
        actions={<>
          <Button variant="outline" disabled={verifier.isPending} onClick={() => verifier.mutate()}>Vérifier maintenant</Button>
          {admin && <Button variant="outline" disabled={tester.isPending} onClick={() => tester.mutate()}>Envoyer un test</Button>}
        </>} />
      {regles.error ? <Erreur erreur={regles.error} /> : r && (
        <Card className="py-4"><CardHeader className="px-4 pb-2"><CardTitle className="text-base">Règles en vigueur</CardTitle>
          <CardDescription>Réglées par les variables APP_ALERTES_* du fichier .env (voir docs/DEPLOIEMENT.md).</CardDescription></CardHeader>
          <CardContent className="grid gap-2 px-4 text-sm sm:grid-cols-2">
            <div><span className="text-muted-foreground">Retard de district : </span>{r.types.length ? r.types.map((t) => LIBELLES_TYPES[t] ?? t).join(", ") : "aucun type configuré"} ; relance au plus une fois par {r.rappelHeures} h.</div>
            <div><span className="text-muted-foreground">Résumé quotidien au national : </span>{r.resumeHeure < 0 ? "désactivé" : `tous les jours à ${r.resumeHeure} h (${r.fuseau})`}.</div>
            <div><span className="text-muted-foreground">Canaux actifs : </span>{r.canauxActifs.length ? r.canauxActifs.join(", ") : <span className="text-orange-700">aucun (ni SMTP ni webhook) : les alertes sont seulement consignées</span>}.</div>
            <div><span className="text-muted-foreground">Destinataires nationaux : </span>{r.destinatairesNationaux.length ? r.destinatairesNationaux.join(", ") : "—"} + comptes nationaux avec courriel.</div>
            <div className="sm:col-span-2"><span className="text-muted-foreground">Superviseurs joignables : </span>{r.superviseursAvecCourriel} avec courriel{r.superviseursSansCourriel > 0 && <span className="text-orange-700">, {r.superviseursSansCourriel} sans courriel (à compléter dans Comptes et profils)</span>}.</div>
          </CardContent></Card>)}
      <Card><CardContent>
        {alertes.error ? <Erreur erreur={alertes.error} /> : !alertes.data ? <Chargement /> : alertes.data.length === 0 ? <Vide>Aucune alerte émise pour l&apos;instant. La vérification tourne toutes les heures ; « Vérifier maintenant » l&apos;applique tout de suite.</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Date</TableHead><TableHead>Type</TableHead><TableHead>District</TableHead><TableHead>Sujet</TableHead><TableHead className="text-right">Points</TableHead><TableHead>Destinataires</TableHead><TableHead>Canaux</TableHead><TableHead>Statut</TableHead></TableRow></TableHeader>
            <TableBody>{alertes.data.map((x) => (
              <TableRow key={x.id} className="cursor-pointer" tabIndex={0} role="button" aria-label={`Ouvrir l'alerte ${x.id}`} onClick={() => setOuverte(x)} onKeyDown={(e) => { if (e.key === "Enter") setOuverte(x); }}>
                <TableCell className="whitespace-nowrap">{dateHeure(x.envoyeLe)}</TableCell>
                <TableCell>{TYPE[x.type]}</TableCell>
                <TableCell>{x.districtNom ?? x.districtCode ?? "—"}</TableCell>
                <TableCell className="max-w-md truncate font-medium">{x.sujet}</TableCell>
                <TableCell className="text-right tabular-nums">{x.nbAnomalies || "—"}</TableCell>
                <TableCell className="max-w-xs truncate text-muted-foreground">{x.destinataires || "—"}</TableCell>
                <TableCell>{x.canaux || "—"}</TableCell>
                <TableCell><Badge variant={STATUT[x.statut].v}>{STATUT[x.statut].l}</Badge></TableCell>
              </TableRow>))}
            </TableBody></Table></div>)}
      </CardContent></Card>
      <Sheet open={!!ouverte} onOpenChange={(o) => !o && setOuverte(null)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-2xl">
          <SheetHeader><SheetTitle>{ouverte?.sujet}</SheetTitle>
            <SheetDescription>{ouverte && `${TYPE[ouverte.type]} · ${dateHeure(ouverte.envoyeLe)} · ${STATUT[ouverte.statut].l}${ouverte.canaux ? ` par ${ouverte.canaux}` : ""}`}</SheetDescription></SheetHeader>
          {ouverte && <div className="space-y-3 px-4 pb-6 text-sm">
            <div><span className="text-muted-foreground">Destinataires : </span>{ouverte.destinataires || "aucun courriel connu"}</div>
            {ouverte.erreur && <div className="text-destructive">Erreur : {ouverte.erreur}</div>}
            <pre className="whitespace-pre-wrap rounded-md bg-muted/40 p-3 font-sans">{ouverte.texte}</pre>
          </div>}
        </SheetContent>
      </Sheet>
    </>
  );
}
