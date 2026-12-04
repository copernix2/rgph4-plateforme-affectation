"use client";

import { use, useState } from "react";
import { useRouter } from "next/navigation";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ArrowLeftRight, KeyRound, Pencil, Trash2, UserMinus, UserPlus } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Chargement, dateHeure, EnTete, Erreur, nombre, Statut, Vide } from "@/components/commun/commun";
import { DialogueAgent, DialogueComptes, libelleZone, nomComplet, SelecteurAgents } from "@/components/commun/equipes";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import { LIBELLES_PHASE, LIBELLES_ROLE, type AgentTerrain, type CompteGenere, type Membre } from "@/lib/types";
import { VisitesEquipe } from "@/components/commun/visites";

export default function DetailEquipe({ params }: { params: Promise<{ id: string }> }) {
  const id = Number(use(params).id);
  const { a } = useAuth();
  // l'administrateur crée, supprime et change de phase les équipes ; les coordonnateurs y ajoutent ou retirent des agents
  const admin = a("ADMIN");
  const gerer = a("ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL");
  const voitMdp = a("ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL");
  const router = useRouter();
  const qc = useQueryClient();
  const e = useQuery({ queryKey: ["equipe", id], queryFn: () => api.equipe(id) });
  const membres = useQuery({ queryKey: ["membres", id], queryFn: () => api.membres(id) });
  const agents = useQuery({ queryKey: ["avancement-agents", id], queryFn: () => api.avancementAgents(id) });
  const pz = useQuery({ queryKey: ["pre-zd", { equipeId: id }], queryFn: () => api.preZd({ equipeId: id }) });
  const man = useQuery({ queryKey: ["manifeste", id], queryFn: () => api.manifeste(id) });
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const districts = useQuery({ queryKey: ["districts"], queryFn: () => api.districts() });
  const [membre, setMembre] = useState<Membre | null>(null);
  const [ajout, setAjout] = useState(false);
  const [suppression, setSuppression] = useState(false);
  const [changePhase, setChangePhase] = useState(false);
  const [comptes, setComptes] = useState<{ titre: string; c: CompteGenere[] } | null>(null);
  const rafraichir = () => { ["equipe", "membres", "equipes", "agents-terrain", "avancement-agents", "manifeste"].forEach((k) => qc.invalidateQueries({ queryKey: [k] })); };
  const supprimer = useMutation({
    mutationFn: () => api.supprimerEquipe(id),
    onSuccess: () => { toast.success(`Équipe ${e.data?.code} supprimée : ses membres sont de nouveau disponibles dans le vivier`); rafraichir(); router.push("/equipes"); },
    onError: (x) => toast.error(messageErreur(x)),
  });
  const phase = useMutation({
    mutationFn: (p: number) => api.modifierEquipe(id, { regionCode: e.data?.regionCode, districtCode: e.data?.districtCode, phase: p }),
    onSuccess: (x) => { toast.success(`Équipe ${x.code} passée en phase ${LIBELLES_PHASE[x.phase]?.toLowerCase() ?? x.phase} : nouveaux identifiants et mots de passe dans le tableau des membres`); setChangePhase(false); rafraichir(); },
    onError: (x) => toast.error(messageErreur(x)),
  });
  if (e.error) return <Erreur erreur={e.error} />;
  if (!e.data) return <Chargement />;
  const eq = e.data;
  const occupee = eq.communes.length > 0 || eq.nbPreZd > 0;
  return (
    <>
      <EnTete titre={`${eq.code} · ${eq.nom}`}
        description={`${LIBELLES_PHASE[eq.phase] ?? ""} · zone : ${libelleZone(eq.regionCode, eq.districtCode, regions.data, districts.data)} · chef : ${eq.chef ?? "non désigné"} · ${eq.nbAgents} agents · communes : ${eq.communes.join(", ") || "aucune"}`}
        actions={gerer && <>
          <Button variant="outline" onClick={() => setAjout(true)}><UserPlus className="size-4" />Ajouter des agents</Button>
          {admin && <Button variant="outline" onClick={() => setChangePhase(true)}><ArrowLeftRight className="size-4" />Passer en {eq.phase === 1 ? "formation" : "terrain"}</Button>}
          {admin && <Button variant="outline" className="text-destructive" onClick={() => setSuppression(true)}><Trash2 className="size-4" />Supprimer l&apos;équipe</Button>}</>} />
      <Card><CardHeader className="flex flex-row flex-wrap items-start justify-between gap-2"><div className="space-y-1.5"><CardTitle className="text-base">Membres</CardTitle><CardDescription>Cliquez sur un membre pour voir son détail, modifier ses coordonnées, lui donner un nouveau mot de passe ou le retirer de l&apos;équipe.</CardDescription></div>
        {voitMdp && membres.data && membres.data.length > 0 && <BoutonExport nomFichier={`comptes_tablette_${eq.code}`} colonnes={["Rôle", "Nom", "Prénom", "Téléphone", "Identifiant", "Mot de passe"]}
          lignes={() => membres.data!.map((x) => [LIBELLES_ROLE[x.role], x.nom, x.prenom, x.telephone, x.login, x.motDePasse ?? ""])} />}</CardHeader><CardContent>
        {membres.error ? <Erreur erreur={membres.error} /> : !membres.data ? <Chargement /> : membres.data.length === 0 ? <Vide>Aucun membre.</Vide> : (
          <div className="overflow-x-auto"><Table><TableHeader><TableRow><TableHead>Identifiant</TableHead>{voitMdp && <TableHead>Mot de passe</TableHead>}<TableHead>Rôle</TableHead><TableHead>Nom</TableHead><TableHead>Téléphone</TableHead>
            <TableHead>Compte CSWeb</TableHead><TableHead className="text-right">Îlots</TableHead><TableHead>Dernière connexion</TableHead></TableRow></TableHeader>
            <TableBody>{membres.data.map((m) => (
              <TableRow key={m.utilisateurId} className="cursor-pointer" onClick={() => setMembre(m)} tabIndex={0} onKeyDown={(k) => { if (k.key === "Enter") setMembre(m); }}>
                <TableCell className="font-mono font-medium">{m.login}</TableCell>
                {voitMdp && <TableCell className="font-mono">{m.motDePasse ?? <span className="font-sans text-xs text-muted-foreground" title="Compte créé avant la conservation des codes : donnez un nouveau mot de passe">non conservé</span>}</TableCell>}
                <TableCell>{m.role === "CHEF_EQUIPE" ? <Badge>{LIBELLES_ROLE[m.role]}</Badge> : LIBELLES_ROLE[m.role]}</TableCell>
                <TableCell className="text-primary underline-offset-4 hover:underline">{nomComplet(m)}</TableCell><TableCell>{m.telephone ?? "—"}</TableCell>
                <TableCell>{m.cswebErreur ? <span className="text-xs text-destructive">en erreur</span> : m.cswebSynchroLe ? <Badge variant="secondary">créé</Badge> : <span className="text-xs text-muted-foreground">non synchronisé</span>}</TableCell>
                <TableCell className="text-right tabular-nums">{m.nbIlots}</TableCell><TableCell>{dateHeure(m.derniereConnexion)}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>)}
      </CardContent></Card>
      <Card><CardHeader><CardTitle className="text-base">Avancement des agents</CardTitle></CardHeader><CardContent>
        {!agents.data ? <Chargement /> : agents.data.length === 0 ? <Vide>Aucun agent dans cette équipe.</Vide> : (
          <Table><TableHeader><TableRow><TableHead>Agent</TableHead><TableHead className="text-right">Îlots</TableHead><TableHead className="text-right">Terminés</TableHead>
            <TableHead className="text-right">Structures</TableHead><TableHead className="text-right">Ménages</TableHead><TableHead className="text-right">Mén./jour</TableHead><TableHead>Dernière synchro</TableHead></TableRow></TableHeader>
            <TableBody>{agents.data.map((x) => (
              <TableRow key={x.agentId}><TableCell>{x.nom} <span className="text-muted-foreground">({x.login})</span></TableCell>
                <TableCell className="text-right tabular-nums">{x.nbIlots}</TableCell><TableCell className="text-right tabular-nums">{x.ilotsTermines}</TableCell>
                <TableCell className="text-right tabular-nums">{nombre(x.structures)}</TableCell><TableCell className="text-right tabular-nums">{nombre(x.menages)}</TableCell>
                <TableCell className="text-right tabular-nums">{x.menagesParJour != null ? x.menagesParJour.toLocaleString("fr-FR") : "—"}</TableCell>
                <TableCell>{dateHeure(x.derniereSynchro)}</TableCell></TableRow>))}
            </TableBody></Table>)}
      </CardContent></Card>
      <Card><CardHeader><CardTitle className="text-base">Pré-ZD de l&apos;équipe</CardTitle></CardHeader><CardContent>
        {!pz.data ? <Chargement /> : pz.data.length === 0 ? <Vide>Aucune pré-ZD affectée.</Vide> : (
          <Table><TableHeader><TableRow><TableHead>Pré-ZD</TableHead><TableHead>Commune</TableHead><TableHead>Statut</TableHead>
            <TableHead className="text-right">Îlots affectés</TableHead><TableHead className="text-right">Terminés</TableHead><TableHead>Raster publié</TableHead></TableRow></TableHeader>
            <TableBody>{pz.data.map((p) => (
              <TableRow key={p.code}><TableCell className="font-medium">{p.code}</TableCell><TableCell>{p.communeNom}</TableCell><TableCell><Statut valeur={p.statut} /></TableCell>
                <TableCell className="text-right tabular-nums">{p.nbIlotsAffectes} / {p.nbIlots}</TableCell><TableCell className="text-right tabular-nums">{p.nbIlotsTermines}</TableCell>
                <TableCell>{p.versionRaster ? `v${String(p.versionRaster).padStart(2, "0")}` : <span className="text-destructive">Aucun</span>}</TableCell></TableRow>))}
            </TableBody></Table>)}
      </CardContent></Card>
      <VisitesEquipe equipeId={id} preZd={pz.data ?? []} />
      <Card><CardHeader><CardTitle className="text-base">Manifeste de l&apos;équipe</CardTitle>
        <CardDescription>Fichier lu par l&apos;application CSPro du chef d&apos;équipe dans CSWeb (RGPH4/equipes/{eq.univers}/manifest.json). L&apos;univers de synchronisation <b className="font-mono">{eq.univers}</b> (phase + numéro d&apos;équipe) est la clé commune à tous les dictionnaires sur la tablette et le dossier de tout ce qui part vers l&apos;équipe.</CardDescription></CardHeader>
        <CardContent>{man.data ? <pre className="max-h-96 overflow-auto rounded-md bg-muted p-3 text-xs">{JSON.stringify(man.data, null, 2)}</pre> : <Chargement lignes={2} />}</CardContent></Card>

      <DetailMembre equipeId={id} membre={membre} gerer={gerer} voitMdp={voitMdp} onClose={() => setMembre(null)} onChange={rafraichir}
        onCompte={(c) => setComptes({ titre: `Nouveau mot de passe de ${nomComplet(c)}`, c: [c] })} />
      <DialogueAjout equipeId={id} ouvert={ajout} onOpenChange={setAjout} onAjoutes={(c) => { rafraichir(); setComptes({ titre: `Équipe ${eq.code} : nouveaux comptes tablette`, c }); }} />
      <DialogueComptes titre={comptes?.titre ?? ""} comptes={comptes?.c ?? null} onClose={() => setComptes(null)} />
      <Dialog open={changePhase} onOpenChange={setChangePhase}>
        <DialogContent>
          <DialogHeader><DialogTitle>Passer l&apos;équipe {eq.code} en {eq.phase === 1 ? "formation" : "terrain"} ?</DialogTitle>
            <DialogDescription>Les identifiants de tablette changent de premier chiffre ({eq.phase}{eq.code.replace(/\D/g, "").padStart(3, "0").slice(-3)}YY devient {eq.phase === 1 ? 0 : 1}{eq.code.replace(/\D/g, "").padStart(3, "0").slice(-3)}YY) et
              chaque membre reçoit un nouveau mot de passe à 4 chiffres, visible ensuite dans le tableau. Les anciens comptes CSWeb sont supprimés.
              Refusé si un agent a déjà des îlots.</DialogDescription></DialogHeader>
          <DialogFooter><Button variant="outline" onClick={() => setChangePhase(false)}>Annuler</Button>
            <Button disabled={phase.isPending} onClick={() => phase.mutate(eq.phase === 1 ? 0 : 1)}>{phase.isPending ? "Changement…" : `Passer en ${eq.phase === 1 ? "formation" : "terrain"}`}</Button></DialogFooter>
        </DialogContent>
      </Dialog>
      <Dialog open={suppression} onOpenChange={setSuppression}>
        <DialogContent>
          <DialogHeader><DialogTitle>Supprimer l&apos;équipe {eq.code} · {eq.nom} ?</DialogTitle>
            <DialogDescription>{occupee
              ? `L'équipe a encore ${eq.communes.length} commune(s) et ${eq.nbPreZd} pré-ZD affectées : retirez-les d'abord dans « Communes → équipes ».`
              : `Les ${membres.data?.length ?? 0} comptes tablette de l'équipe seront supprimés (plateforme et CSWeb) et les personnes redeviendront disponibles dans le vivier.`}</DialogDescription></DialogHeader>
          <DialogFooter><Button variant="outline" onClick={() => setSuppression(false)}>Annuler</Button>
            <Button variant="destructive" disabled={occupee || supprimer.isPending} onClick={() => supprimer.mutate()}>{supprimer.isPending ? "Suppression…" : `Supprimer l'équipe ${eq.code}`}</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}

/** Détail d'un membre : identité, compte tablette, activité ; actions de gestion. */
function DetailMembre({ equipeId, membre, gerer, voitMdp, onClose, onChange, onCompte }: {
  equipeId: number; membre: Membre | null; gerer: boolean; voitMdp: boolean; onClose: () => void; onChange: () => void; onCompte: (c: CompteGenere) => void;
}) {
  const [edition, setEdition] = useState<AgentTerrain | null>(null);
  const [retrait, setRetrait] = useState(false);
  const vivier = useQuery({ queryKey: ["agents-terrain"], queryFn: () => api.agentsTerrain(), enabled: !!membre && gerer });
  const mdp = useMutation({
    mutationFn: (m: Membre) => api.recreerCompteTablette(m.utilisateurId),
    onSuccess: (r, m) => { onChange(); onCompte({ utilisateurId: m.utilisateurId, login: m.login, motDePasse: r.motDePasse, role: m.role, nom: m.nom, prenom: m.prenom, telephone: m.telephone }); },
    onError: (x) => toast.error(messageErreur(x)),
  });
  const retirer = useMutation({
    mutationFn: (m: Membre) => api.retirerMembre(equipeId, m.utilisateurId),
    onSuccess: (_, m) => { toast.success(`${nomComplet(m)} retiré de l'équipe et remis dans le vivier`); setRetrait(false); onClose(); onChange(); },
    onError: (x) => toast.error(messageErreur(x)),
  });
  const m = membre;
  const fiche = m && vivier.data?.find((x) => x.utilisateurId === m.utilisateurId);
  const ligne = (l: string, v: React.ReactNode) => <div className="grid grid-cols-[9rem_1fr] gap-2 py-1.5 text-sm"><dt className="text-muted-foreground">{l}</dt><dd>{v}</dd></div>;
  return (
    <>
      <Sheet open={!!m} onOpenChange={(o) => { if (!o) onClose(); }}>
        <SheetContent className="overflow-y-auto">
          {m && <>
            <SheetHeader><SheetTitle>{nomComplet(m)}</SheetTitle><SheetDescription>{LIBELLES_ROLE[m.role]} · identifiant <span className="font-mono">{m.login}</span></SheetDescription></SheetHeader>
            <dl className="divide-y px-4">
              {ligne("Identifiant tablette", <span className="font-mono font-medium">{m.login}</span>)}
              {voitMdp && ligne("Mot de passe tablette", m.motDePasse ? <span className="font-mono font-medium">{m.motDePasse}</span> : <span className="text-muted-foreground">non conservé : donnez un nouveau mot de passe</span>)}
              {ligne("Rôle", LIBELLES_ROLE[m.role])}
              {ligne("Téléphone", m.telephone ?? "—")}
              {ligne("Email", m.email ?? "—")}
              {ligne("Compte CSWeb", m.cswebErreur ? <span className="text-destructive">{m.cswebErreur}</span> : m.cswebSynchroLe ? `créé le ${dateHeure(m.cswebSynchroLe)}` : "non synchronisé")}
              {ligne("Îlots affectés", m.nbIlots)}
              {ligne("Dernière connexion", dateHeure(m.derniereConnexion))}
              {ligne("Membre depuis", dateHeure(m.creeLe))}
            </dl>
            {gerer && <div className="flex flex-col gap-2 p-4">
              <Button variant="outline" disabled={!fiche} onClick={() => fiche && setEdition(fiche)}><Pencil className="size-4" />Modifier les coordonnées</Button>
              <Button variant="outline" disabled={mdp.isPending} onClick={() => mdp.mutate(m)}><KeyRound className="size-4" />{mdp.isPending ? "Création…" : "Nouveau mot de passe (4 chiffres)"}</Button>
              {m.role !== "CHEF_EQUIPE" && <Button variant="outline" className="text-destructive" onClick={() => setRetrait(true)}><UserMinus className="size-4" />Retirer de l&apos;équipe</Button>}
              {m.role === "CHEF_EQUIPE" && <p className="text-xs text-muted-foreground">Le chef donne son nom à l&apos;équipe : pour changer de chef, supprimez l&apos;équipe et recomposez-la.</p>}
            </div>}
          </>}
        </SheetContent>
      </Sheet>
      <DialogueAgent ouvert={!!edition} agent={edition} onOpenChange={(o) => { if (!o) { setEdition(null); onClose(); onChange(); } }} />
      <Dialog open={retrait} onOpenChange={setRetrait}>
        <DialogContent>
          <DialogHeader><DialogTitle>Retirer {m ? nomComplet(m) : ""} de l&apos;équipe ?</DialogTitle>
            <DialogDescription>Son compte tablette {m?.login} est supprimé (plateforme et CSWeb) et la personne redevient disponible dans le vivier. Un agent qui a encore des îlots ne peut pas être retiré.</DialogDescription></DialogHeader>
          <DialogFooter><Button variant="outline" onClick={() => setRetrait(false)}>Annuler</Button>
            <Button variant="destructive" disabled={retirer.isPending} onClick={() => m && retirer.mutate(m)}>Retirer {m ? nomComplet(m) : ""}</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}

function DialogueAjout({ equipeId, ouvert, onOpenChange, onAjoutes }: { equipeId: number; ouvert: boolean; onOpenChange: (o: boolean) => void; onAjoutes: (c: CompteGenere[]) => void }) {
  const dispo = useQuery({ queryKey: ["agents-terrain", "disponibles"], queryFn: () => api.agentsTerrain(true), enabled: ouvert });
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const districts = useQuery({ queryKey: ["districts"], queryFn: () => api.districts() });
  const [choisis, setChoisis] = useState<number[]>([]);
  const m = useMutation({
    mutationFn: () => api.ajouterMembres(equipeId, choisis),
    onSuccess: (r) => { toast.success(`${r.comptes.length} agent(s) ajouté(s) à l'équipe ${r.equipe.code}`); setChoisis([]); onOpenChange(false); onAjoutes(r.comptes); },
    onError: (x) => toast.error(messageErreur(x)),
  });
  return (
    <Dialog open={ouvert} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader><DialogTitle>Ajouter des agents à l&apos;équipe</DialogTitle><DialogDescription>Les identifiants suivent les numéros déjà attribués dans l&apos;équipe.</DialogDescription></DialogHeader>
        {!dispo.data ? <Chargement lignes={2} /> : <SelecteurAgents agents={dispo.data} multiple choisis={choisis} onChange={setChoisis} regions={regions.data} districts={districts.data} />}
        <DialogFooter><Button variant="outline" onClick={() => onOpenChange(false)}>Annuler</Button>
          <Button disabled={!choisis.length || m.isPending} onClick={() => m.mutate()}>{m.isPending ? "Ajout…" : `Ajouter ${choisis.length} agent${choisis.length > 1 ? "s" : ""}`}</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
