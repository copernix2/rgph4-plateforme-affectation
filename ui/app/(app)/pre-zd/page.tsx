"use client";

import { useMemo, useState } from "react";
import Link from "next/link";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { Checkbox } from "@/components/ui/checkbox";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Chargement, Choix, dateHeure, EnTete, Erreur, nombre, Statut, Tuile, TONS, Vide, Pagination, usePagination } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { SelecteurEquipe } from "@/components/commun/equipes";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import { LIBELLES_PREZD, type Equipe, type PreZd, type StatutPreZd } from "@/lib/types";
import { BadgesProblemes, problemes } from "@/components/commun/pre-zd";
import { DialogueLocalites, DialogueImportLocalites } from "@/components/commun/localites";
import { MapPin, Upload } from "lucide-react";

export default function PagePreZd() {
  const { a } = useAuth();
  const peutAffecter = a("ADMIN", "SUPERVISEUR_NATIONAL");
  const gereLocalites = a("ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL", "GEOMATICIEN");
  const [localites, setLocalites] = useState<PreZd | null>(null);
  const [importLoc, setImportLoc] = useState(false);
  const qc = useQueryClient();
  const [region, setRegion] = useState(""); const [district, setDistrict] = useState(""); const [commune, setCommune] = useState("");
  const [statut, setStatut] = useState(""); const [equipeF, setEquipeF] = useState(""); const [probleme, setProbleme] = useState(""); const [texte, setTexte] = useState("");
  const [sel, setSel] = useState<Set<string>>(new Set());
  const [equipe, setEquipe] = useState("");
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const equipes = useQuery({ queryKey: ["equipes"], queryFn: api.equipes });
  const q = useQuery({ queryKey: ["pre-zd", "toutes"], queryFn: () => api.preZd() });
  const toutes = useMemo(() => q.data ?? [], [q.data]);
  const regions = useMemo(() => [...new Map(toutes.filter((p) => p.regionCode).map((p) => [p.regionCode!, p.regionNom ?? p.regionCode!])).entries()].sort((x, y) => x[1].localeCompare(y[1])), [toutes]);
  const districts = useMemo(() => [...new Map(toutes.filter((p) => p.districtCode && (!region || p.regionCode === region)).map((p) => [p.districtCode!, p.districtNom ?? p.districtCode!])).entries()].sort((x, y) => x[1].localeCompare(y[1])), [toutes, region]);
  const communesChoix = (communes.data ?? []).filter((c) => (!region || c.regionCode === region) && (!district || c.districtCode === district));
  const liste = toutes.filter((p) => (!region || p.regionCode === region) && (!district || p.districtCode === district) && (!commune || p.communeCode === commune)
    && (!statut || p.statut === statut) && (!equipeF || (equipeF === "aucune" ? !p.equipeId : p.equipeCode === equipeF))
    && (!probleme || (probleme === "sans-carte" ? !p.carte : probleme === "sans-limite" ? !p.limite : probleme === "ilots" ? p.nbIlotsAvecGeojson < p.nbIlots : probleme === "critique" ? problemes(p).some((x) => x.grave) : true))
    && (!texte || `${p.code} ${p.codeCsweb} ${p.communeNom} ${p.districtNom} ${p.equipeCode ?? ""}`.toLowerCase().includes(texte.toLowerCase())));
  const pag = usePagination(liste, 25, `${region}|${district}|${commune}|${statut}|${equipeF}|${probleme}|${texte}`);
  const affecter = useMutation({
    // Affecter : commune par commune, par l'affectation « une partie de la commune », qui rattache l'équipe à la commune si ce n'est pas
    // déjà fait (et pose son cahier commune) ; désaffecter : directement sur les pré-ZD.
    mutationFn: async (eq: number | null) => {
      if (eq === null) return api.affecterPreZd([...sel], null);
      const parCommune = new Map<string, string[]>();
      toutes.filter((p) => sel.has(p.code)).forEach((p) => parCommune.set(p.communeCode, [...(parCommune.get(p.communeCode) ?? []), p.code]));
      for (const [commune, codes] of parCommune) await api.affecterCommune(commune, eq, false, codes);
      return toutes.filter((p) => sel.has(p.code));
    },
    onSuccess: (r) => { toast.success(`${r.length} pré-ZD mise(s) à jour`); setSel(new Set()); qc.invalidateQueries({ queryKey: ["pre-zd"] }); qc.invalidateQueries({ queryKey: ["equipes"] }); qc.invalidateQueries({ queryKey: ["communes"] }); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const bascule = (c: string) => setSel((s) => { const n = new Set(s); if (n.has(c)) n.delete(c); else n.add(c); return n; });
  const n = (f: (p: PreZd) => boolean) => toutes.filter(f).length;
  const basculeStatut = (s: string) => setStatut(statut === s ? "" : s);
  const basculeProbleme = (s: string) => setProbleme(probleme === s ? "" : s);
  // Équipes proposées : toutes les équipes actives ; celles déjà affectées aux communes des pré-ZD sélectionnées sont signalées
  const communesSel = new Set(toutes.filter((p) => sel.has(p.code)).map((p) => p.communeCode));
  const surLaCommune = (e: Equipe) => communesSel.size > 0 && [...communesSel].every((c) => e.communes.includes(c));
  const equipesPossibles = (equipes.data ?? []).filter((e) => e.actif).sort((x, y) => Number(surLaCommune(y)) - Number(surLaCommune(x)) || x.code.localeCompare(y.code));

  return (
    <>
      <EnTete titre="Affectation des pré-ZD" description="Étape 2 : chaque pré-ZD est confiée à une seule équipe, déjà affectée à sa commune. Les badges signalent ce qui manque pour la tablette : carte (map), limite (lim) et limites d'îlots."
        actions={<>{gereLocalites && <Button variant="outline" size="sm" onClick={() => setImportLoc(true)}><Upload className="size-4" />Importer des localités</Button>}<BoutonExport nomFichier="pre_zd" disabled={!q.data} colonnes={["Pré-ZD", "Code CSWeb", "Région", "District", "Commune", "Population est.", "Ménages est.", "Équipe", "Statut", "Îlots", "Îlots confiés", "Îlots avec GeoJSON", "Carte", "Limite", "Problèmes"]}
          lignes={() => liste.map((p) => [p.code, p.codeCsweb, p.regionNom ?? p.regionCode, p.districtNom, p.communeNom, p.populationEstimee, p.menagesEstimes, p.equipeCode, p.statut, p.nbIlots, p.nbIlotsAffectes, p.nbIlotsAvecGeojson, p.carte ? `v${p.carte.version}` : "", p.limite ? `v${p.limite.version}` : "", problemes(p).map((x) => x.texte).join(", ")])} /></>} />
      {q.data && <Card className="py-0"><CardContent className="grid grid-cols-2 divide-x p-0 md:grid-cols-4 lg:grid-cols-8">
        <Tuile titre="Pré-ZD" valeur={toutes.length} onClick={() => { setStatut(""); setProbleme(""); }} actif={!statut && !probleme} />
        <Tuile titre="À affecter" valeur={n((p) => p.statut === "A_AFFECTER")} ton={n((p) => p.statut === "A_AFFECTER") ? TONS.alerte : undefined} onClick={() => basculeStatut("A_AFFECTER")} actif={statut === "A_AFFECTER"} />
        <Tuile titre="Affectées" valeur={n((p) => p.statut === "AFFECTEE")} ton={TONS.info} onClick={() => basculeStatut("AFFECTEE")} actif={statut === "AFFECTEE"} />
        <Tuile titre="En cours" valeur={n((p) => p.statut === "EN_COURS")} ton={TONS.info} onClick={() => basculeStatut("EN_COURS")} actif={statut === "EN_COURS"} />
        <Tuile titre="Découpage soumis" valeur={n((p) => p.statut === "DECOUPAGE_SOUMIS")} onClick={() => basculeStatut("DECOUPAGE_SOUMIS")} actif={statut === "DECOUPAGE_SOUMIS"} />
        <Tuile titre="Validées" valeur={n((p) => p.statut === "VALIDEE")} ton={TONS.ok} onClick={() => basculeStatut("VALIDEE")} actif={statut === "VALIDEE"} />
        <Tuile titre="Affectées sans carte" valeur={n((p) => !!p.equipeId && !p.carte)} ton={n((p) => !!p.equipeId && !p.carte) ? TONS.critique : undefined} detail="critique pour la tablette" onClick={() => basculeProbleme("sans-carte")} actif={probleme === "sans-carte"} />
        <Tuile titre="Sans limite GeoJSON" valeur={n((p) => !p.limite)} ton={n((p) => !p.limite) ? TONS.alerte : undefined} detail={`${n((p) => p.nbIlotsAvecGeojson < p.nbIlots)} avec îlots incomplets`} onClick={() => basculeProbleme("sans-limite")} actif={probleme === "sans-limite"} />
      </CardContent></Card>}
      <Card><CardContent className="space-y-4">
        <div className="flex flex-wrap items-center gap-2">
          <Choix value={region} onChange={(v) => { setRegion(v); setDistrict(""); setCommune(""); }} aria-label="Région"><option value="">Toutes les régions</option>{regions.map(([c, nom]) => <option key={c} value={c}>{nom}</option>)}</Choix>
          <Choix value={district} onChange={(v) => { setDistrict(v); setCommune(""); }} aria-label="District"><option value="">Tous les districts</option>{districts.map(([c, nom]) => <option key={c} value={c}>{nom}</option>)}</Choix>
          <Choix value={commune} onChange={(v) => { setCommune(v); setSel(new Set()); }} aria-label="Commune">
            <option value="">Toutes les communes</option>{communesChoix.map((c) => <option key={c.code} value={c.code}>{c.code} · {c.nom}</option>)}
          </Choix>
          <Choix value={statut} onChange={setStatut} aria-label="Statut">
            <option value="">Tous les statuts</option>{Object.entries(LIBELLES_PREZD).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </Choix>
          <Choix value={equipeF} onChange={setEquipeF} aria-label="Équipe"><option value="">Toutes les équipes</option><option value="aucune">Sans équipe</option>{equipes.data?.map((e) => <option key={e.id} value={e.code}>{e.code}</option>)}</Choix>
          <Choix value={probleme} onChange={setProbleme} aria-label="Problème"><option value="">Tous les états de fichiers</option><option value="critique">Problèmes critiques</option><option value="sans-carte">Sans carte</option><option value="sans-limite">Sans limite GeoJSON</option><option value="ilots">Îlots sans GeoJSON</option></Choix>
          <Input placeholder="Pré-ZD, commune, équipe" value={texte} onChange={(e) => setTexte(e.target.value)} className="max-w-xs" aria-label="Filtrer les pré-ZD" />
        </div>
        {peutAffecter && sel.size > 0 && (
          <div className="flex flex-wrap items-center gap-2 rounded-md border bg-muted/40 px-3 py-1.5">
            <span className="text-sm">{sel.size} sélectionnée(s)</span>
            <div className="min-w-72 flex-1"><SelecteurEquipe equipes={equipesPossibles} choisie={equipe ? Number(equipe) : null} onChange={(id) => setEquipe(id === null ? "" : String(id))}
              detail={(e) => `${e.nbPreZd} pré-ZD${surLaCommune(e) ? " · déjà sur la commune" : ""}`} /></div>
            <Button size="sm" disabled={!equipe || affecter.isPending} onClick={() => affecter.mutate(Number(equipe))}>Affecter</Button>
            <Button size="sm" variant="outline" disabled={affecter.isPending} onClick={() => affecter.mutate(null)}>Désaffecter</Button>
            {equipesPossibles.length === 0 ? <span className="text-xs text-muted-foreground">Aucune équipe active : créez-en une dans <Link href="/equipes" className="underline">Équipes</Link>.</span>
              : <span className="text-xs text-muted-foreground">Une équipe qui n&apos;est pas encore sur la commune y est rattachée en même temps (comme dans <Link href="/affectation" className="underline">Communes → équipes</Link>).</span>}
          </div>
        )}
        {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : liste.length === 0 ? <Vide>Aucune pré-ZD pour ces filtres.</Vide> : (
          <div className="tableau-cartes overflow-x-auto"><Table>
            <TableHeader><TableRow>
              {peutAffecter && <TableHead className="w-8"><Checkbox aria-label="Tout sélectionner" checked={sel.size === liste.length && liste.length > 0}
                onCheckedChange={(v) => setSel(v ? new Set(liste.map((p) => p.code)) : new Set())} /></TableHead>}
              <TableHead>Pré-ZD</TableHead><TableHead>Région / district</TableHead><TableHead>Commune</TableHead><TableHead className="text-right">Ménages est.</TableHead>
              <TableHead>Équipe</TableHead><TableHead>Statut</TableHead><TableHead className="text-right">Îlots confiés</TableHead><TableHead>Carte</TableHead><TableHead>Limite GeoJSON</TableHead><TableHead className="text-right">Îlots GeoJSON</TableHead><TableHead>Localités</TableHead><TableHead>À corriger</TableHead>
            </TableRow></TableHeader>
            <TableBody>{pag.lignes.map((p) => (
              <TableRow key={p.code} data-state={sel.has(p.code) ? "selected" : undefined} className={problemes(p).some((x) => x.grave) ? "bg-red-50/60" : undefined}>
                {peutAffecter && <TableCell><Checkbox aria-label={`Sélectionner ${p.code}`} checked={sel.has(p.code)} onCheckedChange={() => bascule(p.code)} /></TableCell>}
                <TableCell data-label="Pré-ZD" className="font-medium">{p.code}<div className="text-xs font-normal text-muted-foreground">CSWeb {p.codeCsweb}</div></TableCell>
                <TableCell data-label="Région / district"><div>{p.regionNom ?? p.regionCode ?? "—"}</div><div className="text-xs text-muted-foreground">{p.districtNom ?? p.districtCode}</div></TableCell>
                <TableCell data-label="Commune"><Link href={`/communes/${p.communeCode}`} className="underline-offset-4 hover:underline">{p.communeNom}</Link></TableCell>
                <TableCell data-label="Ménages est." className="text-right tabular-nums">{nombre(p.menagesEstimes)}</TableCell>
                <TableCell data-label="Équipe">{p.equipeCode ? <Link href={`/equipes/${p.equipeId}`} className="underline-offset-4 hover:underline">{p.equipeCode}</Link> : <span className="text-muted-foreground">—</span>}</TableCell>
                <TableCell data-label="Statut"><div className="flex flex-wrap gap-1"><Statut valeur={p.statut as StatutPreZd} />{p.cloture?.cloturee && <Badge variant="secondary" title={`Clôturée par le chef${p.cloture.le ? " le " + dateHeure(p.cloture.le) : ""}${p.cloture.menages != null ? " · " + p.cloture.menages + " ménages" : ""}`}>Clôturée</Badge>}</div></TableCell>
                <TableCell data-label="Îlots confiés" className="text-right tabular-nums">{p.nbIlotsAffectes} / {p.nbIlots}</TableCell>
                <TableCell data-label="Carte">{p.carte ? <Badge variant="secondary" title={p.carte.nomFichier}>map v{String(p.carte.version).padStart(2, "0")}</Badge> : <span className="text-muted-foreground">—</span>}</TableCell>
                <TableCell data-label="Limite GeoJSON">{p.limite ? <Badge variant="secondary" title={p.limite.nomFichier}>lim v{String(p.limite.version).padStart(2, "0")}</Badge> : <span className="text-muted-foreground">—</span>}</TableCell>
                <TableCell data-label="Îlots GeoJSON" className="text-right tabular-nums" style={p.nbIlots && p.nbIlotsAvecGeojson < p.nbIlots ? { color: TONS.alerte } : undefined}>{p.nbIlotsAvecGeojson} / {p.nbIlots}</TableCell>
                <TableCell data-label="Localités"><Button variant="ghost" size="sm" className="h-7 px-2" title={gereLocalites ? "Voir ou saisir les localités attendues" : "Voir les localités attendues"} onClick={() => setLocalites(p)}><MapPin className="size-3.5" />{p.nbLocalites || (gereLocalites ? "saisir" : "—")}</Button></TableCell>
                <TableCell data-label="À corriger"><BadgesProblemes p={p} /></TableCell>
              </TableRow>))}
            </TableBody></Table><Pagination {...pag} nb={pag.lignes.length} unite="pré-ZD" /></div>
        )}
      </CardContent></Card>
      <DialogueLocalites preZd={localites} onOpenChange={(o) => { if (!o) setLocalites(null); }} modifiable={gereLocalites} />
      {gereLocalites && <DialogueImportLocalites ouvert={importLoc} onOpenChange={setImportLoc} />}
    </>
  );
}
