"use client";

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Link2, Link2Off, RefreshCw } from "lucide-react";
import Link from "next/link";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Checkbox } from "@/components/ui/checkbox";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { BoutonExport, Chargement, Choix, dateHeure, EnTete, Erreur, Pagination, TONS, Tuile, usePagination, Vide } from "@/components/commun/commun";
import { SelecteurAgents } from "@/components/commun/equipes";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import type { EvaluationQcm } from "@/lib/types";

const STATUTS: Record<number, string> = { 1: "En cours", 2: "Terminée", 3: "Temps écoulé" };
const duree = (s?: number) => (s === undefined || s === null ? "—" : `${Math.floor(s / 60)} min ${String(s % 60).padStart(2, "0")} s`);
const pc = (n: EvaluationQcm) => (n.pourcentage === undefined || n.pourcentage === null ? "—" : `${n.pourcentage} %`);
const equipeDe = (n: EvaluationQcm) => n.agentEquipeCode ?? (n.demo ? "démo" : n.equipe);

/**
 * Évaluation QCM de la formation (demande d'Oumar du 16/12/2026) : l'agent passe l'épreuve sur la tablette en saisissant son
 * matricule et son nom ; à la synchronisation, la plateforme relit la note dans CSWeb et la rattache à la personne du vivier
 * qui porte ce matricule. Les notes qui ne trouvent personne (matricule mal saisi, compte démo) sont rattachées ici à la main,
 * comme avec l'appli du formateur au Niger.
 */
export default function PageEvaluations() {
  const { peut } = useAuth();
  const rattacher = peut("evaluations.rattacher");
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["evaluations"], queryFn: api.evaluations });
  const [texte, setTexte] = useState("");
  const [equipe, setEquipe] = useState("");
  const [aRattacher, setARattacher] = useState<EvaluationQcm | null>(null);
  const lire = useMutation({
    mutationFn: api.lireEvaluations,
    onSuccess: (r) => {
      if (!r.cswebActif) toast.warning("CSWeb n'est pas branché sur la plateforme : aucune note relue");
      else if (r.erreurs.length) toast.error(`Lecture incomplète : ${r.erreurs[0]}`);
      else toast.success(`${r.casLus} épreuve(s) lue(s) dans CSWeb : ${r.nouvelles} nouvelle(s), ${r.misesAJour} mise(s) à jour, ${r.rattachees} rattachée(s) par matricule`);
      qc.invalidateQueries({ queryKey: ["evaluations"] });
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const detacher = useMutation({
    mutationFn: (n: EvaluationQcm) => api.detacherEvaluation(n.id),
    onSuccess: () => { toast.success("Rattachement annulé"); qc.invalidateQueries({ queryKey: ["evaluations"] }); },
    onError: (e) => toast.error(messageErreur(e)),
  });

  const notes = useMemo(() => q.data?.notes ?? [], [q.data]);
  const seuil = q.data?.seuilReussite ?? 50;
  const t = texte.trim().toLowerCase();
  const filtre = (n: EvaluationQcm) => (!equipe || equipeDe(n) === equipe)
    && (!t || `${n.nom ?? ""} ${n.matricule ?? ""} ${n.login ?? ""} ${n.agentNom ?? ""} ${n.agentMatricule ?? ""}`.toLowerCase().includes(t));
  const rattachees = notes.filter((n) => n.agentId).filter(filtre);
  const aRetrouver = notes.filter((n) => !n.agentId).filter(filtre);
  const terminees = notes.filter((n) => n.agentId && n.statut >= 2 && n.pourcentage !== undefined && n.pourcentage !== null);
  const moyenne = terminees.length ? Math.round(terminees.reduce((s, n) => s + (n.pourcentage ?? 0), 0) / terminees.length) : null;
  const equipes = [...new Set(notes.map(equipeDe))].sort();

  return (
    <>
      <EnTete titre="Évaluation QCM" description={`Notes de l'évaluation de la formation, relues dans CSWeb après la synchronisation des tablettes. Chaque note est rattachée à l'agent du vivier qui porte le matricule saisi sur la tablette ; les autres sont à retrouver. Seuil de réussite : ${seuil} %.`}
        actions={<>
          <BoutonExport nomFichier="notes_qcm" disabled={!notes.length} colonnes={["Agent", "Matricule de l'agent", "Équipe", "Nom saisi", "Matricule saisi", "Compte utilisé", "Note", "Questions", "%", "Statut", "Début", "Durée (s)", "Rattachement"]}
            lignes={() => notes.map((n) => [n.agentNom, n.agentMatricule, equipeDe(n), n.nom, n.matricule, n.login, n.note, n.nbQuestions, n.pourcentage, STATUTS[n.statut] ?? n.statut, n.debut, n.dureeS, n.rattachement ?? "à retrouver"])} />
          <Button variant="outline" size="sm" disabled={lire.isPending} onClick={() => lire.mutate()} title={q.data?.derniereLecture ? `Dernière lecture : ${dateHeure(q.data.derniereLecture)} (automatique toutes les 10 minutes)` : "Lecture automatique toutes les 10 minutes"}>
            <RefreshCw className={`size-4 ${lire.isPending ? "animate-spin" : ""}`} />{lire.isPending ? "Lecture…" : "Relire CSWeb"}</Button></>} />
      {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : (
        <div className="space-y-4">
          <Card className="py-0"><CardContent className="grid grid-cols-2 divide-x p-0 sm:grid-cols-4">
            <Tuile titre="Notes reçues" valeur={notes.length} />
            <Tuile titre="Rattachées à un agent" valeur={notes.length - notes.filter((n) => !n.agentId).length} ton={TONS.ok} />
            <Tuile titre="À retrouver" valeur={notes.filter((n) => !n.agentId).length} ton={notes.some((n) => !n.agentId) ? TONS.alerte : undefined} detail="matricule inconnu ou compte démo" />
            <Tuile titre="Moyenne des agents" valeur={moyenne === null ? "—" : `${moyenne} %`} detail={`${terminees.filter((n) => n.reussie).length} sur ${terminees.length} au-dessus de ${seuil} %`} />
          </CardContent></Card>
          <div className="flex flex-wrap gap-2">
            <Choix value={equipe} onChange={setEquipe} aria-label="Équipe"><option value="">Toutes les équipes</option>{equipes.map((e) => <option key={e} value={e}>{e === "démo" ? "Comptes démo" : `Équipe ${e}`}</option>)}</Choix>
            <Input placeholder="Nom, matricule, compte" value={texte} onChange={(e) => setTexte(e.target.value)} className="max-w-xs" aria-label="Rechercher une note" />
          </div>
          <Tabs defaultValue={notes.length && !notes.some((n) => n.agentId) ? "retrouver" : "agents"}>
            <TabsList>
              <TabsTrigger value="agents">Par agent ({rattachees.length})</TabsTrigger>
              <TabsTrigger value="equipes">Par équipe</TabsTrigger>
              <TabsTrigger value="retrouver">À retrouver ({aRetrouver.length})</TabsTrigger>
            </TabsList>
            <TabsContent value="agents"><NotesParAgent notes={rattachees} rattacher={rattacher} onDetacher={(n) => detacher.mutate(n)} /></TabsContent>
            <TabsContent value="equipes"><NotesParEquipe notes={rattachees} seuil={seuil} /></TabsContent>
            <TabsContent value="retrouver"><NotesARetrouver notes={aRetrouver} rattacher={rattacher} onRattacher={setARattacher} /></TabsContent>
          </Tabs>
        </div>
      )}
      <DialogueRattacher note={aRattacher} onClose={() => setARattacher(null)} />
    </>
  );
}

function Note({ n }: { n: EvaluationQcm }) {
  if (n.note === undefined || n.note === null) return <span className="text-muted-foreground">—</span>;
  return <span className="tabular-nums font-medium" style={{ color: n.statut >= 2 ? (n.reussie ? TONS.ok : TONS.critique) : undefined }}>{n.note} / {n.nbQuestions ?? "?"} <span className="text-xs font-normal text-muted-foreground">({pc(n)})</span></span>;
}

function NotesParAgent({ notes, rattacher, onDetacher }: { notes: EvaluationQcm[]; rattacher: boolean; onDetacher: (n: EvaluationQcm) => void }) {
  const tries = [...notes].sort((a, b) => (a.agentNom ?? "").localeCompare(b.agentNom ?? "") || (b.recueLe ?? "").localeCompare(a.recueLe ?? ""));
  const p = usePagination(tries, 25);
  return (
    <Card><CardContent>
      {notes.length === 0 ? <Vide>Aucune note rattachée. Les notes arrivent quand les tablettes se synchronisent après l&apos;évaluation ; vérifiez que les agents ont un matricule dans le vivier.</Vide> : <>
        <div className="overflow-x-auto"><Table>
          <TableHeader><TableRow><TableHead>Agent</TableHead><TableHead>Matricule</TableHead><TableHead>Équipe</TableHead><TableHead>Note</TableHead><TableHead>Statut</TableHead>
            <TableHead>Passée le</TableHead><TableHead>Durée</TableHead><TableHead>Compte utilisé</TableHead><TableHead>Rattachement</TableHead><TableHead /></TableRow></TableHeader>
          <TableBody>{p.lignes.map((n) => (
            <TableRow key={n.id}>
              <TableCell className="font-medium">{n.agentNom}{n.nom && n.nom.toLowerCase() !== (n.agentNom ?? "").toLowerCase() && <span className="block text-xs font-normal text-muted-foreground">saisi : {n.nom}</span>}</TableCell>
              <TableCell className="font-mono">{n.agentMatricule ?? "—"}</TableCell>
              <TableCell>{n.agentEquipeId ? <Link className="text-primary underline-offset-4 hover:underline" href={`/equipes/${n.agentEquipeId}`}>{n.agentEquipeCode}</Link> : "—"}</TableCell>
              <TableCell><Note n={n} /></TableCell>
              <TableCell>{STATUTS[n.statut] ?? "—"}</TableCell>
              <TableCell className="whitespace-nowrap">{n.debut ?? "—"}</TableCell>
              <TableCell className="whitespace-nowrap">{duree(n.dureeS)}</TableCell>
              <TableCell className="font-mono">{n.login ?? "—"}{n.demo && <Badge variant="outline" className="ms-2">démo</Badge>}{n.compteDifferent && <Badge variant="outline" className="ms-2" title={`Le compte de l'agent est ${n.agentLogin}`}>autre compte</Badge>}</TableCell>
              <TableCell>{n.rattachement === "MANUEL" ? <span title={`Par ${n.rattachePar ?? "?"} le ${dateHeure(n.rattacheLe)}`}>à la main</span> : "matricule"}</TableCell>
              <TableCell className="text-right">{rattacher && n.rattachement === "MANUEL" && <Button size="icon" variant="ghost" title="Annuler ce rattachement" aria-label={`Annuler le rattachement de la note à ${n.agentNom}`} onClick={() => onDetacher(n)}><Link2Off className="size-4" /></Button>}</TableCell>
            </TableRow>))}
          </TableBody></Table></div>
        <Pagination {...p} nb={p.lignes.length} unite="notes" /></>}
    </CardContent></Card>
  );
}

function NotesParEquipe({ notes, seuil }: { notes: EvaluationQcm[]; seuil: number }) {
  const lignes = useMemo(() => {
    const m = new Map<string, EvaluationQcm[]>();
    notes.forEach((n) => { const k = n.agentEquipeCode ?? "sans équipe"; m.set(k, [...(m.get(k) ?? []), n]); });
    return [...m.entries()].sort(([a], [b]) => a.localeCompare(b)).map(([code, ns]) => {
      const finies = ns.filter((n) => n.statut >= 2 && n.pourcentage !== undefined && n.pourcentage !== null);
      const agents = new Set(ns.map((n) => n.agentId)).size;
      return { code, equipeId: ns[0].agentEquipeId, agents, notes: ns.length, moyenne: finies.length ? Math.round(finies.reduce((s, n) => s + (n.pourcentage ?? 0), 0) / finies.length) : null,
        reussies: finies.filter((n) => n.reussie).length, finies: finies.length, min: finies.length ? Math.min(...finies.map((n) => n.pourcentage ?? 0)) : null, max: finies.length ? Math.max(...finies.map((n) => n.pourcentage ?? 0)) : null };
    });
  }, [notes]);
  return (
    <Card><CardContent>
      {lignes.length === 0 ? <Vide>Aucune note rattachée.</Vide> : (
        <div className="overflow-x-auto"><Table>
          <TableHeader><TableRow><TableHead>Équipe</TableHead><TableHead className="text-right">Agents notés</TableHead><TableHead className="text-right">Épreuves</TableHead>
            <TableHead className="text-right">Moyenne</TableHead><TableHead className="text-right">Plus basse</TableHead><TableHead className="text-right">Plus haute</TableHead><TableHead className="text-right">Au-dessus de {seuil} %</TableHead></TableRow></TableHeader>
          <TableBody>{lignes.map((l) => (
            <TableRow key={l.code}>
              <TableCell className="font-medium">{l.equipeId ? <Link className="text-primary underline-offset-4 hover:underline" href={`/equipes/${l.equipeId}`}>{l.code}</Link> : l.code}</TableCell>
              <TableCell className="text-right tabular-nums">{l.agents}</TableCell><TableCell className="text-right tabular-nums">{l.notes}</TableCell>
              <TableCell className="text-right tabular-nums font-medium" style={{ color: l.moyenne === null ? undefined : l.moyenne >= seuil ? TONS.ok : TONS.critique }}>{l.moyenne === null ? "—" : `${l.moyenne} %`}</TableCell>
              <TableCell className="text-right tabular-nums">{l.min === null ? "—" : `${l.min} %`}</TableCell><TableCell className="text-right tabular-nums">{l.max === null ? "—" : `${l.max} %`}</TableCell>
              <TableCell className="text-right tabular-nums">{l.reussies} / {l.finies}</TableCell>
            </TableRow>))}
          </TableBody></Table></div>)}
    </CardContent></Card>
  );
}

function NotesARetrouver({ notes, rattacher, onRattacher }: { notes: EvaluationQcm[]; rattacher: boolean; onRattacher: (n: EvaluationQcm) => void }) {
  const p = usePagination(notes, 25);
  return (
    <Card><CardContent className="space-y-3">
      <p className="text-sm text-muted-foreground">Notes dont le matricule saisi sur la tablette ne correspond à aucun agent du vivier, ou passées sur un compte démo. Rattachez-les à l&apos;agent qui a passé l&apos;épreuve ; vous pouvez aussi corriger son matricule dans le vivier (page Équipes), la note le retrouvera à la prochaine lecture.</p>
      {notes.length === 0 ? <Vide>Aucune note à retrouver.</Vide> : <>
        <div className="overflow-x-auto"><Table>
          <TableHeader><TableRow><TableHead>Nom saisi</TableHead><TableHead>Matricule saisi</TableHead><TableHead>Équipe</TableHead><TableHead>Compte utilisé</TableHead><TableHead>Note</TableHead>
            <TableHead>Statut</TableHead><TableHead>Passée le</TableHead><TableHead>Formateur</TableHead><TableHead /></TableRow></TableHeader>
          <TableBody>{p.lignes.map((n) => (
            <TableRow key={n.id}>
              <TableCell className="font-medium">{n.nom ?? "—"}</TableCell>
              <TableCell className="font-mono">{n.matricule ?? "—"}</TableCell>
              <TableCell className="font-mono">{n.equipe}{n.demo && <Badge variant="outline" className="ms-2">démo</Badge>}</TableCell>
              <TableCell className="font-mono">{n.login ?? "—"}</TableCell>
              <TableCell><Note n={n} /></TableCell>
              <TableCell>{STATUTS[n.statut] ?? "—"}</TableCell>
              <TableCell className="whitespace-nowrap">{n.debut ?? "—"}</TableCell>
              <TableCell className="font-mono">{n.formateur ?? "—"}</TableCell>
              <TableCell className="text-right">{rattacher && <Button size="sm" variant="outline" onClick={() => onRattacher(n)}><Link2 className="size-4" />Rattacher</Button>}</TableCell>
            </TableRow>))}
          </TableBody></Table></div>
        <Pagination {...p} nb={p.lignes.length} unite="notes" /></>}
    </CardContent></Card>
  );
}

/** Rattachement d'une note à une personne du vivier (assign_mark de l'appli superviseur du Niger). */
function DialogueRattacher({ note, onClose }: { note: EvaluationQcm | null; onClose: () => void }) {
  const qc = useQueryClient();
  const vivier = useQuery({ queryKey: ["agents-terrain"], queryFn: () => api.agentsTerrain(), enabled: !!note });
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions, enabled: !!note });
  const districts = useQuery({ queryKey: ["districts"], queryFn: () => api.districts(), enabled: !!note });
  const [choix, setChoix] = useState<{ note: number | null; agent: number[]; reporter: boolean }>({ note: null, agent: [], reporter: true });
  // nouveau choix à chaque note ouverte
  const etat = choix.note === (note?.id ?? null) ? choix : { note: note?.id ?? null, agent: [], reporter: true };
  const agent = vivier.data?.find((a) => a.id === etat.agent[0]);
  const peutReporter = !!note?.matricule && !!agent && !agent.matricule;
  const m = useMutation({
    mutationFn: () => api.rattacherEvaluation(note!.id, etat.agent[0], peutReporter && etat.reporter),
    onSuccess: (r) => {
      toast.success(`Note ${r.note ?? "?"} / ${r.nbQuestions ?? "?"} rattachée à ${r.agentNom}`);
      qc.invalidateQueries({ queryKey: ["evaluations"] }); qc.invalidateQueries({ queryKey: ["agents-terrain"] });
      onClose();
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  return (
    <Dialog open={!!note} onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="sm:max-w-xl">
        <DialogHeader><DialogTitle>Rattacher la note de « {note?.nom ?? "?"} »</DialogTitle>
          <DialogDescription>Note {note?.note ?? "?"} / {note?.nbQuestions ?? "?"} passée le {note?.debut ?? "?"} sur le compte {note?.login ?? "?"} (équipe {note?.equipe}), matricule saisi : {note?.matricule ?? "aucun"}. Choisissez l&apos;agent qui a passé l&apos;épreuve.</DialogDescription></DialogHeader>
        <div className="space-y-3">
          {vivier.error ? <Erreur erreur={vivier.error} /> : !vivier.data ? <Chargement lignes={2} /> :
            <SelecteurAgents agents={vivier.data} multiple={false} choisis={etat.agent} onChange={(ids) => setChoix({ ...etat, agent: ids })} regions={regions.data} districts={districts.data} />}
          {agent && <p className="text-sm text-muted-foreground">{agent.equipeCode ? `Équipe ${agent.equipeCode}` : "Sans équipe"} · matricule {agent.matricule ?? "aucun"}{agent.login ? ` · compte ${agent.login}` : ""}</p>}
          {peutReporter && <div className="flex items-center gap-2"><Checkbox id="reporter" checked={etat.reporter} onCheckedChange={(v) => setChoix({ ...etat, reporter: v === true })} />
            <Label htmlFor="reporter" className="font-normal">Donner à {agent?.prenom ?? agent?.nom} le matricule saisi ({note?.matricule}) : ses prochaines notes seront retrouvées d&apos;office</Label></div>}
        </div>
        <DialogFooter><Button variant="outline" onClick={onClose}>Annuler</Button>
          <Button disabled={!etat.agent.length || m.isPending} onClick={() => m.mutate()}>{m.isPending ? "Rattachement…" : agent ? `Rattacher à ${agent.prenom ? agent.prenom + " " : ""}${agent.nom}` : "Rattacher"}</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
