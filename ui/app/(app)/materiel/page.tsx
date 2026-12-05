"use client";

import { Suspense, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ArrowLeftRight, Download, History, Pencil, Plus, Upload } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Chargement, Choix, EnTete, Erreur, TONS, Tuile, Vide, dateHeure } from "@/components/commun/commun";
import { nomComplet } from "@/components/commun/equipes";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import { LIBELLES_ETAT_EQUIPEMENT, LIBELLES_MOUVEMENT, LIBELLES_TYPE_EQUIPEMENT, type Equipement, type EquipementSaisi, type EtatEquipement, type MouvementSaisi, type ResultatImportMateriel, type TypeEquipement, type TypeMouvement } from "@/lib/types";

const TYPES = Object.keys(LIBELLES_TYPE_EQUIPEMENT) as TypeEquipement[];
const ETATS = Object.keys(LIBELLES_ETAT_EQUIPEMENT) as EtatEquipement[];
const TON_ETAT: Record<EtatEquipement, string | undefined> = { EN_STOCK: undefined, REMIS: TONS.info, EN_PANNE: TONS.alerte, PERDU: TONS.alerte, RETIRE: undefined };

export default function PageMateriel() { return <Suspense fallback={<Chargement />}><Materiel /></Suspense>; }

function Materiel() {
  const { a } = useAuth();
  const gerer = a("ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL");
  const params = useSearchParams();
  const [appareil, setAppareil] = useState(params.get("appareil") ?? "");
  const [type, setType] = useState("");
  const [etat, setEtat] = useState("");
  const [texte, setTexte] = useState("");
  const [edition, setEdition] = useState<{ ouvert: boolean; e: Equipement | null }>({ ouvert: false, e: null });
  const [mouvement, setMouvement] = useState<Equipement | null>(null);
  const [historique, setHistorique] = useState<Equipement | null>(null);
  const [importOuvert, setImportOuvert] = useState(false);
  const q = useQuery({ queryKey: ["materiel", { type, etat, appareil }], queryFn: () => api.materiel({ type: type || undefined, etat: etat || undefined, appareil: appareil || undefined }) });
  const t = q.data;
  const lignes = (t?.lignes ?? []).filter((e) => !texte || `${e.numeroSerie} ${e.modele ?? ""} ${e.identifiantAppareil ?? ""} ${e.detenteur ?? ""} ${e.detenteurLogin ?? ""} ${e.equipeCode ?? ""}`.toLowerCase().includes(texte.toLowerCase()));
  return (
    <>
      <EnTete titre="Matériel" description="Registre des tablettes, power banks, GPS, cartes SIM et chargeurs : remise et retour par agent ou équipe, pannes, pertes et retraits. L'identifiant d'appareil d'une tablette (celui que CSWeb voit à la synchronisation) permet de la retrouver depuis le menu Appareils."
        actions={<>
          <BoutonExport nomFichier="materiel" disabled={!t} colonnes={["Type", "N° de série", "Modèle", "Identifiant appareil", "État", "Détenteur", "Login", "Équipe", "Région", "District", "Remis le", "Commentaire"]}
            lignes={() => lignes.map((e) => [LIBELLES_TYPE_EQUIPEMENT[e.type], e.numeroSerie, e.modele, e.identifiantAppareil, LIBELLES_ETAT_EQUIPEMENT[e.etat], e.detenteur, e.detenteurLogin, e.equipeCode, e.regionCode, e.districtCode, e.remisLe ? dateHeure(e.remisLe) : "", e.commentaire])} />
          {gerer && <Button variant="outline" onClick={() => setImportOuvert(true)}><Upload className="size-4" />Importer</Button>}
          {gerer && <Button onClick={() => setEdition({ ouvert: true, e: null })}><Plus className="size-4" />Ajouter un équipement</Button>}
        </>} />
      {t && <Card className="py-0"><CardContent className="grid grid-cols-2 divide-x p-0 md:grid-cols-3 lg:grid-cols-6">
        <Tuile titre="Équipements" valeur={t.total} onClick={() => setEtat("")} actif={!etat} />
        {ETATS.filter((x) => x !== "RETIRE").map((x) => <Tuile key={x} titre={LIBELLES_ETAT_EQUIPEMENT[x]} valeur={t.parEtat[x] ?? 0} ton={(t.parEtat[x] ?? 0) ? TON_ETAT[x] : undefined} onClick={() => setEtat(etat === x ? "" : x)} actif={etat === x} />)}
        <Tuile titre="Tablettes sans identifiant" valeur={t.tablettesSansIdentifiant} ton={t.tablettesSansIdentifiant ? TONS.alerte : undefined} detail="à renseigner pour relier aux synchros" />
      </CardContent></Card>}
      <Card><CardContent className="space-y-4">
        <div className="flex flex-wrap gap-2">
          <Choix value={type} onChange={setType} aria-label="Filtrer par type"><option value="">Tous les types</option>{TYPES.map((x) => <option key={x} value={x}>{LIBELLES_TYPE_EQUIPEMENT[x]}</option>)}</Choix>
          <Choix value={etat} onChange={setEtat} aria-label="Filtrer par état"><option value="">Tous les états</option>{ETATS.map((x) => <option key={x} value={x}>{LIBELLES_ETAT_EQUIPEMENT[x]}</option>)}</Choix>
          <Input placeholder="N° de série, modèle, identifiant, détenteur, équipe" value={texte} onChange={(e) => setTexte(e.target.value)} className="max-w-sm" aria-label="Rechercher" />
          {appareil && <Badge variant="secondary" className="cursor-pointer" onClick={() => setAppareil("")} title="Retirer le filtre">appareil {appareil} ×</Badge>}
        </div>
        {q.error ? <Erreur erreur={q.error} /> : !t ? <Chargement /> : lignes.length === 0 ? <Vide>{t.total === 0 ? (appareil ? "Aucune tablette du registre ne porte cet identifiant d'appareil : renseignez-le sur la fiche de la tablette." : "Aucun équipement au registre : ajoutez-les un à un ou importez le CSV.") : "Aucun équipement pour ce filtre."}</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Type</TableHead><TableHead>N° de série</TableHead><TableHead>Modèle</TableHead><TableHead>Identifiant appareil</TableHead><TableHead>État</TableHead><TableHead>Détenteur</TableHead><TableHead>Équipe</TableHead><TableHead>Remis le</TableHead><TableHead /></TableRow></TableHeader>
            <TableBody>{lignes.map((e) => (
              <TableRow key={e.id} className={e.etat === "EN_PANNE" || e.etat === "PERDU" ? "bg-orange-50" : e.etat === "RETIRE" ? "text-muted-foreground" : undefined}>
                <TableCell>{LIBELLES_TYPE_EQUIPEMENT[e.type]}</TableCell>
                <TableCell className="font-medium">{e.numeroSerie}</TableCell>
                <TableCell>{e.modele ?? "—"}</TableCell>
                <TableCell className="font-mono text-xs">{e.identifiantAppareil ?? <span className="font-sans text-muted-foreground">—</span>}</TableCell>
                <TableCell><Badge variant={e.etat === "REMIS" ? "default" : e.etat === "EN_STOCK" ? "secondary" : "outline"} style={TON_ETAT[e.etat] && e.etat !== "REMIS" ? { color: TON_ETAT[e.etat] } : undefined}>{LIBELLES_ETAT_EQUIPEMENT[e.etat]}</Badge></TableCell>
                <TableCell>{e.detenteur ? <>{e.detenteur}{e.detenteurLogin && <span className="ml-1 font-mono text-xs text-muted-foreground">{e.detenteurLogin}</span>}</> : <span className="text-muted-foreground">—</span>}</TableCell>
                <TableCell>{e.equipeCode ? <Link href={`/equipes/${e.equipeId}`} className="underline-offset-4 hover:underline">{e.equipeCode}</Link> : "—"}</TableCell>
                <TableCell className="text-xs">{e.remisLe ? dateHeure(e.remisLe) : "—"}</TableCell>
                <TableCell className="whitespace-nowrap">
                  <Button size="icon" variant="ghost" aria-label={`Historique de ${e.numeroSerie}`} title="Historique des mouvements" onClick={() => setHistorique(e)}><History className="size-4" /></Button>
                  {gerer && e.etat !== "RETIRE" && <Button size="icon" variant="ghost" aria-label={`Mouvement pour ${e.numeroSerie}`} title="Remise, retour, panne, perte…" onClick={() => setMouvement(e)}><ArrowLeftRight className="size-4" /></Button>}
                  {gerer && <Button size="icon" variant="ghost" aria-label={`Modifier ${e.numeroSerie}`} title="Modifier" onClick={() => setEdition({ ouvert: true, e })}><Pencil className="size-4" /></Button>}
                </TableCell>
              </TableRow>))}
            </TableBody></Table></div>
        )}
      </CardContent></Card>
      {gerer && <DialogueEquipement ouvert={edition.ouvert} equipement={edition.e} onOpenChange={(o) => setEdition({ ouvert: o, e: o ? edition.e : null })} />}
      {gerer && <DialogueMouvement equipement={mouvement} onOpenChange={(o) => { if (!o) setMouvement(null); }} />}
      <HistoriqueEquipement equipement={historique} onOpenChange={(o) => { if (!o) setHistorique(null); }} />
      {gerer && <DialogueImportMateriel ouvert={importOuvert} onOpenChange={setImportOuvert} />}
    </>
  );
}

function DialogueEquipement({ ouvert, equipement, onOpenChange }: { ouvert: boolean; equipement: Equipement | null; onOpenChange: (o: boolean) => void }) {
  const qc = useQueryClient();
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions, enabled: ouvert });
  const districts = useQuery({ queryKey: ["districts"], queryFn: () => api.districts(), enabled: ouvert });
  const vierge: EquipementSaisi = { type: "TABLETTE", numeroSerie: "", modele: "", identifiantAppareil: "", regionCode: "", districtCode: "", commentaire: "" };
  const [f, setF] = useState<EquipementSaisi>(vierge);
  const [pour, setPour] = useState<number | null | undefined>(undefined);
  if (ouvert && pour !== (equipement?.id ?? null)) {
    setPour(equipement?.id ?? null);
    setF(equipement ? { type: equipement.type, numeroSerie: equipement.numeroSerie, modele: equipement.modele ?? "", identifiantAppareil: equipement.identifiantAppareil ?? "", regionCode: equipement.regionCode ?? "", districtCode: equipement.districtCode ?? "", commentaire: equipement.commentaire ?? "" } : vierge);
  }
  const m = useMutation({
    mutationFn: () => (equipement ? api.modifierEquipement(equipement.id, f) : api.creerEquipement(f)),
    onSuccess: (e) => { toast.success(`${LIBELLES_TYPE_EQUIPEMENT[e.type]} ${e.numeroSerie} ${equipement ? "modifié" : "ajouté au registre"}`); qc.invalidateQueries({ queryKey: ["materiel"] }); onOpenChange(false); setPour(undefined); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const maj = (p: Partial<EquipementSaisi>) => setF((x) => ({ ...x, ...p }));
  return (
    <Dialog open={ouvert} onOpenChange={(o) => { onOpenChange(o); if (!o) setPour(undefined); }}>
      <DialogContent>
        <DialogHeader><DialogTitle>{equipement ? `Modifier ${equipement.numeroSerie}` : "Ajouter un équipement"}</DialogTitle>
          <DialogDescription>Le numéro de série identifie l&apos;équipement. Pour une tablette, l&apos;identifiant d&apos;appareil est celui que CSWeb enregistre à chaque synchronisation (menu Appareils).</DialogDescription></DialogHeader>
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1"><Label htmlFor="eq-type">Type</Label><Choix id="eq-type" value={f.type} onChange={(v) => maj({ type: v as TypeEquipement })} className="w-full">{TYPES.map((x) => <option key={x} value={x}>{LIBELLES_TYPE_EQUIPEMENT[x]}</option>)}</Choix></div>
          <div className="space-y-1"><Label htmlFor="eq-serie">N° de série</Label><Input id="eq-serie" value={f.numeroSerie} onChange={(e) => maj({ numeroSerie: e.target.value })} /></div>
          <div className="space-y-1"><Label htmlFor="eq-modele">Modèle</Label><Input id="eq-modele" value={f.modele ?? ""} onChange={(e) => maj({ modele: e.target.value })} /></div>
          <div className="space-y-1"><Label htmlFor="eq-app">Identifiant d&apos;appareil (CSWeb)</Label><Input id="eq-app" value={f.identifiantAppareil ?? ""} onChange={(e) => maj({ identifiantAppareil: e.target.value })} className="font-mono" /></div>
          {(regions.data ?? []).length > 0 && <div className="space-y-1"><Label htmlFor="eq-region">Région (stock)</Label><Choix id="eq-region" value={f.regionCode ?? ""} onChange={(v) => maj({ regionCode: v, districtCode: "" })} className="w-full"><option value="">—</option>{(regions.data ?? []).map((r) => <option key={r.code} value={r.code}>{r.code} · {r.nom}</option>)}</Choix></div>}
          {(districts.data ?? []).length > 0 && <div className="space-y-1"><Label htmlFor="eq-district">District (stock)</Label><Choix id="eq-district" value={f.districtCode ?? ""} onChange={(v) => maj({ districtCode: v })} className="w-full"><option value="">—</option>{(districts.data ?? []).filter((d) => !f.regionCode || d.regionCode === f.regionCode).map((d) => <option key={d.code} value={d.code}>{d.code} · {d.nom}</option>)}</Choix></div>}
          <div className="space-y-1 sm:col-span-2"><Label htmlFor="eq-com">Commentaire</Label><Input id="eq-com" value={f.commentaire ?? ""} onChange={(e) => maj({ commentaire: e.target.value })} /></div>
        </div>
        <DialogFooter><Button variant="outline" onClick={() => onOpenChange(false)}>Annuler</Button><Button disabled={!f.numeroSerie.trim() || m.isPending} onClick={() => m.mutate()}>{equipement ? "Enregistrer" : "Ajouter"}</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function DialogueMouvement({ equipement, onOpenChange }: { equipement: Equipement | null; onOpenChange: (o: boolean) => void }) {
  const qc = useQueryClient();
  const ouvert = !!equipement;
  const [type, setType] = useState<TypeMouvement>("REMISE");
  const [agent, setAgent] = useState("");
  const [equipe, setEquipe] = useState("");
  const [commentaire, setCommentaire] = useState("");
  const [pour, setPour] = useState<number | null>(null);
  if (equipement && pour !== equipement.id) { setPour(equipement.id); setType(equipement.etat === "REMIS" || equipement.etat === "EN_PANNE" || equipement.etat === "PERDU" ? "RETOUR" : "REMISE"); setAgent(""); setEquipe(""); setCommentaire(""); }
  const agents = useQuery({ queryKey: ["agents-terrain"], queryFn: () => api.agentsTerrain(), enabled: ouvert });
  const equipes = useQuery({ queryKey: ["equipes"], queryFn: api.equipes, enabled: ouvert });
  const m = useMutation({
    mutationFn: () => api.mouvementEquipement(equipement!.id, { type, agentTerrainId: type === "REMISE" && agent ? Number(agent) : null, equipeId: type === "REMISE" && equipe ? Number(equipe) : null, commentaire } satisfies MouvementSaisi),
    onSuccess: (e) => { toast.success(`${e.numeroSerie} : ${LIBELLES_MOUVEMENT[type].toLowerCase()} enregistrée, état ${LIBELLES_ETAT_EQUIPEMENT[e.etat].toLowerCase()}`); qc.invalidateQueries({ queryKey: ["materiel"] }); onOpenChange(false); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const choix: TypeMouvement[] = !equipement ? [] : equipement.etat === "EN_STOCK" ? ["REMISE", "PANNE", "PERTE", "RETRAIT"] : equipement.etat === "REMIS" ? ["RETOUR", "PANNE", "PERTE", "RETRAIT"] : equipement.etat === "EN_PANNE" ? ["REPARATION", "RETOUR", "PERTE", "RETRAIT"] : ["RETOUR", "RETRAIT"];
  return (
    <Dialog open={ouvert} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader><DialogTitle>Mouvement · {equipement ? `${LIBELLES_TYPE_EQUIPEMENT[equipement.type]} ${equipement.numeroSerie}` : ""}</DialogTitle>
          <DialogDescription>{equipement ? `État actuel : ${LIBELLES_ETAT_EQUIPEMENT[equipement.etat].toLowerCase()}${equipement.detenteur ? `, détenu par ${equipement.detenteur}` : ""}.` : ""}</DialogDescription></DialogHeader>
        <div className="space-y-3">
          <div className="space-y-1"><Label htmlFor="mv-type">Mouvement</Label><Choix id="mv-type" value={type} onChange={(v) => setType(v as TypeMouvement)} className="w-full">{choix.map((x) => <option key={x} value={x}>{LIBELLES_MOUVEMENT[x]}</option>)}</Choix></div>
          {type === "REMISE" && <>
            <div className="space-y-1"><Label htmlFor="mv-agent">Remis à l&apos;agent</Label><Choix id="mv-agent" value={agent} onChange={setAgent} className="w-full"><option value="">— (équipe seulement)</option>{(agents.data ?? []).map((x) => <option key={x.id} value={x.id}>{nomComplet(x)}{x.login ? ` · ${x.login}` : ""}{x.equipeCode ? ` · ${x.equipeCode}` : ""}</option>)}</Choix></div>
            <div className="space-y-1"><Label htmlFor="mv-equipe">ou à l&apos;équipe</Label><Choix id="mv-equipe" value={equipe} onChange={setEquipe} className="w-full"><option value="">— (déduite de l&apos;agent)</option>{(equipes.data ?? []).map((x) => <option key={x.id} value={x.id}>{x.code} · {x.nom}</option>)}</Choix></div>
          </>}
          <div className="space-y-1"><Label htmlFor="mv-com">Commentaire</Label><Input id="mv-com" value={commentaire} onChange={(e) => setCommentaire(e.target.value)} placeholder={type === "PANNE" ? "Nature de la panne" : type === "PERTE" ? "Circonstances" : ""} /></div>
        </div>
        <DialogFooter><Button variant="outline" onClick={() => onOpenChange(false)}>Annuler</Button><Button disabled={m.isPending || (type === "REMISE" && !agent && !equipe)} onClick={() => m.mutate()}>Enregistrer</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function HistoriqueEquipement({ equipement, onOpenChange }: { equipement: Equipement | null; onOpenChange: (o: boolean) => void }) {
  const q = useQuery({ queryKey: ["materiel", "mouvements", equipement?.id], queryFn: () => api.mouvementsEquipement(equipement!.id), enabled: !!equipement });
  return (
    <Sheet open={!!equipement} onOpenChange={onOpenChange}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-lg">
        <SheetHeader><SheetTitle>{equipement ? `${LIBELLES_TYPE_EQUIPEMENT[equipement.type]} ${equipement.numeroSerie}` : ""}</SheetTitle><SheetDescription>{equipement?.modele ?? ""}{equipement?.identifiantAppareil ? ` · appareil ${equipement.identifiantAppareil}` : ""}</SheetDescription></SheetHeader>
        <div className="px-4 pb-4">{q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : (
          <Table><TableHeader><TableRow><TableHead>Date</TableHead><TableHead>Mouvement</TableHead><TableHead>Agent / équipe</TableHead><TableHead>Par</TableHead><TableHead>Commentaire</TableHead></TableRow></TableHeader>
            <TableBody>{q.data.map((m) => <TableRow key={m.id}><TableCell className="text-xs">{dateHeure(m.faitLe)}</TableCell><TableCell>{LIBELLES_MOUVEMENT[m.type]}</TableCell><TableCell>{[m.agent, m.equipeCode].filter(Boolean).join(" · ") || "—"}</TableCell><TableCell className="text-xs">{m.faitPar}</TableCell><TableCell className="text-xs">{m.commentaire ?? ""}</TableCell></TableRow>)}</TableBody></Table>
        )}</div>
      </SheetContent>
    </Sheet>
  );
}

function DialogueImportMateriel({ ouvert, onOpenChange }: { ouvert: boolean; onOpenChange: (o: boolean) => void }) {
  const qc = useQueryClient();
  const [f, setF] = useState<File | null>(null);
  const [res, setRes] = useState<ResultatImportMateriel | null>(null);
  const importer = useMutation({
    mutationFn: (fichier: File) => api.importerMateriel(fichier),
    onSuccess: (r) => { setRes(r); qc.invalidateQueries({ queryKey: ["materiel"] }); toast.success(`${r.crees} équipement(s) ajouté(s), ${r.existants} déjà au registre${r.erreurs ? `, ${r.erreurs} ligne(s) en erreur` : ""}`); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  return (
    <Dialog open={ouvert} onOpenChange={(o) => { onOpenChange(o); if (!o) { setF(null); setRes(null); } }}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader><DialogTitle>Importer le matériel</DialogTitle>
          <DialogDescription>CSV avec en-tête type;numero_serie;modele;identifiant_appareil;zone (type : TABLETTE, POWER_BANK, GPS, CARTE_SIM, CHARGEUR, AUTRE ; zone : code région ou district du stock). Un numéro de série déjà au registre voit son modèle et son identifiant mis à jour.</DialogDescription></DialogHeader>
        <div className="flex flex-wrap items-end gap-3">
          <div className="space-y-1"><Label htmlFor="csv-materiel">Fichier CSV</Label><Input id="csv-materiel" type="file" accept=".csv,.txt" className="w-80 max-w-full" onChange={(e) => setF(e.target.files?.[0] ?? null)} /></div>
          <Button asChild variant="outline" size="sm"><Link href={api.urlModele("materiel")} target="_blank"><Download className="size-4" />Modèle CSV</Link></Button>
        </div>
        {res && <div className="max-h-64 overflow-y-auto rounded-md border"><Table>
          <TableHeader><TableRow><TableHead>Ligne</TableHead><TableHead>État</TableHead><TableHead>N° de série</TableHead><TableHead>Message</TableHead></TableRow></TableHeader>
          <TableBody>{res.lignes.map((l) => <TableRow key={l.ligne} className={l.etat === "ERREUR" ? "bg-red-50" : undefined}><TableCell>{l.ligne}</TableCell><TableCell>{l.etat}</TableCell><TableCell>{l.numeroSerie}</TableCell><TableCell className="text-xs">{l.message ?? ""}</TableCell></TableRow>)}</TableBody></Table></div>}
        <DialogFooter><Button variant="outline" onClick={() => onOpenChange(false)}>Fermer</Button><Button disabled={!f || importer.isPending} onClick={() => f && importer.mutate(f)}>Importer</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
