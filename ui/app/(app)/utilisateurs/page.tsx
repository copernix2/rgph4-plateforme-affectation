"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import Link from "next/link";
import { LockOpen, Plus, TabletSmartphone, Upload } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, Choix, EnTete, Erreur, Vide, dateHeure } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import { LIBELLES_ROLE, ROLES_TABLETTE, type CompteTablette, type Role, type Utilisateur } from "@/lib/types";

type Form = { login: string; nom: string; prenom: string; telephone: string; email: string; role: Role; equipeId: string; regionCode: string; districtCode: string; motDePasse: string; actif: boolean; roles: string[] };
const VIDE: Form = { login: "", nom: "", prenom: "", telephone: "", email: "", role: "CONTROLEUR", equipeId: "", regionCode: "", districtCode: "", motDePasse: "", actif: true, roles: [] };

export default function PageUtilisateurs() {
  const { utilisateur: moi, peut } = useAuth();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["utilisateurs"], queryFn: () => api.utilisateurs() });
  const equipes = useQuery({ queryKey: ["equipes"], queryFn: api.equipes });
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const districts = useQuery({ queryKey: ["districts"], queryFn: () => api.districts() });
  // rôles paramétrables (matrice des droits) : proposés en plus du profil de base
  const droits = useQuery({ queryKey: ["droits"], queryFn: api.droits, enabled: peut("comptes.gerer") });
  const libelleRole = (code: string) => droits.data?.roles.find((r) => r.code === code)?.libelle ?? code;
  const [edition, setEdition] = useState<Utilisateur | "nouveau" | null>(null);
  const [f, setF] = useState<Form>(VIDE);
  const [mdp, setMdp] = useState<{ u: Utilisateur; v: string } | null>(null);
  const [tabletteRecree, setTabletteRecree] = useState<CompteTablette | null>(null);
  const [filtre, setFiltre] = useState("");
  const rolesPermis = (Object.keys(LIBELLES_ROLE) as Role[]);
  const maj = () => qc.invalidateQueries({ queryKey: ["utilisateurs"] });

  const ouvrir = (u: Utilisateur | "nouveau") => {
    setEdition(u);
    setF(u === "nouveau" ? VIDE : { login: u.login, nom: u.nom, prenom: u.prenom ?? "", telephone: u.telephone ?? "", email: u.email ?? "", role: u.role,
      equipeId: u.equipeId ? String(u.equipeId) : "", regionCode: u.regionCode ?? "", districtCode: u.districtCode ?? "", motDePasse: "", actif: u.actif, roles: u.roles ?? [] });
  };
  const enregistrer = useMutation({
    mutationFn: () => {
      const corps = { nom: f.nom, prenom: f.prenom || null, telephone: f.telephone || null, email: f.email || null, role: f.role,
        equipeId: ["CHEF_EQUIPE", "AGENT"].includes(f.role) && f.equipeId ? Number(f.equipeId) : null,
        regionCode: f.role === "SUPERVISEUR_REGIONAL" ? f.regionCode || null : null,
        districtCode: ["SUPERVISEUR_DEPARTEMENTAL", "CONTROLEUR"].includes(f.role) ? f.districtCode || null : null, roles: f.roles.filter((r) => r !== f.role) };
      return edition === "nouveau" ? api.creerUtilisateur({ ...corps, login: f.login.trim().toLowerCase(), motDePasse: f.motDePasse })
        : api.modifierUtilisateur((edition as Utilisateur).id, { ...corps, actif: f.actif });
    },
    onSuccess: (u) => {
      if (u.cswebErreur) toast.warning(`Compte ${u.login} enregistré, mais le compte tablette n'a pas pu être mis à jour dans CSWeb : ${u.cswebErreur}`);
      else toast.success(`Compte ${u.login} enregistré`);
      setEdition(null); maj();
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const reinit = useMutation({
    mutationFn: () => api.reinitialiserMotDePasse(mdp!.u.id, mdp!.v),
    onSuccess: (u) => { toast.success(`Mot de passe de ${u.login} réinitialisé${u.cswebErreur ? " (CSWeb : " + u.cswebErreur + ")" : ""}`); setMdp(null); maj(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const debloquer = useMutation({
    mutationFn: (u: Utilisateur) => api.deverrouillerUtilisateur(u.id),
    onSuccess: (u) => { toast.success(`Compte ${u.login} débloqué`); maj(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const recreer = useMutation({
    mutationFn: (u: Utilisateur) => api.recreerCompteTablette(u.id),
    onSuccess: (r) => { setTabletteRecree(r); maj(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const liste = (q.data ?? []).filter((u) => !filtre || `${u.login} ${u.nom} ${u.prenom ?? ""} ${u.equipeCode ?? ""}`.toLowerCase().includes(filtre.toLowerCase()));
  const tablette = (r: Role) => ROLES_TABLETTE.includes(r);
  const minMdp = (r: Role) => (tablette(r) ? 4 : 8);
  // chefs et agents : créés, déplacés et retirés depuis la partie Équipes
  const membreEquipe = edition !== null && edition !== "nouveau" && ["CHEF_EQUIPE", "AGENT"].includes(edition.role);
  const rolesFormulaire = membreEquipe ? rolesPermis.filter((r) => r === f.role) : rolesPermis.filter((r) => !["CHEF_EQUIPE", "AGENT"].includes(r));

  return (
    <>
      <EnTete titre="Comptes et profils" description="Comptes nominatifs uniquement. Les chefs d'équipe et les agents sont créés depuis la page Équipes (vivier puis composition des équipes). Seul l'administrateur crée et modifie les comptes. Cinq profils web (administrateur, superviseurs national, régional, départemental, géomaticien : seul avec l'administrateur à déposer les cartes) et trois profils tablette (contrôleur, chef d'équipe, agent). Les profils tablette reçoivent le même identifiant et le même mot de passe dans CSWeb pour se connecter à l'application de la tablette."
        actions={peut("comptes.gerer") && <><Button asChild variant="outline"><Link href="/utilisateurs/import"><Upload className="size-4" />Importer un fichier de comptes</Link></Button>
          <Button onClick={() => ouvrir("nouveau")}><Plus className="size-4" />Créer un compte</Button></>} />
      <Card><CardContent className="space-y-4">
        <Input className="max-w-sm" placeholder="Identifiant, nom ou équipe" aria-label="Filtrer les comptes" value={filtre} onChange={(e) => setFiltre(e.target.value)} />
        {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : liste.length === 0 ? <Vide>Aucun compte pour ce filtre.</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Identifiant</TableHead><TableHead>Nom</TableHead><TableHead>Rôle</TableHead><TableHead>Équipe / région</TableHead>
              <TableHead>Compte tablette</TableHead><TableHead>Dernière connexion</TableHead><TableHead>État</TableHead><TableHead /></TableRow></TableHeader>
            <TableBody>{liste.map((u) => (
              <TableRow key={u.id}>
                <TableCell className="font-medium">{u.login}</TableCell><TableCell>{u.prenom} {u.nom}</TableCell><TableCell>{LIBELLES_ROLE[u.role]}{u.roles?.map((r) => <Badge key={r} variant="outline" className="ms-1" title="Rôle supplémentaire">{libelleRole(r)}</Badge>)}</TableCell>
                <TableCell>{u.equipeCode ?? u.regionCode ?? "—"}</TableCell>
                <TableCell>{!tablette(u.role) ? "—" : u.cswebErreur ? <span className="text-destructive" title={u.cswebErreur}>À corriger</span>
                  : u.cswebSynchroLe ? <span title={dateHeure(u.cswebSynchroLe)}>Synchronisé</span> : <span className="text-muted-foreground">CSWeb non branché</span>}
                  {tablette(u.role) && u.motDePasseTablette && <span className="block font-mono text-xs" title="Code de la tablette">code {u.motDePasseTablette}</span>}</TableCell>
                <TableCell>{dateHeure(u.derniereConnexion)}</TableCell>
                <TableCell className="space-x-1">{u.actif ? <Badge variant="secondary">Actif</Badge> : <Badge variant="outline">Désactivé</Badge>}
                  {u.verrouilleJusquA && new Date(u.verrouilleJusquA) > new Date() && <Badge variant="destructive" title={`Trop d'échecs de connexion : refus jusqu'à ${dateHeure(u.verrouilleJusquA)}`}>Verrouillé</Badge>}
                  {u.motDePasseAChanger && <Badge variant="outline" title="Mot de passe initial non encore changé par l'intéressé (14 jours)">Mot de passe initial</Badge>}</TableCell>
                <TableCell className="text-right whitespace-nowrap">
                  {u.verrouilleJusquA && new Date(u.verrouilleJusquA) > new Date() && peut("comptes.mot_de_passe") && (
                    <Button size="sm" variant="ghost" disabled={debloquer.isPending} onClick={() => debloquer.mutate(u)}><LockOpen className="size-4" />Débloquer</Button>)}
                  {peut("comptes.gerer") && <>
                    <Button size="sm" variant="ghost" onClick={() => ouvrir(u)}>Modifier</Button>
                    <Button size="sm" variant="ghost" onClick={() => setMdp({ u, v: "" })}>Mot de passe</Button>
                    {tablette(u.role) && u.actif && (u.cswebErreur || !u.cswebSynchroLe) && (
                      <Button size="sm" variant="ghost" title="Recrée le compte dans CSWeb avec un nouveau code à 4 chiffres" disabled={recreer.isPending}
                        onClick={() => recreer.mutate(u)}><TabletSmartphone className="size-4" />Recréer dans CSWeb</Button>)}</>}
                </TableCell>
              </TableRow>))}
            </TableBody></Table></div>
        )}
      </CardContent></Card>

      <Dialog open={!!edition} onOpenChange={(o) => !o && setEdition(null)}>
        <DialogContent className="sm:max-w-lg">
          <DialogHeader><DialogTitle>{edition === "nouveau" ? "Créer un compte" : `Modifier ${f.login}`}</DialogTitle></DialogHeader>
          <form id="f-u" className="grid grid-cols-2 gap-3" onSubmit={(e) => { e.preventDefault(); enregistrer.mutate(); }}>
            {edition === "nouveau" && <div className="col-span-2 space-y-1"><Label htmlFor="login">Identifiant</Label>
              <Input id="login" value={f.login} onChange={(e) => setF({ ...f, login: e.target.value })} required pattern="[a-zA-Z0-9._\-]{3,64}" />
              <p className="text-xs text-muted-foreground">Exemple : rakoto.jean. Minuscules, chiffres, point ou tiret.</p></div>}
            <div className="space-y-1"><Label htmlFor="prenom">Prénom</Label><Input id="prenom" value={f.prenom} onChange={(e) => setF({ ...f, prenom: e.target.value })} /></div>
            <div className="space-y-1"><Label htmlFor="nom">Nom</Label><Input id="nom" value={f.nom} onChange={(e) => setF({ ...f, nom: e.target.value })} required /></div>
            <div className="space-y-1"><Label htmlFor="tel">Téléphone</Label><Input id="tel" type="tel" placeholder="034 12 345 67" pattern="\s*0(3[2-9]|20)([\s.\-]*[0-9]){7}\s*" title="Numéro malgache sans indicatif : 10 chiffres commençant par 032 à 039 (ou 020)" value={f.telephone} onChange={(e) => setF({ ...f, telephone: e.target.value })} /></div>
            <div className="space-y-1"><Label htmlFor="email">Email</Label><Input id="email" type="email" value={f.email} onChange={(e) => setF({ ...f, email: e.target.value })} /></div>
            <div className="space-y-1"><Label htmlFor="role">Rôle</Label>
              <Choix id="role" className="w-full" value={f.role} disabled={membreEquipe} onChange={(v) => setF({ ...f, role: v as Role })}>{rolesFormulaire.map((r) => <option key={r} value={r}>{LIBELLES_ROLE[r]}</option>)}</Choix></div>
            {(f.role === "CHEF_EQUIPE" || f.role === "AGENT") && <div className="space-y-1"><Label htmlFor="eq">Équipe</Label>
              <Choix id="eq" className="w-full" required disabled={membreEquipe} value={f.equipeId} onChange={(v) => setF({ ...f, equipeId: v })}><option value="">Choisir…</option>{equipes.data?.map((e) => <option key={e.id} value={e.id}>{e.code}</option>)}</Choix></div>}
            {["SUPERVISEUR_DEPARTEMENTAL", "CONTROLEUR"].includes(f.role) && <div className="space-y-1"><Label htmlFor="dist">District</Label>
              <Choix id="dist" className="w-full" required value={f.districtCode} onChange={(v) => setF({ ...f, districtCode: v })}><option value="">Choisir…</option>{districts.data?.map((d) => <option key={d.code} value={d.code}>{d.nom} ({d.code})</option>)}</Choix></div>}
            {f.role === "SUPERVISEUR_REGIONAL" && <div className="space-y-1"><Label htmlFor="reg">Région</Label>
              <Choix id="reg" className="w-full" required value={f.regionCode} onChange={(v) => setF({ ...f, regionCode: v })}><option value="">Choisir…</option>{regions.data?.map((r) => <option key={r.code} value={r.code}>{r.nom}</option>)}</Choix></div>}
            {droits.data && droits.data.roles.some((r) => r.code !== f.role) && <fieldset className="col-span-2 space-y-1">
              <legend className="text-sm font-medium">Rôles supplémentaires</legend>
              <p className="text-xs text-muted-foreground">Les permissions du compte = celles de son profil + celles des rôles cochés (page Rôles et droits).</p>
              <div className="flex flex-wrap gap-x-4 gap-y-1">{droits.data.roles.filter((r) => r.code !== f.role).map((r) => (
                <label key={r.code} className="flex items-center gap-1.5 text-sm" title={r.description ?? undefined}>
                  <input type="checkbox" checked={f.roles.includes(r.code)} onChange={(e) => setF({ ...f, roles: e.target.checked ? [...f.roles, r.code] : f.roles.filter((x) => x !== r.code) })} />{r.libelle}</label>))}</div>
            </fieldset>}
            {edition === "nouveau" && <div className="col-span-2 space-y-1"><Label htmlFor="mdp">Mot de passe initial</Label>
              <Input id="mdp" type="password" autoComplete="new-password" minLength={minMdp(f.role)} value={f.motDePasse} onChange={(e) => setF({ ...f, motDePasse: e.target.value })} required />
              <p className="text-xs text-muted-foreground">{minMdp(f.role)} caractères minimum. Transmettez-le en main propre.</p></div>}
            {edition !== "nouveau" && edition && edition.id !== moi?.id && <label className="col-span-2 flex items-center gap-2 text-sm">
              <input type="checkbox" checked={f.actif} onChange={(e) => setF({ ...f, actif: e.target.checked })} />Compte actif (décocher supprime l&apos;accès web et le compte tablette)</label>}
          </form>
          <DialogFooter><Button variant="outline" onClick={() => setEdition(null)}>Annuler</Button>
            <Button type="submit" form="f-u" disabled={enregistrer.isPending}>{enregistrer.isPending ? "Enregistrement…" : edition === "nouveau" ? "Créer le compte" : "Enregistrer"}</Button></DialogFooter>
        </DialogContent>
      </Dialog>

      <Dialog open={!!mdp} onOpenChange={(o) => !o && setMdp(null)}>
        <DialogContent>
          <DialogHeader><DialogTitle>Nouveau mot de passe pour {mdp?.u.login}</DialogTitle>
            <DialogDescription>Ses sessions ouvertes sont fermées. Pour un chef d&apos;équipe ou un agent, le mot de passe de la tablette change aussi
              {mdp && tablette(mdp.u.role) ? " (code à 4 chiffres au moins)." : " (8 caractères au moins)."}</DialogDescription></DialogHeader>
          <div className="space-y-1"><Label htmlFor="nmdp">Mot de passe</Label>
            <Input id="nmdp" type="password" autoComplete="new-password" minLength={mdp ? minMdp(mdp.u.role) : 8} value={mdp?.v ?? ""} onChange={(e) => mdp && setMdp({ ...mdp, v: e.target.value })} /></div>
          <DialogFooter><Button variant="outline" onClick={() => setMdp(null)}>Annuler</Button>
            <Button disabled={!mdp || mdp.v.length < minMdp(mdp.u.role) || reinit.isPending} onClick={() => reinit.mutate()}>Réinitialiser le mot de passe</Button></DialogFooter>
        </DialogContent>
      </Dialog>

      <Dialog open={!!tabletteRecree} onOpenChange={(o) => !o && setTabletteRecree(null)}>
        <DialogContent>
          <DialogHeader><DialogTitle>Compte tablette {tabletteRecree?.utilisateur.login} recréé dans CSWeb</DialogTitle>
            <DialogDescription>Notez le code maintenant : il ne sera plus affiché. L&apos;agent se connecte à la tablette avec cet identifiant et ce code.</DialogDescription></DialogHeader>
          <div className="grid grid-cols-2 gap-4 rounded-md border p-4 text-center">
            <div><div className="text-xs text-muted-foreground">Identifiant</div><div className="font-mono text-2xl font-semibold">{tabletteRecree?.utilisateur.login}</div></div>
            <div><div className="text-xs text-muted-foreground">Code</div><div className="font-mono text-2xl font-semibold">{tabletteRecree?.motDePasse}</div></div>
          </div>
          <DialogFooter><Button onClick={() => setTabletteRecree(null)}>J&apos;ai noté le code</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}
