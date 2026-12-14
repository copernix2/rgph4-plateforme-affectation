"use client";

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus, Save, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, EnTete, Erreur, Vide, dateHeure } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import type { MatriceDroits, PermissionVue, RoleVue } from "@/lib/types";

const LIBELLES_ACTION: Record<string, string> = { ROLE_CREE: "Rôle créé", ROLE_MODIFIE: "Permissions modifiées", ROLE_SUPPRIME: "Rôle supprimé", ROLES_ATTRIBUES: "Rôles attribués à un compte" };

/** Matrice des droits (modèle KATS PRAPS-2) : une colonne par rôle, une ligne par permission, cocher = accorder. Le serveur vérifie à chaque requête. */
export default function PageDroits() {
  const qc = useQueryClient();
  const { rafraichirUtilisateur } = useAuth();
  const q = useQuery({ queryKey: ["droits"], queryFn: api.droits });
  // coches en cours de modification : rôle → permissions (absent = état du serveur) ; enregistré rôle par rôle
  const [coches, setCoches] = useState<Record<number, Set<string>>>({});
  const cochesDe = (r: RoleVue) => coches[r.id] ?? new Set(r.permissions);
  const [nouveau, setNouveau] = useState<{ code: string; libelle: string; description: string } | null>(null);
  const [confirmation, setConfirmation] = useState<{ role: RoleVue; permission: PermissionVue } | null>(null);
  const maj = async () => { await qc.invalidateQueries({ queryKey: ["droits"] }); await rafraichirUtilisateur(); };

  const enregistrer = useMutation({
    mutationFn: (r: RoleVue) => api.modifierRole(r.id, { libelle: r.libelle, description: r.description, permissions: [...cochesDe(r)] }),
    onSuccess: (r) => { toast.success(`Permissions du rôle ${r.libelle} enregistrées`); setCoches((c) => { const n = { ...c }; delete n[r.id]; return n; }); maj(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const creer = useMutation({
    mutationFn: () => api.creerRole({ code: nouveau!.code.trim().toUpperCase(), libelle: nouveau!.libelle.trim(), description: nouveau!.description || null, permissions: [] }),
    onSuccess: (r) => { toast.success(`Rôle ${r.libelle} créé : cochez ses permissions puis enregistrez`); setNouveau(null); maj(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const supprimer = useMutation({
    mutationFn: (r: RoleVue) => api.supprimerRole(r.id),
    onSuccess: () => { toast.success("Rôle supprimé"); maj(); },
    onError: (e) => toast.error(messageErreur(e)),
  });

  const domaines = useMemo(() => {
    const m = new Map<string, { libelle: string; permissions: PermissionVue[] }>();
    for (const p of q.data?.permissions ?? []) { if (!m.has(p.domaine)) m.set(p.domaine, { libelle: p.domaineLibelle, permissions: [] }); m.get(p.domaine)!.permissions.push(p); }
    return [...m.values()];
  }, [q.data]);
  const modifie = (r: RoleVue) => { const c = coches[r.id]; return !!c && (c.size !== r.permissions.length || r.permissions.some((p) => !c.has(p))); };
  const basculer = (r: RoleVue, p: PermissionVue, valeur: boolean) => {
    setCoches((c) => { const s = new Set(c[r.id] ?? r.permissions); if (valeur) s.add(p.code); else s.delete(p.code); return { ...c, [r.id]: s }; });
  };
  const demander = (r: RoleVue, p: PermissionVue, valeur: boolean) => {
    if (valeur && p.sensible) setConfirmation({ role: r, permission: p }); else basculer(r, p, valeur);
  };

  if (q.error) return <Erreur erreur={q.error} />;
  if (!q.data) return <Chargement />;
  const d: MatriceDroits = q.data;
  return (
    <>
      <EnTete titre="Rôles et droits" description="Chaque rôle reçoit les permissions cochées ; le serveur les vérifie à chaque requête. Un compte cumule les permissions de son profil et de ses rôles supplémentaires (page Comptes et profils). Un changement s'applique à la prochaine requête de chaque compte."
        actions={<Button onClick={() => setNouveau({ code: "", libelle: "", description: "" })}><Plus className="size-4" />Créer un rôle</Button>} />
      <Card>
        <CardHeader><CardTitle className="text-base">Matrice des permissions</CardTitle>
          <CardDescription>Cocher accorde, décocher retire. <Badge variant="outline" className="ms-1">sensible</Badge> = confirmation demandée ; <Badge variant="secondary" className="ms-1">verrouillée</Badge> = gardée par l&apos;Administrateur.</CardDescription></CardHeader>
        <CardContent className="overflow-x-auto">
          <Table>
            <TableHeader><TableRow><TableHead className="sticky left-0 z-20 min-w-64 border-e bg-card">Permission</TableHead>
              {d.roles.map((r) => <TableHead key={r.id} className="text-center align-bottom">
                <div className="font-medium">{r.libelle}</div>
                <div className="text-xs font-normal text-muted-foreground">{r.code}{r.systeme ? " · système" : ""} · {r.comptes} compte(s)</div>
                <div className="mt-1 flex justify-center gap-1">
                  <Button size="sm" variant={modifie(r) ? "default" : "outline"} disabled={!modifie(r) || enregistrer.isPending} onClick={() => enregistrer.mutate(r)} title="Enregistrer les permissions de ce rôle"><Save className="size-3.5" /></Button>
                  {!r.systeme && <Button size="sm" variant="ghost" className="text-destructive" disabled={r.comptes > 0 || supprimer.isPending} title={r.comptes > 0 ? "Retirez d'abord ce rôle des comptes" : "Supprimer le rôle"} onClick={() => { if (confirm(`Supprimer le rôle ${r.libelle} ?`)) supprimer.mutate(r); }}><Trash2 className="size-3.5" /></Button>}
                </div></TableHead>)}
            </TableRow></TableHeader>
            <TableBody>
              {domaines.map((dom) => (<>
                <TableRow key={"d-" + dom.libelle} className="bg-muted/50"><TableCell colSpan={d.roles.length + 1} className="text-xs font-semibold uppercase tracking-wide"><span className="sticky left-2">{dom.libelle}</span></TableCell></TableRow>
                {dom.permissions.map((p) => (
                  <TableRow key={p.code}>
                    <TableCell className="sticky left-0 z-10 min-w-64 border-e bg-card"><div>{p.libelle}</div><div className="font-mono text-xs text-muted-foreground">{p.code}{p.sensible && <Badge variant="outline" className="ms-1">sensible</Badge>}{p.verrouillee && <Badge variant="secondary" className="ms-1">verrouillée</Badge>}</div></TableCell>
                    {d.roles.map((r) => {
                      const verrou = p.verrouillee && r.code === "ADMIN";
                      return <TableCell key={r.id} className="text-center">
                        <input type="checkbox" aria-label={`${p.code} pour ${r.libelle}`} disabled={verrou} checked={cochesDe(r).has(p.code)} onChange={(e) => demander(r, p, e.target.checked)} />
                      </TableCell>; })}
                  </TableRow>))}
              </>))}
            </TableBody>
          </Table>
        </CardContent>
      </Card>

      <Card>
        <CardHeader><CardTitle className="text-base">Journal des changements de droits</CardTitle><CardDescription>Qui a changé quoi, et quand : permissions des rôles, rôles créés ou supprimés, rôles attribués aux comptes.</CardDescription></CardHeader>
        <CardContent>
          {d.journal.length === 0 ? <Vide>Aucun changement enregistré.</Vide> : <Table>
            <TableHeader><TableRow><TableHead>Date</TableHead><TableHead>Par</TableHead><TableHead>Changement</TableHead><TableHead>Rôle ou compte</TableHead><TableHead>Détails</TableHead></TableRow></TableHeader>
            <TableBody>{d.journal.map((j, i) => (
              <TableRow key={i}><TableCell className="whitespace-nowrap">{dateHeure(j.date)}</TableCell><TableCell>{j.par ?? "—"}</TableCell>
                <TableCell>{LIBELLES_ACTION[j.action] ?? j.action}</TableCell><TableCell className="font-mono text-xs">{j.cible ?? "—"}</TableCell>
                <TableCell className="text-xs text-muted-foreground">{details(j.details)}</TableCell></TableRow>))}
            </TableBody></Table>}
        </CardContent>
      </Card>

      <Dialog open={!!nouveau} onOpenChange={(o) => !o && setNouveau(null)}>
        <DialogContent>
          <DialogHeader><DialogTitle>Créer un rôle</DialogTitle><DialogDescription>Le rôle est créé sans permission : cochez-les ensuite dans la matrice, puis attribuez-le aux comptes.</DialogDescription></DialogHeader>
          <form id="f-role" className="space-y-3" onSubmit={(e) => { e.preventDefault(); creer.mutate(); }}>
            <div className="space-y-1"><Label htmlFor="code">Code</Label><Input id="code" value={nouveau?.code ?? ""} onChange={(e) => nouveau && setNouveau({ ...nouveau, code: e.target.value.toUpperCase() })} required pattern="[A-Z0-9_]{2,40}" placeholder="COORDONNATEUR" /><p className="text-xs text-muted-foreground">Majuscules, chiffres et _ ; sert dans le fichier d&apos;import des comptes (colonne profil : PROFIL,ROLE1,ROLE2).</p></div>
            <div className="space-y-1"><Label htmlFor="lib">Libellé</Label><Input id="lib" value={nouveau?.libelle ?? ""} onChange={(e) => nouveau && setNouveau({ ...nouveau, libelle: e.target.value })} required maxLength={80} /></div>
            <div className="space-y-1"><Label htmlFor="desc">Description</Label><Input id="desc" value={nouveau?.description ?? ""} onChange={(e) => nouveau && setNouveau({ ...nouveau, description: e.target.value })} /></div>
          </form>
          <DialogFooter><Button variant="outline" onClick={() => setNouveau(null)}>Annuler</Button><Button type="submit" form="f-role" disabled={creer.isPending}>Créer le rôle</Button></DialogFooter>
        </DialogContent>
      </Dialog>

      <Dialog open={!!confirmation} onOpenChange={(o) => !o && setConfirmation(null)}>
        <DialogContent>
          <DialogHeader><DialogTitle>Permission sensible</DialogTitle>
            <DialogDescription>Accorder « {confirmation?.permission.libelle} » au rôle {confirmation?.role.libelle} ? Elle prend effet à l&apos;enregistrement de la colonne.</DialogDescription></DialogHeader>
          <DialogFooter><Button variant="outline" onClick={() => setConfirmation(null)}>Annuler</Button>
            <Button onClick={() => { if (confirmation) basculer(confirmation.role, confirmation.permission, true); setConfirmation(null); }}>Accorder</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}

function details(d?: Record<string, unknown>): string {
  if (!d) return "";
  return Object.entries(d).filter(([, v]) => v !== null && v !== undefined && !(Array.isArray(v) && v.length === 0))
    .map(([k, v]) => `${k} : ${Array.isArray(v) ? v.join(", ") : String(v)}`).join(" · ");
}
