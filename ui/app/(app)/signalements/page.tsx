"use client";

import { Suspense, useState } from "react";
import { useSearchParams } from "next/navigation";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Chargement, Choix, EnTete, Erreur, TONS, Tuile, Vide, dateHeure } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { apiClient, messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import {
  LIBELLES_CATEGORIE, LIBELLES_PRIORITE, LIBELLES_RESPONSABLE, LIBELLES_ROLE, LIBELLES_STATUT_SIGNALEMENT,
  type CategorieSignalement, type PrioriteSignalement, type ResponsableSignalement, type Role, type Signalement, type SignalementSaisi, type StatutSignalement,
} from "@/lib/types";

const CATEGORIES = Object.keys(LIBELLES_CATEGORIE) as CategorieSignalement[];
const RESPONSABLES = Object.keys(LIBELLES_RESPONSABLE) as ResponsableSignalement[];
const STATUTS = Object.keys(LIBELLES_STATUT_SIGNALEMENT) as StatutSignalement[];
const PRIORITES = Object.keys(LIBELLES_PRIORITE) as PrioriteSignalement[];
const TON_STATUT: Record<StatutSignalement, "default" | "secondary" | "outline" | "destructive"> = { A_TRAITER: "outline", EN_COURS: "default", RESOLU: "secondary", REJETE: "destructive" };
const TON_PRIORITE: Record<PrioriteSignalement, string> = { BASSE: "text-muted-foreground", NORMALE: "", HAUTE: "font-semibold text-red-700" };

export function StatutSignalementBadge({ s }: { s: StatutSignalement }) { return <Badge variant={TON_STATUT[s]}>{LIBELLES_STATUT_SIGNALEMENT[s]}</Badge>; }

export default function PageSignalements() {
  return <Suspense fallback={<Chargement />}><Signalements /></Suspense>;
}

function Signalements() {
  const params = useSearchParams();
  const { utilisateur, a } = useAuth();
  const traitant = a("ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL", "CONTROLEUR", "GEOMATICIEN");
  const qc = useQueryClient();
  const [statut, setStatut] = useState(params.get("statut") ?? "");
  const [responsable, setResponsable] = useState("");
  const [filtre, setFiltre] = useState("");
  const [nouveau, setNouveau] = useState(false);
  const [ouvertId, setOuvertId] = useState<number | null>(params.get("id") ? Number(params.get("id")) : null);
  const liste = useQuery({ queryKey: ["signalements", { statut, responsable }], queryFn: () => api.signalements({ statut: statut || undefined, responsable: responsable || undefined }), refetchInterval: 60_000 });
  const synthese = useQuery({ queryKey: ["signalements-synthese"], queryFn: api.syntheseSignalements, refetchInterval: 60_000 });
  const maj = () => { qc.invalidateQueries({ queryKey: ["signalements"] }); qc.invalidateQueries({ queryKey: ["signalements-synthese"] }); };
  const lignes = (liste.data ?? []).filter((s) => !filtre || `${s.id} ${s.titre} ${s.description ?? ""} ${s.communeNom ?? ""} ${s.communeCode ?? ""} ${s.preZdCode ?? ""} ${s.equipeCode ?? ""} ${s.creePar}`.toLowerCase().includes(filtre.toLowerCase()));
  const bascule = (s: string) => setStatut(statut === s ? "" : s);
  const sy = synthese.data;
  return (
    <>
      <EnTete titre="Signalements" description="Un problème vu sur le terrain ou au central (carte absente, limite erronée, tablette…) est affecté à un responsable et suivi jusqu'à sa résolution."
        actions={<>
          <BoutonExport nomFichier="signalements" disabled={!liste.data} colonnes={["N°", "Catégorie", "Titre", "Commune", "Code commune", "Pré-ZD", "Équipe", "Responsable", "Priorité", "Statut", "Ancienneté (jours)", "Créé par", "Créé le", "Réponse"]}
            lignes={() => lignes.map((s) => [s.id, LIBELLES_CATEGORIE[s.categorie], s.titre, s.communeNom ?? "", s.communeCode ?? "", s.preZdCode ?? "", s.equipeCode ?? "", LIBELLES_RESPONSABLE[s.responsable], LIBELLES_PRIORITE[s.priorite], LIBELLES_STATUT_SIGNALEMENT[s.statut], s.ancienneteJours, s.creePar, dateHeure(s.creeLe), s.reponse ?? ""])} />
          <Button onClick={() => setNouveau(true)}><Plus className="size-4" />Nouveau signalement</Button>
        </>} />
      {sy && <Card className="py-0"><CardContent className="grid grid-cols-2 divide-x p-0 md:grid-cols-5">
        <Tuile titre="À traiter" valeur={sy.aTraiter} ton={sy.aTraiter ? TONS.alerte : undefined} onClick={() => bascule("A_TRAITER")} actif={statut === "A_TRAITER"} />
        <Tuile titre="En cours" valeur={sy.enCours} onClick={() => bascule("EN_COURS")} actif={statut === "EN_COURS"} />
        <Tuile titre="Ouverts depuis plus de 7 jours" valeur={sy.plusDe7Jours} ton={sy.plusDe7Jours ? TONS.critique : undefined} detail="à relancer" />
        <Tuile titre="Résolus" valeur={sy.resolus} ton={TONS.ok} onClick={() => bascule("RESOLU")} actif={statut === "RESOLU"} />
        <Tuile titre="Rejetés" valeur={sy.rejetes} onClick={() => bascule("REJETE")} actif={statut === "REJETE"} />
      </CardContent></Card>}
      {sy && sy.parDistrict.length > 0 && traitant && (
        <Card className="py-4"><CardContent className="flex flex-wrap items-center gap-2 px-4 text-sm">
          <span className="font-medium">Ouverts par district :</span>
          {sy.parDistrict.map((d) => <Badge key={d.districtCode} variant="outline">{d.districtNom} · {d.ouverts}{d.ancienneteMax >= 7 ? ` (${d.ancienneteMax} j)` : ""}</Badge>)}
          <span className="ms-auto text-muted-foreground">Par responsable : {RESPONSABLES.filter((r) => sy.parResponsable[r]).map((r) => `${LIBELLES_RESPONSABLE[r]} ${sy.parResponsable[r]}`).join(" · ") || "—"}</span>
        </CardContent></Card>)}
      <Card><CardContent className="space-y-4">
        <div className="flex flex-wrap gap-2">
          <Choix value={statut} onChange={setStatut} aria-label="Filtrer par statut"><option value="">Tous les statuts</option>{STATUTS.map((s) => <option key={s} value={s}>{LIBELLES_STATUT_SIGNALEMENT[s]}</option>)}</Choix>
          <Choix value={responsable} onChange={setResponsable} aria-label="Filtrer par responsable"><option value="">Tous les responsables</option>{RESPONSABLES.map((r) => <option key={r} value={r}>{LIBELLES_RESPONSABLE[r]}</option>)}</Choix>
          <Input placeholder="Titre, commune, pré-ZD, équipe, auteur" value={filtre} onChange={(e) => setFiltre(e.target.value)} className="max-w-sm" aria-label="Filtrer les signalements" />
        </div>
        {liste.error ? <Erreur erreur={liste.error} /> : !liste.data ? <Chargement /> : lignes.length === 0 ? <Vide>{liste.data.length === 0 ? "Aucun signalement dans votre périmètre. Cliquez « Nouveau signalement » pour en créer un." : "Aucun signalement pour ces filtres."}</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>N°</TableHead><TableHead>Catégorie</TableHead><TableHead>Titre</TableHead><TableHead>Où</TableHead><TableHead>Équipe</TableHead><TableHead>Responsable</TableHead><TableHead>Priorité</TableHead><TableHead>Statut</TableHead><TableHead className="text-right">Jours</TableHead><TableHead>Créé par</TableHead></TableRow></TableHeader>
            <TableBody>{lignes.map((s) => (
              <TableRow key={s.id} className="cursor-pointer" tabIndex={0} role="button" aria-label={`Ouvrir le signalement ${s.id}`} onClick={() => setOuvertId(s.id)} onKeyDown={(e) => { if (e.key === "Enter") setOuvertId(s.id); }}>
                <TableCell className="tabular-nums text-primary">{s.id}</TableCell>
                <TableCell>{LIBELLES_CATEGORIE[s.categorie]}</TableCell>
                <TableCell className="font-medium">{s.titre}</TableCell>
                <TableCell>{s.communeNom ?? s.communeCode ?? "—"}{s.preZdCode && <span className="text-muted-foreground"> · {s.preZdCode}</span>}</TableCell>
                <TableCell>{s.equipeCode ?? "—"}</TableCell>
                <TableCell>{LIBELLES_RESPONSABLE[s.responsable]}</TableCell>
                <TableCell className={TON_PRIORITE[s.priorite]}>{LIBELLES_PRIORITE[s.priorite]}</TableCell>
                <TableCell><StatutSignalementBadge s={s.statut} /></TableCell>
                <TableCell className={`text-right tabular-nums ${s.ancienneteJours >= 7 && (s.statut === "A_TRAITER" || s.statut === "EN_COURS") ? "font-semibold text-red-700" : ""}`}>{s.ancienneteJours}</TableCell>
                <TableCell className="text-muted-foreground">{s.creePar}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>)}
      </CardContent></Card>
      <NouveauSignalement open={nouveau} onClose={() => setNouveau(false)} onCree={(s) => { setNouveau(false); maj(); setOuvertId(s.id); }} role={utilisateur?.role} equipeId={utilisateur?.equipeId} />
      <DetailSignalement id={ouvertId} onClose={() => setOuvertId(null)} traitant={traitant} onChange={maj} />
    </>
  );
}

function NouveauSignalement({ open, onClose, onCree, role, equipeId }: { open: boolean; onClose: () => void; onCree: (s: Signalement) => void; role?: Role; equipeId?: number }) {
  const tablette = role === "CHEF_EQUIPE" || role === "AGENT";
  const [f, setF] = useState<SignalementSaisi>({ categorie: "CARTE_ABSENTE", titre: "", priorite: "NORMALE" });
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes(), enabled: open && !tablette });
  const preZd = useQuery({ queryKey: ["pre-zd", { equipeId }], queryFn: () => api.preZd({ equipeId }), enabled: open && role === "CHEF_EQUIPE" && !!equipeId });
  const ilots = useQuery({ queryKey: ["mes-ilots"], queryFn: api.mesIlots, enabled: open && role === "AGENT" });
  const preZdAgent = Array.from(new Set((ilots.data ?? []).map((i) => i.preZdCode))).sort();
  const creer = useMutation({ mutationFn: () => api.creerSignalement({ ...f, titre: f.titre.trim(), description: f.description?.trim() || undefined, communeCode: f.communeCode || undefined, preZdCode: f.preZdCode || undefined }),
    onSuccess: (s) => { toast.success(`Signalement n° ${s.id} enregistré, affecté à ${LIBELLES_RESPONSABLE[s.responsable]}`); setF({ categorie: "CARTE_ABSENTE", titre: "", priorite: "NORMALE" }); onCree(s); }, onError: (e) => toast.error(messageErreur(e)) });
  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-h-[90vh] overflow-y-auto">
        <DialogHeader><DialogTitle>Nouveau signalement</DialogTitle>
          <DialogDescription>Décrivez le problème : il sera affecté au responsable de sa catégorie (labo SIG, cellule carto, informatique), qui répondra ici.</DialogDescription></DialogHeader>
        <div className="grid gap-3">
          <div className="grid gap-1.5"><Label htmlFor="sg-cat">Catégorie</Label>
            <Choix id="sg-cat" value={f.categorie} onChange={(v) => setF({ ...f, categorie: v as CategorieSignalement })}>{CATEGORIES.map((c) => <option key={c} value={c}>{LIBELLES_CATEGORIE[c]}</option>)}</Choix></div>
          <div className="grid gap-1.5"><Label htmlFor="sg-titre">Titre</Label><Input id="sg-titre" maxLength={200} value={f.titre} onChange={(e) => setF({ ...f, titre: e.target.value })} placeholder="Ex. : la carte de la pré-ZD 03 ne s'affiche pas" /></div>
          <div className="grid gap-1.5"><Label htmlFor="sg-desc">Description</Label><Textarea id="sg-desc" rows={4} value={f.description ?? ""} onChange={(e) => setF({ ...f, description: e.target.value })} placeholder="Ce que vous voyez, depuis quand, ce que vous avez déjà essayé" /></div>
          {!tablette && <div className="grid gap-1.5"><Label htmlFor="sg-commune">Commune concernée</Label>
            <Choix id="sg-commune" value={f.communeCode ?? ""} onChange={(v) => setF({ ...f, communeCode: v })}><option value="">— aucune en particulier —</option>{(communes.data ?? []).map((c) => <option key={c.code} value={c.code}>{c.code} · {c.nom}</option>)}</Choix></div>}
          {role === "CHEF_EQUIPE" && <div className="grid gap-1.5"><Label htmlFor="sg-prezd">Pré-ZD concernée</Label>
            <Choix id="sg-prezd" value={f.preZdCode ?? ""} onChange={(v) => setF({ ...f, preZdCode: v })}><option value="">— toute l&apos;équipe —</option>{(preZd.data ?? []).map((p) => <option key={p.code} value={p.code}>{p.code}{p.communeNom ? ` · ${p.communeNom}` : ""}</option>)}</Choix></div>}
          {role === "AGENT" && preZdAgent.length > 0 && <div className="grid gap-1.5"><Label htmlFor="sg-prezd">Pré-ZD concernée</Label>
            <Choix id="sg-prezd" value={f.preZdCode ?? ""} onChange={(v) => setF({ ...f, preZdCode: v })}><option value="">— toute l&apos;équipe —</option>{preZdAgent.map((p) => <option key={p} value={p}>{p}</option>)}</Choix></div>}
          {!tablette && <div className="grid gap-1.5"><Label htmlFor="sg-prezd-code">Pré-ZD (code, facultatif)</Label><Input id="sg-prezd-code" value={f.preZdCode ?? ""} onChange={(e) => setF({ ...f, preZdCode: e.target.value.trim() })} placeholder="Ex. : 1161401" /></div>}
          <div className="grid gap-1.5"><Label htmlFor="sg-prio">Priorité</Label>
            <Choix id="sg-prio" value={f.priorite ?? "NORMALE"} onChange={(v) => setF({ ...f, priorite: v as PrioriteSignalement })}>{PRIORITES.map((p) => <option key={p} value={p}>{LIBELLES_PRIORITE[p]}</option>)}</Choix></div>
        </div>
        <DialogFooter><Button variant="outline" onClick={onClose}>Annuler</Button>
          <Button disabled={!f.titre.trim() || creer.isPending} onClick={() => creer.mutate()}>Enregistrer</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function DetailSignalement({ id, onClose, traitant, onChange }: { id: number | null; onClose: () => void; traitant: boolean; onChange: () => void }) {
  const q = useQuery({ queryKey: ["signalement", id], queryFn: () => api.signalement(id!), enabled: id !== null });
  const s = q.data;
  const [texte, setTexte] = useState("");
  const photo = useQuery({ queryKey: ["signalement-photo", s?.id, s?.modifieLe], enabled: !!s?.photo,
    queryFn: async () => URL.createObjectURL((await apiClient.get(api.urlPhotoSignalement(s!.id), { responseType: "blob" })).data as Blob) });
  const rafraichir = () => { q.refetch(); onChange(); };
  const commenter = useMutation({ mutationFn: () => api.commenterSignalement(s!.id, texte.trim()), onSuccess: () => { setTexte(""); rafraichir(); }, onError: (e) => toast.error(messageErreur(e)) });
  const deposer = useMutation({ mutationFn: (f: File) => api.deposerPhotoSignalement(s!.id, f), onSuccess: () => { toast.success("Photo jointe"); rafraichir(); }, onError: (e) => toast.error(messageErreur(e)) });
  return (
    <Sheet open={id !== null} onOpenChange={(o) => !o && onClose()}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-2xl">
        <SheetHeader><SheetTitle>{s ? `Signalement n° ${s.id} · ${s.titre}` : "Signalement"}</SheetTitle>
          <SheetDescription>{s ? `${LIBELLES_CATEGORIE[s.categorie]} · créé par ${s.creePar}${s.creeParRole ? ` (${LIBELLES_ROLE[s.creeParRole as Role] ?? s.creeParRole})` : ""} le ${dateHeure(s.creeLe)}` : ""}</SheetDescription></SheetHeader>
        {q.error ? <div className="px-4"><Erreur erreur={q.error} /></div> : !s ? <div className="px-4"><Chargement /></div> : (
          <div className="space-y-4 px-4 pb-6 text-sm">
            <div className="flex flex-wrap items-center gap-2"><StatutSignalementBadge s={s.statut} /><Badge variant="outline">{LIBELLES_RESPONSABLE[s.responsable]}</Badge><Badge variant="outline" className={TON_PRIORITE[s.priorite]}>Priorité {LIBELLES_PRIORITE[s.priorite].toLowerCase()}</Badge>
              <span className="text-muted-foreground">{s.ancienneteJours} jour{s.ancienneteJours > 1 ? "s" : ""}{s.resoluLe ? ` · clos le ${dateHeure(s.resoluLe)}` : ""}</span></div>
            <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1">
              <dt className="text-muted-foreground">Où</dt><dd>{s.communeNom ? `${s.communeNom} (${s.communeCode})` : s.communeCode ?? "—"}{s.preZdCode ? ` · pré-ZD ${s.preZdCode}` : ""}{s.equipeCode ? ` · équipe ${s.equipeCode}` : ""}</dd>
              {s.prisEnChargePar && <><dt className="text-muted-foreground">Pris en charge par</dt><dd>{s.prisEnChargePar}</dd></>}
            </dl>
            {s.description && <p className="whitespace-pre-wrap rounded-md bg-muted/40 p-3">{s.description}</p>}
            {s.reponse && <div className="rounded-md border border-emerald-200 bg-emerald-50/50 p-3"><span className="font-medium">Réponse du responsable : </span><span className="whitespace-pre-wrap">{s.reponse}</span></div>}
            {s.photo && photo.data && <a href={photo.data} target="_blank" rel="noreferrer">
              {/* eslint-disable-next-line @next/next/no-img-element -- image protégée par jeton, chargée en blob */}
              <img src={photo.data} alt={`Photo du signalement ${s.id}`} className="max-h-72 rounded-md border object-contain" /></a>}
            <div className="flex flex-wrap items-center gap-2">
              <Label htmlFor="sg-photo" className="text-muted-foreground">{s.photo ? "Remplacer la photo" : "Joindre une photo"} (JPEG, PNG, WebP, 5 Mo max)</Label>
              <Input id="sg-photo" type="file" accept="image/jpeg,image/png,image/webp" className="max-w-xs" disabled={deposer.isPending} onChange={(e) => { const f = e.target.files?.[0]; if (f) deposer.mutate(f); e.target.value = ""; }} />
            </div>
            {traitant && <Traitement key={`${s.id}-${s.modifieLe}`} s={s} onFait={rafraichir} />}
            <div className="space-y-2">
              <div className="font-medium">Échanges ({s.commentaires.length})</div>
              {s.commentaires.length === 0 ? <p className="text-muted-foreground">Aucun échange pour l&apos;instant.</p> : s.commentaires.map((c) => (
                <div key={c.id} className="rounded-md border p-2"><div className="text-xs text-muted-foreground">{c.auteur}{c.role ? ` (${LIBELLES_ROLE[c.role as Role] ?? c.role})` : ""} · {dateHeure(c.le)}</div><div className="whitespace-pre-wrap">{c.texte}</div></div>))}
              <div className="flex gap-2"><Textarea rows={2} value={texte} onChange={(e) => setTexte(e.target.value)} placeholder="Ajouter un échange (question, précision, relance)" aria-label="Nouvel échange" />
                <Button variant="outline" disabled={!texte.trim() || commenter.isPending} onClick={() => commenter.mutate()}>Envoyer</Button></div>
            </div>
          </div>)}
      </SheetContent>
    </Sheet>
  );
}

/** Formulaire de prise en charge (responsable, statut, priorité, réponse), remonté à chaque modification du signalement. */
function Traitement({ s, onFait }: { s: Signalement; onFait: () => void }) {
  const [t, setT] = useState({ responsable: s.responsable, statut: s.statut, priorite: s.priorite, reponse: s.reponse ?? "" });
  const traiter = useMutation({ mutationFn: () => api.traiterSignalement(s.id, { ...t, reponse: t.reponse.trim() }), onSuccess: () => { toast.success("Signalement mis à jour"); onFait(); }, onError: (e) => toast.error(messageErreur(e)) });
  return (
    <Card className="py-4"><CardContent className="grid gap-3 px-4">
      <div className="font-medium">Traitement</div>
      <div className="grid gap-3 sm:grid-cols-3">
        <div className="grid gap-1.5"><Label htmlFor="t-resp">Responsable</Label><Choix id="t-resp" value={t.responsable} onChange={(v) => setT({ ...t, responsable: v as ResponsableSignalement })}>{RESPONSABLES.map((r) => <option key={r} value={r}>{LIBELLES_RESPONSABLE[r]}</option>)}</Choix></div>
        <div className="grid gap-1.5"><Label htmlFor="t-statut">Statut</Label><Choix id="t-statut" value={t.statut} onChange={(v) => setT({ ...t, statut: v as StatutSignalement })}>{STATUTS.map((x) => <option key={x} value={x}>{LIBELLES_STATUT_SIGNALEMENT[x]}</option>)}</Choix></div>
        <div className="grid gap-1.5"><Label htmlFor="t-prio">Priorité</Label><Choix id="t-prio" value={t.priorite} onChange={(v) => setT({ ...t, priorite: v as PrioriteSignalement })}>{PRIORITES.map((x) => <option key={x} value={x}>{LIBELLES_PRIORITE[x]}</option>)}</Choix></div>
      </div>
      <div className="grid gap-1.5"><Label htmlFor="t-rep">Réponse (obligatoire pour résoudre ou rejeter)</Label><Textarea id="t-rep" rows={3} value={t.reponse} onChange={(e) => setT({ ...t, reponse: e.target.value })} /></div>
      <div><Button size="sm" disabled={traiter.isPending} onClick={() => traiter.mutate()}>Enregistrer le traitement</Button></div>
    </CardContent></Card>
  );
}
