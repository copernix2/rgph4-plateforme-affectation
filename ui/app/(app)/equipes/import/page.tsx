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
import { LIBELLES_ROLE, type Phase, type ResultatImportComptes } from "@/lib/types";

/** Import des agents : équipes créées automatiquement (1 à N), logins ZXXXYY et mots de passe tablette générés. */
export default function PageImportEquipes() {
  const qc = useQueryClient();
  const phases = useQuery({ queryKey: ["phases"], queryFn: api.phases });
  const [phase, setPhase] = useState<Phase>("TERRAIN");
  const [f, setF] = useState<File | null>(null);
  const [res, setRes] = useState<ResultatImportComptes | null>(null);
  const m = useMutation({
    mutationFn: () => api.importerComptes(f!, phase),
    onSuccess: (r) => {
      setRes(r); qc.invalidateQueries({ queryKey: ["equipes"] }); qc.invalidateQueries({ queryKey: ["utilisateurs"] });
      if (r.erreurs) toast.warning(`${r.comptesCrees} compte(s) créé(s), ${r.erreurs} ligne(s) en erreur`); else toast.success(`${r.equipesCreees} équipe(s) et ${r.comptesCrees} compte(s) créés`);
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const z = phases.data?.find((p) => p.code === phase)?.chiffre ?? (phase === "FORMATION" ? 0 : 1);
  return (
    <>
      <EnTete titre="Import des agents et des équipes" description="On importe uniquement les agents (chefs d'équipe et agents cartographes). Les équipes sont créées automatiquement, numérotées de 1 à N, et rattachées à une zone (région ou district). Le login tablette et le mot de passe sont générés et créés dans CSWeb."
        actions={<><BoutonModele type="agents" /><Button asChild variant="outline"><Link href="/equipes">Voir les équipes</Link></Button></>} />
      <div className="grid gap-4 lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <Card>
          <CardHeader><CardTitle className="text-base">Fichier à importer</CardTitle>
            <CardDescription className="font-mono text-xs">equipe;zone;role;nom;prenom;telephone;email</CardDescription></CardHeader>
          <CardContent className="space-y-3">
            <div className="flex flex-wrap items-end gap-3">
              <div className="space-y-1"><Label>Phase</Label>
                <div className="flex gap-2">{(phases.data ?? [{ code: "FORMATION" as Phase, chiffre: 0, libelle: "Formation" }, { code: "TERRAIN" as Phase, chiffre: 1, libelle: "Terrain" }]).map((p) => (
                  <label key={p.code} className={`flex cursor-pointer items-center gap-2 rounded-md border px-3 py-2 text-sm ${phase === p.code ? "border-primary bg-primary/5" : ""}`}>
                    <input type="radio" name="phase" checked={phase === p.code} onChange={() => setPhase(p.code)} /><span className="font-mono">{p.chiffre}</span> {p.libelle}</label>))}</div></div>
              <div className="space-y-1"><Label htmlFor="csv">CSV (séparateur ; ou ,)</Label><Input id="csv" type="file" accept=".csv,.txt" className="w-80" onChange={(e) => setF(e.target.files?.[0] ?? null)} /></div>
              <Button disabled={!f || m.isPending} onClick={() => m.mutate()}><Upload className="size-4" />{m.isPending ? "Import…" : "Importer"}</Button>
            </div>
            <ul className="list-disc space-y-1 ps-5 text-sm text-muted-foreground">
              <li><b>equipe</b> : numéro de l&apos;équipe (1, 2, … N) ; laissé vide, la ligne rejoint l&apos;équipe précédente et une ligne CHEF ouvre l&apos;équipe suivante. Le code (001, 002, …) et le nom sont attribués par la plateforme.</li>
              <li><b>zone</b> : code de région ou de district auquel l&apos;équipe est rattachée (première ligne de l&apos;équipe). <b>role</b> : CHEF ou AGENT.</li>
              <li><b>Phase</b> : formation (Z = 0) ou terrain (Z = 1). Les équipes et les comptes de formation sont séparés de ceux du terrain : mêmes numéros possibles, logins différents.</li>
              <li>L&apos;import peut être rejoué : un compte déjà présent est mis à jour (téléphone, email) sans changer son mot de passe.</li>
            </ul>
          </CardContent>
        </Card>
        <Card>
          <CardHeader><CardTitle className="text-base">Login tablette : ZXXXYY</CardTitle><CardDescription>6 chiffres, saisis sur la tablette CSPro.</CardDescription></CardHeader>
          <CardContent className="space-y-2 text-sm">
            <div className="flex items-center gap-1 font-mono text-2xl"><span className="rounded bg-primary/10 px-1.5 text-primary" title="Phase">{z}</span><span className="rounded bg-muted px-1.5" title="Équipe">XXX</span><span className="rounded bg-muted px-1.5" title="Agent">YY</span></div>
            <ul className="list-disc space-y-1 ps-5 text-muted-foreground">
              <li><b>Z</b> : 0 = formation, 1 = terrain.</li>
              <li><b>XXX</b> : numéro de l&apos;équipe sur 3 chiffres (1 → 001).</li>
              <li><b>YY</b> : 00 pour le chef d&apos;équipe, 01 à 99 pour les agents, dans l&apos;ordre du fichier.</li>
              <li>Exemple : {z}00100 = chef de l&apos;équipe 1, {z}00103 = son 3<sup>e</sup> agent.</li>
              <li>Mot de passe initial : 6 chiffres tirés au hasard, affichés une seule fois ci-dessous (exportez le compte rendu).</li>
            </ul>
          </CardContent>
        </Card>
      </div>
      {res && <Card>
        <CardHeader className="flex flex-row items-start justify-between gap-2"><div><CardTitle className="text-base">Compte rendu de l&apos;import ({phase === "FORMATION" ? "formation" : "terrain"})</CardTitle>
          <CardDescription>{res.equipesCreees} équipe(s) créée(s) · {res.comptesCrees} compte(s) créé(s) · {res.comptesExistants} déjà présent(s) · {res.erreurs} erreur(s). Les mots de passe ne seront plus affichés : exportez ce tableau et remettez-le en main propre.</CardDescription></div>
          <BoutonExport nomFichier={`comptes_tablette_${phase.toLowerCase()}`} colonnes={["Ligne", "Statut", "Équipe", "Zone", "Rôle", "Login", "Mot de passe", "Nom", "Prénom", "Téléphone", "Message"]}
            lignes={() => res.comptes.map((c) => [c.ligne, c.statut, c.equipeCode, c.zone, c.role ? LIBELLES_ROLE[c.role] : "", c.login, c.motDePasse, c.nom, c.prenom, c.telephone, c.message])} /></CardHeader>
        <CardContent>
          {res.comptes.length === 0 ? <Vide>Fichier sans ligne de données.</Vide> : <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Ligne</TableHead><TableHead>Statut</TableHead><TableHead>Équipe</TableHead><TableHead>Zone</TableHead><TableHead>Rôle</TableHead><TableHead>Login</TableHead><TableHead>Mot de passe</TableHead><TableHead>Nom</TableHead><TableHead>Téléphone</TableHead><TableHead>Message</TableHead></TableRow></TableHeader>
            <TableBody>{res.comptes.map((c) => (
              <TableRow key={c.ligne} className={c.statut === "ERREUR" ? "bg-red-50/60" : undefined}>
                <TableCell>{c.ligne}</TableCell>
                <TableCell><Badge variant={c.statut === "CREE" ? "default" : c.statut === "ERREUR" ? "destructive" : "secondary"}>{c.statut === "CREE" ? "Créé" : c.statut === "ERREUR" ? "Erreur" : "Existant"}</Badge></TableCell>
                <TableCell>{c.equipeCode ?? "—"}</TableCell><TableCell>{c.zone ?? "—"}</TableCell><TableCell>{c.role ? LIBELLES_ROLE[c.role] : "—"}</TableCell>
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
