"use client";

import { useState } from "react";
import Link from "next/link";
import { useMutation, useQueryClient } from "@tanstack/react-query";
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
import type { ResultatImportAgents } from "@/lib/types";

/** Import du vivier des agents de terrain ; les équipes se composent ensuite dans la page Équipes. */
export default function PageImportAgents() {
  const qc = useQueryClient();
  const [f, setF] = useState<File | null>(null);
  const [res, setRes] = useState<ResultatImportAgents | null>(null);
  const m = useMutation({
    mutationFn: () => api.importerAgents(f!),
    onSuccess: (r) => {
      setRes(r); qc.invalidateQueries({ queryKey: ["agents-terrain"] });
      if (r.erreurs) toast.warning(`${r.crees} agent(s) ajouté(s), ${r.erreurs} ligne(s) en erreur`); else toast.success(`${r.crees} agent(s) ajouté(s) au vivier, ${r.existants} déjà présent(s)`);
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  return (
    <>
      <EnTete titre="Import des agents de terrain" description="On importe la liste des personnes recrutées (futurs chefs et agents) dans le vivier. Les équipes se créent ensuite dans la page Équipes, en choisissant le chef puis les agents : les identifiants tablette et les mots de passe sont générés à ce moment-là."
        actions={<><BoutonModele type="agents" /><Button asChild variant="outline"><Link href="/equipes">Composer les équipes</Link></Button></>} />
      <Card>
        <CardHeader><CardTitle className="text-base">Fichier à importer</CardTitle>
          <CardDescription className="font-mono text-xs">nom;prenom;telephone;email;zone</CardDescription></CardHeader>
        <CardContent className="space-y-3">
          <div className="flex flex-wrap items-end gap-3">
            <div className="space-y-1"><Label htmlFor="csv">CSV (séparateur ; ou ,)</Label><Input id="csv" type="file" accept=".csv,.txt" className="w-80 max-w-full" onChange={(e) => setF(e.target.files?.[0] ?? null)} /></div>
            <Button disabled={!f || m.isPending} onClick={() => m.mutate()}><Upload className="size-4" />{m.isPending ? "Import…" : "Importer dans le vivier"}</Button>
          </div>
          <ul className="list-disc space-y-1 ps-5 text-sm text-muted-foreground">
            <li><b>nom</b> obligatoire ; <b>prenom</b>, <b>telephone</b>, <b>email</b> facultatifs. Le téléphone est un numéro malgache sans indicatif : 10 chiffres commençant par 032 à 039 (ou 020), ex. 0341234567 ; une ligne avec +261 ou un autre format est refusée.</li>
            <li><b>zone</b> : code de la région ou du district de recrutement (facultatif) ; elle sert à filtrer les personnes à la création des équipes et devient la zone de l&apos;équipe par défaut.</li>
            <li>L&apos;import peut être rejoué : une personne déjà présente (même nom, prénom et téléphone) voit ses coordonnées mises à jour.</li>
          </ul>
        </CardContent>
      </Card>
      {res && <Card>
        <CardHeader className="flex flex-row items-start justify-between gap-2"><div><CardTitle className="text-base">Compte rendu de l&apos;import</CardTitle>
          <CardDescription>{res.crees} ajouté(s) · {res.existants} déjà présent(s) · {res.erreurs} erreur(s).</CardDescription></div>
          <BoutonExport nomFichier="import_agents" colonnes={["Ligne", "Statut", "Nom", "Prénom", "Téléphone", "Zone", "Message"]}
            lignes={() => res.lignes.map((c) => [c.ligne, c.statut, c.nom, c.prenom, c.telephone, c.zone, c.message])} /></CardHeader>
        <CardContent>
          {res.lignes.length === 0 ? <Vide>Fichier sans ligne de données.</Vide> : <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Ligne</TableHead><TableHead>Statut</TableHead><TableHead>Nom</TableHead><TableHead>Téléphone</TableHead><TableHead>Zone</TableHead><TableHead>Message</TableHead></TableRow></TableHeader>
            <TableBody>{res.lignes.map((c) => (
              <TableRow key={c.ligne} className={c.statut === "ERREUR" ? "bg-red-50/60" : undefined}>
                <TableCell>{c.ligne}</TableCell>
                <TableCell><Badge variant={c.statut === "CREE" ? "default" : c.statut === "ERREUR" ? "destructive" : "secondary"}>{c.statut === "CREE" ? "Ajouté" : c.statut === "ERREUR" ? "Erreur" : "Existant"}</Badge></TableCell>
                <TableCell>{c.prenom} {c.nom}</TableCell><TableCell>{c.telephone ?? "—"}</TableCell><TableCell>{c.zone ?? "—"}</TableCell>
                <TableCell className={c.statut === "ERREUR" ? "text-destructive" : "text-muted-foreground"}>{c.message ?? ""}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>}
        </CardContent>
      </Card>}
    </>
  );
}
