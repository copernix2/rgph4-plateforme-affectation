"use client";

import Link from "next/link";
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Archive, Pencil, Plus, Trash2, Upload, UserPlus } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Card, CardContent } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { Chargement, Choix, EnTete, Erreur, Vide } from "@/components/commun/commun";
import { DialogueAgent, DialogueComptes, libelleZone, nomComplet, NoteQcm, parNoteQcm, SelecteurAgents } from "@/components/commun/equipes";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import { LIBELLES_PHASE, LIBELLES_ROLE, type AgentTerrain, type CompteGenere } from "@/lib/types";
import { DialogueCloturePhase } from "@/components/commun/cloture-phase";
import { usePhaseParDefaut } from "@/lib/parametres";

export default function PageEquipes() {
  const { peut } = useAuth();
  // l'administrateur gère les équipes (phase, clôture) ; les coordonnateurs tiennent le vivier et créent les équipes de leur territoire
  const admin = peut("equipes.gerer");
  const composer = peut("equipes.gerer", "equipes.composer");
  const gerer = peut("membres.gerer", "vivier.gerer");
  const q = useQuery({ queryKey: ["equipes"], queryFn: api.equipes });
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const districts = useQuery({ queryKey: ["districts"], queryFn: () => api.districts() });
  const vivier = useQuery({ queryKey: ["agents-terrain"], queryFn: () => api.agentsTerrain(), enabled: gerer });
  const phaseDefaut = usePhaseParDefaut();
  const [phaseChoisie, setPhase] = useState<string | null>(null);
  const phase = phaseChoisie ?? phaseDefaut;
  const [creation, setCreation] = useState(false);
  const [agent, setAgent] = useState<{ ouvert: boolean; a: AgentTerrain | null }>({ ouvert: false, a: null });
  const [comptes, setComptes] = useState<{ titre: string; c: CompteGenere[] } | null>(null);
  const [cloture, setCloture] = useState(false);
  const nbFormation = (q.data ?? []).filter((e) => e.phase === 0).length;
  const equipesVisibles = (q.data ?? []).filter((e) => !phase || String(e.phase) === phase);
  const nbDisponibles = (vivier.data ?? []).filter((x) => x.disponible).length;

  const tableEquipes = (
    <Card><CardContent className="space-y-3">
      <Choix value={phase} onChange={setPhase} aria-label="Phase"><option value="">Formation et terrain</option><option value="0">Formation (Z = 0)</option><option value="1">Terrain (Z = 1)</option></Choix>
      {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : q.data.length === 0 ? <Vide>Aucune équipe. Ajoutez des agents au vivier puis créez la première équipe en choisissant son chef et ses agents.</Vide> : (
        <div className="overflow-x-auto"><Table>
          <TableHeader><TableRow><TableHead>Code</TableHead><TableHead>Phase</TableHead><TableHead title="Univers de synchronisation CSPro : phase + numéro d'équipe">Univers</TableHead><TableHead>Équipe (chef)</TableHead><TableHead>Zone</TableHead>
            <TableHead className="text-right">Agents</TableHead><TableHead>Communes</TableHead><TableHead className="text-right">Pré-ZD</TableHead><TableHead>État</TableHead></TableRow></TableHeader>
          <TableBody>{equipesVisibles.map((e) => (
            <TableRow key={e.id}>
              <TableCell className="font-medium"><Link className="text-primary underline-offset-4 hover:underline" href={`/equipes/${e.id}`}>{e.code}</Link></TableCell>
              <TableCell><Badge variant={e.phase === 1 ? "secondary" : "outline"}>{LIBELLES_PHASE[e.phase] ?? e.phase}</Badge></TableCell>
              <TableCell className="font-mono">{e.univers}</TableCell>
              <TableCell><Link className="hover:underline underline-offset-4" href={`/equipes/${e.id}`}>{e.nom}</Link>{!e.chef && <span className="ms-2 text-xs text-destructive">sans chef</span>}</TableCell>
              <TableCell>{libelleZone(e.regionCode, e.districtCode, regions.data, districts.data)}</TableCell>
              <TableCell className="text-right tabular-nums">{e.nbAgents}</TableCell>
              <TableCell>{e.communes.join(", ") || "—"}</TableCell>
              <TableCell className="text-right tabular-nums">{e.nbPreZd}</TableCell>
              <TableCell>{e.actif ? <Badge variant="secondary">Active</Badge> : <Badge variant="outline">Désactivée</Badge>}</TableCell>
            </TableRow>))}
          </TableBody>
        </Table></div>
      )}
    </CardContent></Card>
  );

  return (
    <>
      <EnTete titre="Équipes" description="On constitue d'abord le vivier des agents (import ou saisie), puis on crée chaque équipe en choisissant son chef et ses agents. Le code, le nom (celui du chef), les identifiants tablette et les mots de passe à 4 chiffres sont attribués automatiquement."
        actions={gerer && <>
          {admin && <PhaseParDefaut />}
          <Button asChild variant="outline"><Link href="/equipes/import"><Upload className="size-4" />Importer agents et équipes</Link></Button>
          <Button variant="outline" onClick={() => setAgent({ ouvert: true, a: null })}><UserPlus className="size-4" />Ajouter un agent</Button>
          {admin && nbFormation > 0 && <Button variant="outline" onClick={() => setCloture(true)}><Archive className="size-4" />Clore la phase 0</Button>}
          {composer && <Button onClick={() => setCreation(true)}><Plus className="size-4" />Créer une équipe</Button>}</>} />
      {gerer ? (
        <Tabs defaultValue="equipes">
          <TabsList><TabsTrigger value="equipes">Équipes{q.data ? ` (${equipesVisibles.length})` : ""}</TabsTrigger>
            <TabsTrigger value="vivier" title="Personnes du vivier qui ne sont dans aucune équipe">Vivier des agents{vivier.data ? ` (${nbDisponibles} disponible${nbDisponibles > 1 ? "s" : ""})` : ""}</TabsTrigger></TabsList>
          <TabsContent value="equipes">{tableEquipes}</TabsContent>
          <TabsContent value="vivier"><Vivier onModifier={(x) => setAgent({ ouvert: true, a: x })} /></TabsContent>
        </Tabs>
      ) : tableEquipes}
      <DialogueAgent ouvert={agent.ouvert} agent={agent.a} onOpenChange={(o) => setAgent({ ouvert: o, a: o ? agent.a : null })} />
      <DialogueCreation ouvert={creation} onOpenChange={setCreation} onCree={(t, c) => setComptes({ titre: t, c })} />
      {admin && <DialogueCloturePhase ouvert={cloture} onOpenChange={setCloture} />}
      <DialogueComptes titre={comptes?.titre ?? ""} comptes={comptes?.c ?? null} onClose={() => setComptes(null)} />
    </>
  );
}

/** Réglage de l'administrateur : phase proposée d'office (création d'équipe, filtres des équipes et du tableau de bord). */
function PhaseParDefaut() {
  const qc = useQueryClient();
  const phase = usePhaseParDefaut();
  const changer = useMutation({
    mutationFn: (v: string) => api.changerPhaseParDefaut(Number(v)),
    onSuccess: (r) => { qc.setQueryData(["parametres"], r); toast.success(`Phase par défaut : ${r.phaseParDefautLibelle.toLowerCase()}`); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  return (
    <div className="flex items-center gap-2">
      <Label htmlFor="phase-defaut" className="whitespace-nowrap text-sm font-normal text-muted-foreground">Phase par défaut</Label>
      <Choix id="phase-defaut" value={phase} onChange={(v) => changer.mutate(v)} disabled={changer.isPending}
        title="Phase proposée d'office à la création d'une équipe et dans les filtres (équipes, tableau de bord)">
        <option value="1">Terrain (Z = 1)</option><option value="0">Formation (Z = 0)</option></Choix>
    </div>
  );
}

/** Personnes importées ou saisies : disponibles, ou membres d'une équipe. */
function Vivier({ onModifier }: { onModifier: (a: AgentTerrain) => void }) {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["agents-terrain"], queryFn: () => api.agentsTerrain() });
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const districts = useQuery({ queryKey: ["districts"], queryFn: () => api.districts() });
  const [etat, setEtat] = useState("disponibles");
  const [texte, setTexte] = useState("");
  const [tri, setTri] = useState("note");
  const [aSupprimer, setASupprimer] = useState<AgentTerrain | null>(null);
  const suppr = useMutation({
    mutationFn: (x: AgentTerrain) => api.supprimerAgentTerrain(x.id),
    onSuccess: (_, x) => { toast.success(`${nomComplet(x)} retiré du vivier`); setASupprimer(null); qc.invalidateQueries({ queryKey: ["agents-terrain"] }); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const liste = (q.data ?? []).filter((x) => etat === "tous" || (etat === "disponibles" ? x.disponible : !x.disponible))
    .filter((x) => !texte || `${x.nom} ${x.prenom ?? ""} ${x.telephone ?? ""} ${x.login ?? ""} ${x.equipeCode ?? ""} ${x.matricule ?? ""}`.toLowerCase().includes(texte.toLowerCase()))
    .sort(tri === "note" ? parNoteQcm : (a, b) => nomComplet(a).localeCompare(nomComplet(b), "fr"));
  const nbDispo = (q.data ?? []).filter((x) => x.disponible).length;
  return (
    <Card><CardContent className="space-y-3">
      <div className="flex flex-wrap gap-2">
        <Choix value={etat} onChange={setEtat} aria-label="Disponibilité"><option value="disponibles">Disponibles ({nbDispo})</option><option value="membres">Membres d&apos;une équipe ({(q.data?.length ?? 0) - nbDispo})</option><option value="tous">Tous ({q.data?.length ?? 0})</option></Choix>
        <Input placeholder="Nom, téléphone, matricule, identifiant, équipe" value={texte} onChange={(e) => setTexte(e.target.value)} className="max-w-xs" aria-label="Rechercher dans le vivier" />
        <Choix value={tri} onChange={setTri} aria-label="Ordre du vivier"><option value="note">Par note QCM (meilleure d&apos;abord)</option><option value="nom">Par nom</option></Choix>
      </div>
      {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : liste.length === 0 ? <Vide>{q.data.length === 0 ? "Le vivier est vide : importez la liste des agents recrutés ou ajoutez-les un par un." : "Aucune personne ne correspond aux filtres."}</Vide> : (
        <div className="overflow-x-auto"><Table>
          <TableHeader><TableRow><TableHead>Nom</TableHead><TableHead>Matricule</TableHead><TableHead>Note QCM</TableHead><TableHead>Téléphone</TableHead><TableHead>Zone</TableHead><TableHead>Équipe</TableHead><TableHead>Identifiant</TableHead><TableHead /></TableRow></TableHeader>
          <TableBody>{liste.map((x) => (
            <TableRow key={x.id}>
              <TableCell className="font-medium">{nomComplet(x)}</TableCell><TableCell className="font-mono">{x.matricule ?? "—"}</TableCell><TableCell><NoteQcm a={x} /></TableCell><TableCell>{x.telephone ?? "—"}</TableCell>
              <TableCell>{libelleZone(x.regionCode, x.districtCode, regions.data, districts.data)}</TableCell>
              <TableCell>{x.disponible ? <Badge variant="outline">Disponible</Badge> : <Link className="text-primary underline-offset-4 hover:underline" href={`/equipes/${x.equipeId}`}>{x.equipeCode} · {x.role ? LIBELLES_ROLE[x.role] : ""}</Link>}</TableCell>
              <TableCell className="font-mono">{x.login ?? "—"}</TableCell>
              <TableCell className="text-right whitespace-nowrap">
                <Button size="icon" variant="ghost" aria-label={`Modifier ${nomComplet(x)}`} title="Modifier" onClick={() => onModifier(x)}><Pencil className="size-4" /></Button>
                {x.disponible && <Button size="icon" variant="ghost" aria-label={`Retirer ${nomComplet(x)} du vivier`} title="Retirer du vivier" onClick={() => setASupprimer(x)}><Trash2 className="size-4" /></Button>}
              </TableCell>
            </TableRow>))}
          </TableBody></Table></div>)}
      <Dialog open={!!aSupprimer} onOpenChange={(o) => { if (!o) setASupprimer(null); }}>
        <DialogContent>
          <DialogHeader><DialogTitle>Retirer {aSupprimer ? nomComplet(aSupprimer) : ""} du vivier ?</DialogTitle>
            <DialogDescription>La personne ne pourra plus être choisie pour une équipe. Vous pourrez la réimporter ou l&apos;ajouter de nouveau.</DialogDescription></DialogHeader>
          <DialogFooter><Button variant="outline" onClick={() => setASupprimer(null)}>Annuler</Button>
            <Button variant="destructive" disabled={suppr.isPending} onClick={() => aSupprimer && suppr.mutate(aSupprimer)}>Retirer {aSupprimer ? nomComplet(aSupprimer) : ""}</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </CardContent></Card>
  );
}

/** Création d'une équipe : phase, chef, agents (et zone, déduite du chef par défaut). */
function DialogueCreation({ ouvert, onOpenChange, onCree }: { ouvert: boolean; onOpenChange: (o: boolean) => void; onCree: (titre: string, c: CompteGenere[]) => void }) {
  const qc = useQueryClient();
  const dispo = useQuery({ queryKey: ["agents-terrain", "disponibles"], queryFn: () => api.agentsTerrain(true), enabled: ouvert });
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const districts = useQuery({ queryKey: ["districts"], queryFn: () => api.districts() });
  const equipes = useQuery({ queryKey: ["equipes"], queryFn: api.equipes });
  const phaseDefaut = usePhaseParDefaut();
  // tant que l'utilisateur n'a rien choisi : la phase par défaut réglée par l'administrateur
  const [phaseChoisie, setPhase] = useState<string | null>(null);
  const phase = phaseChoisie ?? phaseDefaut;
  const [chef, setChef] = useState<number[]>([]);
  const [agents, setAgents] = useState<number[]>([]);
  const [region, setRegion] = useState(""); const [district, setDistrict] = useState("");
  const chefChoisi = dispo.data?.find((x) => x.id === chef[0]);
  const prochain = String(Math.max(0, ...(equipes.data ?? []).filter((e) => String(e.phase) === phase).map((e) => Number(e.code.replace(/\D/g, "")) || 0)) + 1).padStart(3, "0");
  const reinitialiser = () => { setPhase(null); setChef([]); setAgents([]); setRegion(""); setDistrict(""); };
  const creer = useMutation({
    mutationFn: () => api.creerEquipe({ phase: Number(phase), chefId: chef[0], agentIds: agents, regionCode: region || undefined, districtCode: district || undefined }),
    onSuccess: (r) => {
      toast.success(`Équipe ${r.equipe.code} (${r.equipe.nom}) créée avec ${r.comptes.length} compte(s) tablette`);
      qc.invalidateQueries({ queryKey: ["equipes"] }); qc.invalidateQueries({ queryKey: ["agents-terrain"] });
      onOpenChange(false); reinitialiser();
      onCree(`Équipe ${r.equipe.code} · ${r.equipe.nom} : comptes tablette`, r.comptes);
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  return (
    <Dialog open={ouvert} onOpenChange={(o) => { if (!o) setPhase(null); onOpenChange(o); }}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader><DialogTitle>Créer une équipe</DialogTitle>
          <DialogDescription>Code attribué : <b className="font-mono">{prochain}</b> · nom : <b>{chefChoisi ? nomComplet(chefChoisi) : "celui du chef"}</b> · identifiants {phase}{prochain}00 (chef), {phase}{prochain}01, {phase}{prochain}02… (agents).</DialogDescription></DialogHeader>
        <div className="max-h-[65vh] space-y-4 overflow-y-auto pe-1">
          <div className="flex flex-wrap gap-2">{[["1", "Terrain (Z = 1)"], ["0", "Formation (Z = 0)"]].map(([v, l]) => (
            <label key={v} className={`flex cursor-pointer items-center gap-2 rounded-md border px-3 py-2 text-sm ${phase === v ? "border-primary bg-primary/5" : ""}`}>
              <input type="radio" name="phase" checked={phase === v} onChange={() => setPhase(v)} />{l}</label>))}</div>
          <div className="space-y-1"><Label>1. Chef d&apos;équipe</Label>
            {!dispo.data ? <Chargement lignes={2} /> : <SelecteurAgents agents={dispo.data} multiple={false} choisis={chef} onChange={(ids) => { setChef(ids); setAgents(agents.filter((x) => !ids.includes(x))); }} regions={regions.data} districts={districts.data} />}</div>
          <div className="space-y-1"><Label>2. Agents cartographes <span className="font-normal text-muted-foreground">({agents.length} choisi{agents.length > 1 ? "s" : ""})</span></Label>
            {!dispo.data ? <Chargement lignes={2} /> : <SelecteurAgents agents={dispo.data} multiple choisis={agents} onChange={setAgents} exclus={chef} regions={regions.data} districts={districts.data} />}</div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1"><Label htmlFor="c-region">Zone de l&apos;équipe : région</Label>
              <Choix id="c-region" className="w-full" value={region} onChange={(v) => { setRegion(v); setDistrict(""); }}>
                <option value="">{chefChoisi ? `Celle du chef (${libelleZone(chefChoisi.regionCode, chefChoisi.districtCode, regions.data, districts.data)})` : "Celle du chef"}</option>
                {regions.data?.map((r) => <option key={r.code} value={r.code}>{r.nom}</option>)}</Choix></div>
            <div className="space-y-1"><Label htmlFor="c-district">District</Label>
              <Choix id="c-district" className="w-full" value={district} onChange={setDistrict} disabled={!region}>
                <option value="">Toute la région</option>{districts.data?.filter((d) => d.regionCode === region).map((d) => <option key={d.code} value={d.code}>{d.nom}</option>)}</Choix></div>
          </div>
        </div>
        <DialogFooter><Button variant="outline" onClick={() => onOpenChange(false)}>Annuler</Button>
          <Button disabled={!chef.length || creer.isPending} onClick={() => creer.mutate()}>{creer.isPending ? "Création…" : `Créer l'équipe ${prochain}${agents.length ? ` avec ${agents.length} agent${agents.length > 1 ? "s" : ""}` : ""}`}</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
