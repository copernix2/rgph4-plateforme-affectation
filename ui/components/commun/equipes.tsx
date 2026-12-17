"use client";

import { useMemo, useRef, useState, type KeyboardEvent } from "react";
import { X } from "lucide-react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Choix } from "@/components/commun/commun";
import { api, type AgentTerrainSaisi } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { LIBELLES_ROLE, type AgentTerrain, type CompteGenere, type District, type Equipe, type Region } from "@/lib/types";

export const nomComplet = (a: { nom: string; prenom?: string }) => (a.prenom ? `${a.prenom} ${a.nom}` : a.nom);

/** Libellé de zone : district (avec sa région) ou région. */
export function libelleZone(regionCode: string | undefined, districtCode: string | undefined, regions?: Region[], districts?: District[]) {
  if (districtCode) return districts?.find((d) => d.code === districtCode)?.nom ?? `district ${districtCode}`;
  if (regionCode) return regions?.find((r) => r.code === regionCode)?.nom ?? `région ${regionCode}`;
  return "—";
}

/**
 * Ordre du vivier à la composition des équipes (demande d'Oumar du 17/12/2026) : meilleure note QCM d'abord (dernière épreuve
 * terminée, en %), à note égale par nom ; les personnes sans note à la fin.
 */
export function parNoteQcm(a: AgentTerrain, b: AgentTerrain): number {
  const na = a.pourcentageQcm ?? -1, nb = b.pourcentageQcm ?? -1;
  return nb - na || nomComplet(a).localeCompare(nomComplet(b), "fr");
}

/** Note QCM d'une personne (« 24/30 · 80 % »), verte au-dessus du seuil de 50 %, rouge en dessous ; « sans note » sinon. */
export function NoteQcm({ a }: { a: AgentTerrain }) {
  if (a.pourcentageQcm === undefined || a.pourcentageQcm === null) return <span className="whitespace-nowrap text-xs text-muted-foreground">sans note</span>;
  return <span className="whitespace-nowrap text-xs font-medium tabular-nums" style={{ color: a.pourcentageQcm >= 50 ? "#1E5E42" : "#C81E1E" }}
    title="Note de la dernière évaluation QCM terminée">QCM {a.noteQcm}/{a.nbQuestionsQcm} · {a.pourcentageQcm} %</span>;
}

/** Ajout ou modification d'une personne du vivier. */
export function DialogueAgent({ ouvert, onOpenChange, agent }: { ouvert: boolean; onOpenChange: (o: boolean) => void; agent?: AgentTerrain | null }) {
  const qc = useQueryClient();
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const vierge: AgentTerrainSaisi = { nom: "", prenom: "", telephone: "", email: "", regionCode: "", districtCode: "", matricule: "" };
  const [f, setF] = useState<AgentTerrainSaisi>(vierge);
  const [cle, setCle] = useState<string | null>(null);
  // réinitialise le formulaire à chaque ouverture
  const cleCourante = ouvert ? `${agent?.id ?? "nouveau"}` : null;
  if (cleCourante !== cle) {
    setCle(cleCourante);
    setF(agent ? { nom: agent.nom, prenom: agent.prenom ?? "", telephone: agent.telephone ?? "", email: agent.email ?? "", regionCode: agent.regionCode ?? "", districtCode: agent.districtCode ?? "", matricule: agent.matricule ?? "" } : vierge);
  }
  const districts = useQuery({ queryKey: ["districts", f.regionCode], queryFn: () => api.districts(f.regionCode || undefined), enabled: !!f.regionCode });
  const m = useMutation({
    mutationFn: () => {
      const b = { ...f, nom: f.nom.trim(), prenom: f.prenom?.trim() || undefined, telephone: f.telephone?.trim() || undefined, email: f.email?.trim() || undefined,
        matricule: f.matricule?.trim() || undefined, regionCode: f.regionCode || undefined, districtCode: f.districtCode || undefined };
      return agent ? api.modifierAgentTerrain(agent.id, b) : api.creerAgentTerrain(b);
    },
    onSuccess: (a) => {
      toast.success(agent ? `${nomComplet(a)} mis à jour` : `${nomComplet(a)} ajouté au vivier`);
      qc.invalidateQueries({ queryKey: ["agents-terrain"] }); qc.invalidateQueries({ queryKey: ["membres"] }); qc.invalidateQueries({ queryKey: ["equipes"] });
      onOpenChange(false);
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  return (
    <Dialog open={ouvert} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader><DialogTitle>{agent ? `Modifier ${nomComplet(agent)}` : "Ajouter un agent au vivier"}</DialogTitle>
          <DialogDescription>{agent?.login ? `Membre de l'équipe ${agent.equipeCode} (login ${agent.login}) : les coordonnées sont reportées sur son compte.` : "La personne pourra ensuite être choisie comme chef ou comme agent d'une équipe."}</DialogDescription></DialogHeader>
        <form id="f-agent" className="grid gap-3 sm:grid-cols-2" onSubmit={(e) => { e.preventDefault(); m.mutate(); }}>
          <div className="space-y-1"><Label htmlFor="a-nom">Nom</Label><Input id="a-nom" value={f.nom} onChange={(e) => setF({ ...f, nom: e.target.value })} required /></div>
          <div className="space-y-1"><Label htmlFor="a-prenom">Prénom</Label><Input id="a-prenom" value={f.prenom} onChange={(e) => setF({ ...f, prenom: e.target.value })} /></div>
          <div className="space-y-1"><Label htmlFor="a-tel">Téléphone</Label><Input id="a-tel" inputMode="tel" placeholder="034 12 345 67" pattern="\s*0(3[2-9]|20)([\s.\-]*[0-9]){7}\s*" title="Numéro malgache sans indicatif : 10 chiffres commençant par 032 à 039 (ou 020)" value={f.telephone} onChange={(e) => setF({ ...f, telephone: e.target.value })} />
            <p className="text-xs text-muted-foreground">10 chiffres, sans +261.</p></div>
          <div className="space-y-1"><Label htmlFor="a-email">Email</Label><Input id="a-email" type="email" value={f.email} onChange={(e) => setF({ ...f, email: e.target.value })} /></div>
          <div className="space-y-1 sm:col-span-2"><Label htmlFor="a-matricule">Matricule</Label><Input id="a-matricule" className="font-mono uppercase" maxLength={8} value={f.matricule} onChange={(e) => setF({ ...f, matricule: e.target.value })} />
            <p className="text-xs text-muted-foreground">6 lettres ou chiffres au plus. L&apos;agent le saisit sur la tablette à l&apos;évaluation QCM : sa note lui est rattachée d&apos;office.</p></div>
          <div className="space-y-1"><Label htmlFor="a-region">Zone de recrutement : région</Label>
            <Choix id="a-region" className="w-full" value={f.regionCode ?? ""} onChange={(v) => setF({ ...f, regionCode: v, districtCode: "" })}>
              <option value="">Non précisée</option>{regions.data?.map((r) => <option key={r.code} value={r.code}>{r.nom}</option>)}</Choix></div>
          <div className="space-y-1"><Label htmlFor="a-district">District</Label>
            <Choix id="a-district" className="w-full" value={f.districtCode ?? ""} onChange={(v) => setF({ ...f, districtCode: v })} disabled={!f.regionCode}>
              <option value="">Toute la région</option>{districts.data?.map((d) => <option key={d.code} value={d.code}>{d.nom}</option>)}</Choix></div>
          <p className="text-xs text-muted-foreground sm:col-span-2">Sans zone, la personne est rattachée à votre territoire. Seul l&apos;administrateur peut envoyer un agent dans un autre district : un membre d&apos;équipe envoyé ailleurs quitte son équipe et redevient disponible.</p>
        </form>
        <DialogFooter><Button variant="outline" onClick={() => onOpenChange(false)}>Annuler</Button>
          <Button type="submit" form="f-agent" disabled={m.isPending || !f.nom.trim()}>{m.isPending ? "Enregistrement…" : agent ? "Enregistrer" : "Ajouter au vivier"}</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

/**
 * Choix de personnes du vivier dans un champ de recherche : la liste (courte) ne s'ouvre qu'à la saisie ou au clic,
 * la personne choisie remonte dans le champ sous forme d'étiquette, avec une croix pour l'enlever.
 * Choix unique (chef) : une étiquette remplace la saisie. Choix multiple (agents) : les étiquettes s'ajoutent.
 */
export function SelecteurAgents({ agents, multiple, choisis, onChange, exclus = [], regions, districts }: {
  agents: AgentTerrain[]; multiple: boolean; choisis: number[]; onChange: (ids: number[]) => void; exclus?: number[]; regions?: Region[]; districts?: District[];
}) {
  const [texte, setTexte] = useState("");
  const [ouvert, setOuvert] = useState(false);
  const [actif, setActif] = useState(0);
  const saisie = useRef<HTMLInputElement>(null);
  const selection = choisis.map((id) => agents.find((a) => a.id === id)).filter((a): a is AgentTerrain => !!a);
  const liste = useMemo(() => {
    const t = texte.trim().toLowerCase();
    return agents.filter((a) => !exclus.includes(a.id) && !choisis.includes(a.id))
      .filter((a) => !t || `${a.nom} ${a.prenom ?? ""} ${a.prenom ?? ""} ${a.nom} ${a.telephone ?? ""} ${a.matricule ?? ""} ${libelleZone(a.regionCode, a.districtCode, regions, districts)}`.toLowerCase().includes(t))
      .sort(parNoteQcm);
  }, [agents, exclus, choisis, texte, regions, districts]);
  const complet = !multiple && selection.length > 0;
  const choisir = (a: AgentTerrain) => {
    onChange(multiple ? [...choisis, a.id] : [a.id]);
    setTexte(""); setActif(0);
    if (multiple) saisie.current?.focus(); else setOuvert(false);
  };
  const enlever = (id: number) => { onChange(choisis.filter((x) => x !== id)); setTimeout(() => saisie.current?.focus(), 0); };
  const clavier = (e: KeyboardEvent<HTMLInputElement>) => {
    if (e.key === "ArrowDown") { e.preventDefault(); setOuvert(true); setActif((i) => Math.min(i + 1, liste.length - 1)); }
    else if (e.key === "ArrowUp") { e.preventDefault(); setActif((i) => Math.max(i - 1, 0)); }
    else if (e.key === "Enter") { e.preventDefault(); if (ouvert && liste[actif]) choisir(liste[actif]); }
    else if (e.key === "Escape") { if (ouvert) { e.preventDefault(); e.stopPropagation(); setOuvert(false); } }
    else if (e.key === "Backspace" && !texte && selection.length) enlever(selection[selection.length - 1].id);
  };
  return (
    <div onBlur={(e) => { if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setOuvert(false); }}>
      <div className="flex min-h-9 w-full flex-wrap items-center gap-1.5 rounded-md border border-input bg-transparent px-2 py-1 shadow-xs focus-within:border-ring focus-within:ring-[3px] focus-within:ring-ring/50"
        onClick={() => { if (!complet) { saisie.current?.focus(); setOuvert(true); } }}>
        {selection.map((a) => (
          <span key={a.id} className="inline-flex max-w-full items-center gap-1 rounded bg-primary/10 py-0.5 ps-2 pe-1 text-sm">
            <span className="truncate font-medium">{nomComplet(a)}</span>
            {a.telephone && <span className="text-xs text-muted-foreground">{a.telephone}</span>}
            <NoteQcm a={a} />
            <button type="button" className="rounded p-0.5 text-muted-foreground hover:bg-primary/15 hover:text-foreground" aria-label={`Enlever ${nomComplet(a)}`}
              onClick={(e) => { e.stopPropagation(); enlever(a.id); }}><X className="size-3.5" /></button>
          </span>))}
        {!complet && <input ref={saisie} value={texte} placeholder={selection.length ? "Ajouter…" : "Nom, prénom ou téléphone"}
          className="h-7 min-w-32 flex-1 bg-transparent text-sm outline-none placeholder:text-muted-foreground" aria-label="Rechercher une personne"
          role="combobox" aria-expanded={ouvert} aria-autocomplete="list"
          onChange={(e) => { setTexte(e.target.value); setOuvert(true); setActif(0); }} onFocus={() => setOuvert(true)} onKeyDown={clavier} />}
      </div>
      {ouvert && !complet && (
        <ul role="listbox" className="mt-1 max-h-48 overflow-y-auto rounded-md border bg-popover py-1 text-sm shadow-md">
          {liste.length === 0 ? <li className="px-3 py-2 text-muted-foreground">{agents.length ? "Aucune personne ne correspond." : "Vivier vide : importez ou ajoutez des agents."}</li>
            : liste.map((a, i) => (
              <li key={a.id} role="option" aria-selected={i === actif} tabIndex={-1}
                className={`flex cursor-pointer items-center gap-3 px-3 py-1.5 ${i === actif ? "bg-muted" : ""}`}
                onMouseEnter={() => setActif(i)} onMouseDown={(e) => e.preventDefault()} onClick={() => choisir(a)}>
                <span className="min-w-0 flex-1 truncate">{nomComplet(a)}</span>
                <NoteQcm a={a} />
                <span className="text-xs text-muted-foreground">{a.telephone ?? ""}</span>
                <span className="hidden w-40 truncate text-end text-xs text-muted-foreground sm:inline">{libelleZone(a.regionCode, a.districtCode, regions, districts)}</span>
              </li>))}
        </ul>)}
    </div>
  );
}

/**
 * Choix d'une équipe dans un champ de recherche, sur le modèle du choix des personnes à la création des équipes : la liste s'ouvre
 * à la saisie ou au clic et se filtre sur le code, le chef, le nom ou le détail ; l'équipe choisie remonte dans le champ avec une croix.
 */
export function SelecteurEquipe({ equipes, choisie, onChange, detail, id, placeholder = "Code, chef ou nom de l'équipe" }: {
  equipes: Equipe[]; choisie: number | null; onChange: (id: number | null) => void; detail?: (e: Equipe) => string; id?: string; placeholder?: string;
}) {
  const [texte, setTexte] = useState("");
  const [ouvert, setOuvert] = useState(false);
  const [actif, setActif] = useState(0);
  const saisie = useRef<HTMLInputElement>(null);
  const selection = choisie === null ? null : equipes.find((e) => e.id === choisie) ?? null;
  const liste = useMemo(() => {
    const t = texte.trim().toLowerCase();
    return equipes.filter((e) => !t || `${e.code} ${e.chef ?? ""} ${e.nom ?? ""} ${e.univers ?? ""} ${detail?.(e) ?? ""}`.toLowerCase().includes(t));
  }, [equipes, texte, detail]);
  const choisir = (e: Equipe) => { onChange(e.id); setTexte(""); setActif(0); setOuvert(false); };
  const enlever = () => { onChange(null); setTimeout(() => saisie.current?.focus(), 0); };
  const clavier = (e: KeyboardEvent<HTMLInputElement>) => {
    if (e.key === "ArrowDown") { e.preventDefault(); setOuvert(true); setActif((i) => Math.min(i + 1, liste.length - 1)); }
    else if (e.key === "ArrowUp") { e.preventDefault(); setActif((i) => Math.max(i - 1, 0)); }
    else if (e.key === "Enter") { e.preventDefault(); if (ouvert && liste[actif]) choisir(liste[actif]); }
    else if (e.key === "Escape") { if (ouvert) { e.preventDefault(); e.stopPropagation(); setOuvert(false); } }
    else if (e.key === "Backspace" && !texte && selection) enlever();
  };
  return (
    <div onBlur={(e) => { if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setOuvert(false); }}>
      <div className="flex min-h-9 w-full flex-wrap items-center gap-1.5 rounded-md border border-input bg-transparent px-2 py-1 shadow-xs focus-within:border-ring focus-within:ring-[3px] focus-within:ring-ring/50"
        onClick={() => { if (!selection) { saisie.current?.focus(); setOuvert(true); } }}>
        {selection && (
          <span className="inline-flex max-w-full items-center gap-1 rounded bg-primary/10 py-0.5 ps-2 pe-1 text-sm">
            <span className="truncate font-medium">{selection.code}</span>
            <span className="truncate text-xs text-muted-foreground">{selection.chef ?? "sans chef"}{detail ? ` · ${detail(selection)}` : ""}</span>
            <button type="button" className="rounded p-0.5 text-muted-foreground hover:bg-primary/15 hover:text-foreground" aria-label={`Enlever l'équipe ${selection.code}`}
              onClick={(e) => { e.stopPropagation(); enlever(); }}><X className="size-3.5" /></button>
          </span>)}
        {!selection && <input id={id} ref={saisie} value={texte} placeholder={placeholder}
          className="h-7 min-w-32 flex-1 bg-transparent text-sm outline-none placeholder:text-muted-foreground" aria-label="Rechercher une équipe"
          role="combobox" aria-expanded={ouvert} aria-autocomplete="list" aria-controls="liste-equipes"
          onChange={(e) => { setTexte(e.target.value); setOuvert(true); setActif(0); }} onFocus={() => setOuvert(true)} onKeyDown={clavier} />}
      </div>
      {ouvert && !selection && (
        <ul id="liste-equipes" role="listbox" className="mt-1 max-h-56 overflow-y-auto rounded-md border bg-popover py-1 text-sm shadow-md">
          {liste.length === 0 ? <li className="px-3 py-2 text-muted-foreground">{equipes.length ? "Aucune équipe ne correspond." : "Aucune équipe active : créez-en une dans Équipes."}</li>
            : liste.map((e, i) => (
              <li key={e.id} role="option" aria-selected={i === actif} tabIndex={-1}
                className={`flex cursor-pointer items-center gap-3 px-3 py-1.5 ${i === actif ? "bg-muted" : ""}`}
                onMouseEnter={() => setActif(i)} onMouseDown={(ev) => ev.preventDefault()} onClick={() => choisir(e)}>
                <span className="w-16 shrink-0 font-medium">{e.code}</span>
                <span className="min-w-0 flex-1 truncate">{e.chef ?? "sans chef"}</span>
                <span className="hidden truncate text-end text-xs text-muted-foreground sm:inline">{detail ? detail(e) : `${e.nbPreZd} pré-ZD`}</span>
              </li>))}
        </ul>)}
    </div>
  );
}

/** Comptes de tablette créés : à exporter et à remettre en main propre (les codes restent lisibles dans le détail de l'équipe). */
export function DialogueComptes({ titre, comptes, onClose }: { titre: string; comptes: CompteGenere[] | null; onClose: () => void }) {
  return (
    <Dialog open={!!comptes} onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader><DialogTitle>{titre}</DialogTitle>
          <DialogDescription>Identifiant et mot de passe à saisir sur la tablette CSPro. Exportez ce tableau et remettez-le en main propre ; les mots de passe restent consultables dans le détail de l&apos;équipe.</DialogDescription></DialogHeader>
        {comptes && <div className="overflow-x-auto"><Table>
          <TableHeader><TableRow><TableHead>Rôle</TableHead><TableHead>Nom</TableHead><TableHead>Identifiant</TableHead><TableHead>Mot de passe</TableHead><TableHead>CSWeb</TableHead></TableRow></TableHeader>
          <TableBody>{comptes.map((c) => (
            <TableRow key={c.login}><TableCell>{LIBELLES_ROLE[c.role]}</TableCell><TableCell>{nomComplet(c)}</TableCell>
              <TableCell className="font-mono font-medium">{c.login}</TableCell><TableCell className="font-mono text-base">{c.motDePasse}</TableCell>
              <TableCell>{c.cswebErreur ? <span className="text-xs text-destructive" title={c.cswebErreur}>non créé</span> : <Badge variant="secondary">ok</Badge>}</TableCell></TableRow>))}
          </TableBody></Table></div>}
        <DialogFooter>
          {comptes && <BoutonExport nomFichier="comptes_tablette" colonnes={["Rôle", "Nom", "Prénom", "Téléphone", "Identifiant", "Mot de passe", "CSWeb"]}
            lignes={() => comptes.map((c) => [LIBELLES_ROLE[c.role], c.nom, c.prenom, c.telephone, c.login, c.motDePasse, c.cswebErreur ?? "ok"])} />}
          <Button onClick={onClose}>J&apos;ai noté les mots de passe</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
