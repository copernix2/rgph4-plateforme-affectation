"use client";

import { useState } from "react";
import Link from "next/link";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Upload } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, BoutonModele, EnTete, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { LIBELLES_ROLE, type ResultatImportComptes } from "@/lib/types";

/** Import des chefs d'équipe et des agents : équipes créées au besoin, logins ZXXXYY et mots de passe tablette générés. */
export default function PageImportEquipes() {
  const qc = useQueryClient();
  const phase = useQuery({ queryKey: ["phase-import"], queryFn: api.phaseImport });
  const [f, setF] = useState<File | null>(null);
  const [res, setRes] = useState<ResultatImportComptes | null>(null);
  const m = useMutation({
    mutationFn: () => api.importerComptes(f!),
    onSuccess: (r) => {
      setRes(r); qc.invalidateQueries({ queryKey: ["equipes"] }); qc.invalidateQueries({ queryKey: ["utilisateurs"] });
      if (r.erreurs) toast.warning(`${r.comptesCrees} compte(s) créé(s), ${r.erreurs} ligne(s) en erreur`); else toast.success(`${r.equipesCreees} équipe(s) et ${r.comptesCrees} compte(s) créés`);
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const z = phase.data?.phase ?? 1;
  return (
    <>
      <EnTete titre="Import des équipes, chefs et agents" description="Un seul fichier CSV crée les équipes manquantes puis les comptes des chefs d'équipe et des agents cartographes. Le login tablette et le mot de passe sont générés automatiquement et créés dans CSWeb."
        actions={<><BoutonModele type="equipes-agents" /><Button asChild variant="outline"><Link href="/equipes">Voir les équipes</Link></Button></>} />
      <div className="grid gap-4 lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <Card>
          <CardHeader><CardTitle className="text-base">Fichier à importer</CardTitle>
            <CardDescription className="font-mono text-xs">equipe_code;equipe_nom;district_code;role;numero;nom;prenom;telephone;email</CardDescription></CardHeader>
          <CardContent className="space-y-3">
            <div className="flex flex-wrap items-end gap-2">
              <div className="space-y-1"><Label htmlFor="csv">CSV (séparateur ; ou ,)</Label><Input id="csv" type="file" accept=".csv,.txt" className="w-80" onChange={(e) => setF(e.target.files?.[0] ?? null)} /></div>
              <Button disabled={!f || m.isPending} onClick={() => m.mutate()}><Upload className="size-4" />{m.isPending ? "Import…" : "Importer"}</Button>
            </div>
            <ul className="list-disc space-y-1 ps-5 text-sm text-muted-foreground">
              <li><b>role</b> : CHEF ou AGENT. <b>numero</b> (YY) facultatif : 00 pour le chef, sinon attribué dans l&apos;ordre (01, 02, …).</li>
              <li><b>equipe_code</b> : code de l&apos;équipe, dont les chiffres donnent le numéro XXX (001, EQ-12 → 012). <b>district_code</b> : rattache l&apos;équipe (région déduite).</li>
              <li>L&apos;import peut être rejoué : un login déjà présent est mis à jour (nom, téléphone, email) sans changer son mot de passe.</li>
            </ul>
          </CardContent>
        </Card>
        <Card>
          <CardHeader><CardTitle className="text-base">Login tablette : ZXXXYY</CardTitle><CardDescription>6 chiffres, saisis sur la tablette CSPro.</CardDescription></CardHeader>
          <CardContent className="space-y-2 text-sm">
            <div className="flex items-center gap-1 font-mono text-2xl"><span className="rounded bg-primary/10 px-1.5 text-primary" title="Phase">{z}</span><span className="rounded bg-muted px-1.5" title="Équipe">XXX</span><span className="rounded bg-muted px-1.5" title="Agent">YY</span></div>
            <ul className="list-disc space-y-1 ps-5 text-muted-foreground">
              <li><b>Z = {z}</b> : phase (test de cartographie) ; réglage APP_TEST_PHASE.</li>
              <li><b>XXX</b> : numéro de l&apos;équipe sur 3 chiffres.</li>
              <li><b>YY</b> : 00 pour le chef d&apos;équipe, 01 à 99 pour les agents.</li>
              <li>Exemple : {z}00100 = chef de l&apos;équipe 001, {z}00103 = son 3<sup>e</sup> agent.</li>
              <li>Mot de passe initial : 6 chiffres tirés au hasard, affichés une seule fois ci-dessous (exportez le compte rendu).</li>
            </ul>
          </CardContent>
        </Card>
      </div>
      {res && <Card>
        <CardHeader className="flex flex-row items-start justify-between gap-2"><div><CardTitle className="text-base">Compte rendu de l&apos;import</CardTitle>
          <CardDescription>{res.equipesCreees} équipe(s) créée(s) · {res.comptesCrees} compte(s) créé(s) · {res.comptesExistants} déjà présent(s) · {res.erreurs} erreur(s). Les mots de passe ne seront plus affichés : exportez ce tableau et remettez-le en main propre.</CardDescription></div>
          <BoutonExport nomFichier="comptes_tablette" colonnes={["Ligne", "Statut", "Équipe", "Rôle", "Login", "Mot de passe", "Nom", "Prénom", "Téléphone", "Message"]}
            lignes={() => res.comptes.map((c) => [c.ligne, c.statut, c.equipeCode, c.role ? LIBELLES_ROLE[c.role] : "", c.login, c.motDePasse, c.nom, c.prenom, c.telephone, c.message])} /></CardHeader>
        <CardContent>
          {res.comptes.length === 0 ? <Vide>Fichier sans ligne de données.</Vide> : <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Ligne</TableHead><TableHead>Statut</TableHead><TableHead>Équipe</TableHead><TableHead>Rôle</TableHead><TableHead>Login</TableHead><TableHead>Mot de passe</TableHead><TableHead>Nom</TableHead><TableHead>Téléphone</TableHead><TableHead>Message</TableHead></TableRow></TableHeader>
            <TableBody>{res.comptes.map((c) => (
              <TableRow key={c.ligne} className={c.statut === "ERREUR" ? "bg-red-50/60" : undefined}>
                <TableCell>{c.ligne}</TableCell>
                <TableCell><Badge variant={c.statut === "CREE" ? "default" : c.statut === "ERREUR" ? "destructive" : "secondary"}>{c.statut === "CREE" ? "Créé" : c.statut === "ERREUR" ? "Erreur" : "Existant"}</Badge></TableCell>
                <TableCell>{c.equipeCode}</TableCell><TableCell>{c.role ? LIBELLES_ROLE[c.role] : "—"}</TableCell>
                <TableCell className="font-mono font-medium">{c.login ?? "—"}</TableCell><TableCell className="font-mono">{c.motDePasse ?? "—"}</TableCell>
                <TableCell>{c.prenom} {c.nom}</TableCell><TableCell>{c.telephone ?? "—"}</TableCell>
                <TableCell className={c.statut === "ERREUR" ? "text-destructive" : "text-muted-foreground"}>{c.message ?? ""}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>}
        </CardContent>
      </Card>}
    </>
  );
}
