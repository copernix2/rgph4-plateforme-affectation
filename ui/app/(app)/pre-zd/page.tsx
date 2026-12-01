"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Checkbox } from "@/components/ui/checkbox";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, Choix, EnTete, Erreur, nombre, Statut, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import { LIBELLES_PREZD, type StatutPreZd } from "@/lib/types";

export default function PagePreZd() {
  const { a } = useAuth();
  const peutAffecter = a("ADMIN", "SUPERVISEUR_NATIONAL");
  const qc = useQueryClient();
  const [commune, setCommune] = useState("");
  const [statut, setStatut] = useState("");
  const [sel, setSel] = useState<Set<string>>(new Set());
  const [equipe, setEquipe] = useState("");
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const equipes = useQuery({ queryKey: ["equipes"], queryFn: api.equipes });
  const q = useQuery({ queryKey: ["pre-zd", { commune, statut }], queryFn: () => api.preZd({ commune: commune || undefined, statut: statut || undefined }) });
  const communeChoisie = communes.data?.find((c) => c.code === commune);
  const affecter = useMutation({
    mutationFn: (eq: number | null) => api.affecterPreZd([...sel], eq),
    onSuccess: (r) => { toast.success(`${r.length} pré-ZD mise(s) à jour`); setSel(new Set()); qc.invalidateQueries({ queryKey: ["pre-zd"] }); qc.invalidateQueries({ queryKey: ["equipes"] }); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const liste = q.data ?? [];
  const bascule = (c: string) => setSel((s) => { const n = new Set(s); if (n.has(c)) n.delete(c); else n.add(c); return n; });
  return (
    <>
      <EnTete titre="Affectation des pré-ZD" description="Étape 2 : chaque pré-ZD est confiée à une seule équipe, déjà affectée à sa commune. Le chef d'équipe répartit ensuite les îlots entre ses agents." />
      <Card><CardContent className="space-y-4">
        <div className="flex flex-wrap items-center gap-2">
          <Choix value={commune} onChange={(v) => { setCommune(v); setSel(new Set()); }} aria-label="Commune">
            <option value="">Toutes les communes</option>{communes.data?.map((c) => <option key={c.code} value={c.code}>{c.code} · {c.nom}</option>)}
          </Choix>
          <Choix value={statut} onChange={setStatut} aria-label="Statut">
            <option value="">Tous les statuts</option>{Object.entries(LIBELLES_PREZD).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </Choix>
          {peutAffecter && sel.size > 0 && (
            <div className="flex flex-wrap items-center gap-2 rounded-md border bg-muted/40 px-3 py-1.5">
              <span className="text-sm">{sel.size} sélectionnée(s)</span>
              <Choix value={equipe} onChange={setEquipe} aria-label="Équipe destinataire">
                <option value="">Équipe…</option>
                {(communeChoisie ? equipes.data?.filter((e) => communeChoisie.equipes.includes(e.code)) : equipes.data)?.map((e) => <option key={e.id} value={e.id}>{e.code}</option>)}
              </Choix>
              <Button size="sm" disabled={!equipe || affecter.isPending} onClick={() => affecter.mutate(Number(equipe))}>Affecter</Button>
              <Button size="sm" variant="outline" disabled={affecter.isPending} onClick={() => affecter.mutate(null)}>Désaffecter</Button>
            </div>
          )}
        </div>
        {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : liste.length === 0 ? <Vide>Aucune pré-ZD pour ce filtre.</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow>
              {peutAffecter && <TableHead className="w-8"><Checkbox aria-label="Tout sélectionner" checked={sel.size === liste.length && liste.length > 0}
                onCheckedChange={(v) => setSel(v ? new Set(liste.map((p) => p.code)) : new Set())} /></TableHead>}
              <TableHead>Pré-ZD</TableHead><TableHead>Commune</TableHead><TableHead className="text-right">Population est.</TableHead><TableHead className="text-right">Ménages est.</TableHead>
              <TableHead>Équipe</TableHead><TableHead>Statut</TableHead><TableHead className="text-right">Îlots affectés</TableHead><TableHead>Raster</TableHead>
            </TableRow></TableHeader>
            <TableBody>{liste.map((p) => (
              <TableRow key={p.code} data-state={sel.has(p.code) ? "selected" : undefined}>
                {peutAffecter && <TableCell><Checkbox aria-label={`Sélectionner ${p.code}`} checked={sel.has(p.code)} onCheckedChange={() => bascule(p.code)} /></TableCell>}
                <TableCell className="font-medium">{p.code}</TableCell><TableCell>{p.communeNom}</TableCell>
                <TableCell className="text-right tabular-nums">{nombre(p.populationEstimee)}</TableCell><TableCell className="text-right tabular-nums">{nombre(p.menagesEstimes)}</TableCell>
                <TableCell>{p.equipeCode ?? "—"}</TableCell><TableCell><Statut valeur={p.statut as StatutPreZd} /></TableCell>
                <TableCell className="text-right tabular-nums">{p.nbIlotsAffectes} / {p.nbIlots}</TableCell>
                <TableCell>{p.versionRaster ? `v${String(p.versionRaster).padStart(2, "0")}` : "—"}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>
        )}
      </CardContent></Card>
    </>
  );
}
