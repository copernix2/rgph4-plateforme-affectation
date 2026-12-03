"use client";

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Choix, Vide } from "@/components/commun/commun";
import { api, type AgentTerrainSaisi } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { LIBELLES_ROLE, type AgentTerrain, type CompteGenere, type District, type Region } from "@/lib/types";

export const nomComplet = (a: { nom: string; prenom?: string }) => (a.prenom ? `${a.prenom} ${a.nom}` : a.nom);

/** Libellé de zone : district (avec sa région) ou région. */
export function libelleZone(regionCode: string | undefined, districtCode: string | undefined, regions?: Region[], districts?: District[]) {
  if (districtCode) return districts?.find((d) => d.code === districtCode)?.nom ?? `district ${districtCode}`;
  if (regionCode) return regions?.find((r) => r.code === regionCode)?.nom ?? `région ${regionCode}`;
  return "—";
}

/** Ajout ou modification d'une personne du vivier. */
export function DialogueAgent({ ouvert, onOpenChange, agent }: { ouvert: boolean; onOpenChange: (o: boolean) => void; agent?: AgentTerrain | null }) {
  const qc = useQueryClient();
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const vierge: AgentTerrainSaisi = { nom: "", prenom: "", telephone: "", email: "", regionCode: "", districtCode: "" };
  const [f, setF] = useState<AgentTerrainSaisi>(vierge);
  const [cle, setCle] = useState<string | null>(null);
  // réinitialise le formulaire à chaque ouverture
  const cleCourante = ouvert ? `${agent?.id ?? "nouveau"}` : null;
  if (cleCourante !== cle) {
    setCle(cleCourante);
    setF(agent ? { nom: agent.nom, prenom: agent.prenom ?? "", telephone: agent.telephone ?? "", email: agent.email ?? "", regionCode: agent.regionCode ?? "", districtCode: agent.districtCode ?? "" } : vierge);
  }
  const districts = useQuery({ queryKey: ["districts", f.regionCode], queryFn: () => api.districts(f.regionCode || undefined), enabled: !!f.regionCode });
  const m = useMutation({
    mutationFn: () => {
      const b = { ...f, nom: f.nom.trim(), prenom: f.prenom?.trim() || undefined, telephone: f.telephone?.trim() || undefined, email: f.email?.trim() || undefined,
        regionCode: f.regionCode || undefined, districtCode: f.districtCode || undefined };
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
          <div className="space-y-1"><Label htmlFor="a-tel">Téléphone</Label><Input id="a-tel" inputMode="tel" value={f.telephone} onChange={(e) => setF({ ...f, telephone: e.target.value })} /></div>
          <div className="space-y-1"><Label htmlFor="a-email">Email</Label><Input id="a-email" type="email" value={f.email} onChange={(e) => setF({ ...f, email: e.target.value })} /></div>
          <div className="space-y-1"><Label htmlFor="a-region">Zone de recrutement : région</Label>
            <Choix id="a-region" className="w-full" value={f.regionCode ?? ""} onChange={(v) => setF({ ...f, regionCode: v, districtCode: "" })}>
              <option value="">Non précisée</option>{regions.data?.map((r) => <option key={r.code} value={r.code}>{r.nom}</option>)}</Choix></div>
          <div className="space-y-1"><Label htmlFor="a-district">District</Label>
            <Choix id="a-district" className="w-full" value={f.districtCode ?? ""} onChange={(v) => setF({ ...f, districtCode: v })} disabled={!f.regionCode}>
              <option value="">Toute la région</option>{districts.data?.map((d) => <option key={d.code} value={d.code}>{d.nom}</option>)}</Choix></div>
        </form>
        <DialogFooter><Button variant="outline" onClick={() => onOpenChange(false)}>Annuler</Button>
          <Button type="submit" form="f-agent" disabled={m.isPending || !f.nom.trim()}>{m.isPending ? "Enregistrement…" : agent ? "Enregistrer" : "Ajouter au vivier"}</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

/** Liste filtrable des personnes disponibles du vivier, en choix unique (chef) ou multiple (agents). */
export function SelecteurAgents({ agents, multiple, choisis, onChange, exclus = [], regions, districts }: {
  agents: AgentTerrain[]; multiple: boolean; choisis: number[]; onChange: (ids: number[]) => void; exclus?: number[]; regions?: Region[]; districts?: District[];
}) {
  const [texte, setTexte] = useState("");
  const [region, setRegion] = useState("");
  const liste = useMemo(() => agents.filter((a) => !exclus.includes(a.id))
    .filter((a) => !region || a.regionCode === region || !a.regionCode)
    .filter((a) => !texte || `${a.nom} ${a.prenom ?? ""} ${a.telephone ?? ""}`.toLowerCase().includes(texte.toLowerCase())), [agents, exclus, region, texte]);
  const basculer = (id: number) => onChange(multiple ? (choisis.includes(id) ? choisis.filter((x) => x !== id) : [...choisis, id]) : [id]);
  const codesRegions = new Set(agents.map((a) => a.regionCode).filter(Boolean));
  return (
    <div className="space-y-2">
      <div className="flex flex-wrap gap-2">
        <Input placeholder="Nom, prénom ou téléphone" value={texte} onChange={(e) => setTexte(e.target.value)} className="min-w-40 flex-1" aria-label="Rechercher une personne" />
        {codesRegions.size > 1 && <Choix value={region} onChange={setRegion} aria-label="Région de recrutement"><option value="">Toutes les régions</option>
          {regions?.filter((r) => codesRegions.has(r.code)).map((r) => <option key={r.code} value={r.code}>{r.nom}</option>)}</Choix>}
      </div>
      {liste.length === 0 ? <Vide>Aucune personne disponible. Importez ou ajoutez des agents au vivier.</Vide> : (
        <ul className="max-h-60 divide-y overflow-y-auto rounded-md border">{liste.map((a) => (
          <li key={a.id}><label className={`flex cursor-pointer items-center gap-3 px-3 py-2 text-sm hover:bg-muted/60 ${choisis.includes(a.id) ? "bg-primary/5" : ""}`}>
            <input type={multiple ? "checkbox" : "radio"} name={multiple ? undefined : "chef"} checked={choisis.includes(a.id)} onChange={() => basculer(a.id)} />
            <span className="min-w-0 flex-1 truncate font-medium">{nomComplet(a)}</span>
            <span className="text-xs text-muted-foreground">{a.telephone ?? ""}</span>
            <span className="hidden text-xs text-muted-foreground sm:inline">{libelleZone(a.regionCode, a.districtCode, regions, districts)}</span>
          </label></li>))}
        </ul>)}
    </div>
  );
}

/** Comptes de tablette créés : affichés une seule fois, à exporter et à remettre en main propre. */
export function DialogueComptes({ titre, comptes, onClose }: { titre: string; comptes: CompteGenere[] | null; onClose: () => void }) {
  return (
    <Dialog open={!!comptes} onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader><DialogTitle>{titre}</DialogTitle>
          <DialogDescription>Identifiant et mot de passe à saisir sur la tablette CSPro. Les mots de passe ne seront plus affichés : exportez ce tableau et remettez-le en main propre.</DialogDescription></DialogHeader>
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
