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
import { LIBELLES_ROLE, type ResultatImportComptes, type Role } from "@/lib/types";

const libelleRole = (r?: string) => (r && r in LIBELLES_ROLE ? LIBELLES_ROLE[r as Role] : r ?? "—");

/** Import des comptes web depuis un fichier (login, nom, profil, zone, mot de passe), à la manière du fichier des agents de Kairos. */
export default function PageImportComptes() {
  const qc = useQueryClient();
  const [f, setF] = useState<File | null>(null);
  const [res, setRes] = useState<ResultatImportComptes | null>(null);
  const m = useMutation({
    mutationFn: () => api.importerComptes(f!),
    onSuccess: (r) => {
      setRes(r); qc.invalidateQueries({ queryKey: ["utilisateurs"] });
      if (r.erreurs) toast.warning(`${r.crees} compte(s) créé(s), ${r.existants} mis à jour, ${r.erreurs} ligne(s) en erreur`);
      else toast.success(`${r.crees} compte(s) créé(s), ${r.existants} mis à jour`);
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const generes = res?.lignes.filter((c) => c.motDePasse) ?? [];
  return (
    <>
      <EnTete titre="Import des comptes" description="Un seul fichier crée ou met à jour tous les comptes web : administrateurs, superviseurs, contrôleurs et géomaticiens. Les chefs d'équipe et les agents passent par le vivier et la composition des équipes."
        actions={<><BoutonModele type="comptes" /><Button asChild variant="outline"><Link href="/utilisateurs">Retour aux comptes</Link></Button></>} />
      <Card>
        <CardHeader><CardTitle className="text-base">Fichier à importer</CardTitle>
          <CardDescription className="font-mono text-xs">login;nom;prenom;telephone;email;profil;zone;mot_de_passe</CardDescription></CardHeader>
        <CardContent className="space-y-3">
          <div className="flex flex-wrap items-end gap-3">
            <div className="space-y-1"><Label htmlFor="csv">CSV (séparateur ; ou ,)</Label><Input id="csv" type="file" accept=".csv,.txt" className="w-80 max-w-full" onChange={(e) => setF(e.target.files?.[0] ?? null)} /></div>
            <Button disabled={!f || m.isPending} onClick={() => m.mutate()}><Upload className="size-4" />{m.isPending ? "Import…" : "Importer les comptes"}</Button>
          </div>
          <ul className="list-disc space-y-1 ps-5 text-sm text-muted-foreground">
            <li><b>login</b> : minuscules, chiffres, point ou tiret (3 à 64 caractères) ; <b>nom</b> obligatoire ; <b>prenom</b>, <b>telephone</b> (10 chiffres, 032 à 039 ou 020), <b>email</b> facultatifs.</li>
            <li><b>profil</b> : ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR ou GEOMATICIEN (« régional », « district »… sont acceptés).</li>
            <li><b>zone</b> : code de la région (superviseur régional) ou du district (superviseur départemental, contrôleur) ; ignorée pour les autres profils.</li>
            <li><b>mot_de_passe</b> : facultatif. Vide, il est tiré au hasard et affiché une seule fois ci-dessous ; un profil web doit le changer à sa première connexion.</li>
            <li>L&apos;import peut être rejoué : un login déjà présent voit son identité, son profil et sa zone mis à jour ; son mot de passe ne change que si la colonne est remplie.</li>
          </ul>
        </CardContent>
      </Card>
      {res && <Card>
        <CardHeader className="flex flex-row items-start justify-between gap-2"><div><CardTitle className="text-base">Compte rendu de l&apos;import</CardTitle>
          <CardDescription>{res.crees} créé(s) · {res.existants} mis à jour · {res.erreurs} erreur(s).{generes.length > 0 && <> Les mots de passe tirés au hasard ne seront plus affichés : exportez ce compte rendu avant de quitter la page.</>}</CardDescription></div>
          <BoutonExport nomFichier="import_comptes" colonnes={["Ligne", "Statut", "Login", "Nom", "Prénom", "Profil", "Zone", "Mot de passe", "Message"]}
            lignes={() => res.lignes.map((c) => [c.ligne, c.statut, c.login, c.nom, c.prenom, c.role, c.zone, c.motDePasse, c.message])} /></CardHeader>
        <CardContent>
          {res.lignes.length === 0 ? <Vide>Fichier sans ligne de données.</Vide> : <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Ligne</TableHead><TableHead>Statut</TableHead><TableHead>Login</TableHead><TableHead>Nom</TableHead><TableHead>Profil</TableHead><TableHead>Zone</TableHead><TableHead>Mot de passe</TableHead><TableHead>Message</TableHead></TableRow></TableHeader>
            <TableBody>{res.lignes.map((c) => (
              <TableRow key={c.ligne} className={c.statut === "ERREUR" ? "bg-red-50/60" : undefined}>
                <TableCell>{c.ligne}</TableCell>
                <TableCell><Badge variant={c.statut === "CREE" ? "default" : c.statut === "ERREUR" ? "destructive" : "secondary"}>{c.statut === "CREE" ? "Créé" : c.statut === "ERREUR" ? "Erreur" : "Mis à jour"}</Badge></TableCell>
                <TableCell className="font-mono">{c.login}</TableCell><TableCell>{c.prenom} {c.nom}</TableCell><TableCell>{libelleRole(c.role)}</TableCell><TableCell>{c.zone ?? "—"}</TableCell>
                <TableCell className="font-mono">{c.motDePasse ?? "—"}</TableCell>
                <TableCell className={c.statut === "ERREUR" ? "text-destructive" : "text-muted-foreground"}>{c.message ?? ""}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>}
        </CardContent>
      </Card>}
    </>
  );
}
