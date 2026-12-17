"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { RefreshCw } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import type { LigneBreakout } from "@/lib/types";

const heure = (d?: string | null) => (d ? new Date(d).toLocaleString("fr-FR", { dateStyle: "short", timeStyle: "short" }) : "");

/** État lisible d'un dictionnaire : à jour, en attente, en échec, non configuré, en cours. */
function etat(l: LigneBreakout): { texte: string; variante: "default" | "secondary" | "destructive" | "outline" } {
  if (l.enCours) return { texte: "passage en cours", variante: "secondary" };
  if (l.enFile) return { texte: "en file", variante: "secondary" };
  if (!l.etat) return { texte: "inconnu de CSWeb", variante: "outline" };
  if (!l.etat.configure) return { texte: "base cible non configurée", variante: l.requis ? "destructive" : "outline" };
  if (l.derniereRelance && !l.derniereRelance.ok) return { texte: "dernier passage en échec", variante: "destructive" };
  if (l.etat.dernierCode === -1) return { texte: "passage planifié en cours", variante: "secondary" };
  if ((l.etat.casEnAttente ?? 0) > 0) return { texte: `${l.etat.casEnAttente} cas en attente`, variante: "secondary" };
  return { texte: "à jour", variante: "default" };
}

/**
 * Breakout CSWeb (copie des cas des tablettes dans la base lue par le reporting) : relancé par la plateforme après chaque déclaration
 * de dictionnaire et dès que des cas attendent, relu toutes les cinq minutes. Administrateur et national.
 */
export function BreakoutCsweb() {
  const { peut } = useAuth();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["systeme", "etat"], queryFn: api.etatSysteme, staleTime: 30_000, refetchInterval: 60_000, retry: false });
  const relancer = useMutation({
    mutationFn: (d?: string) => api.relancerBreakout(d),
    onSuccess: () => { toast.success("Breakout relancé : les passages se font un par un en arrière-plan (quelques minutes)."); qc.invalidateQueries({ queryKey: ["systeme"] }); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const v = q.data?.breakoutCsweb;
  if (!v) return q.isPending ? null : (
    <Card><CardHeader><CardTitle className="text-base">Breakout CSWeb</CardTitle>
      <CardDescription>{q.error ? <span className="text-red-700">État du système injoignable : {messageErreur(q.error)}</span> : "CSWeb n'est pas branché à la plateforme : aucun breakout à suivre."}</CardDescription></CardHeader></Card>
  );
  const lignes = v.dictionnaires.filter((l) => l.requis || l.etat?.configure || l.derniereRelance);
  return (
    <Card>
      <CardHeader className="flex flex-row items-start justify-between gap-4">
        <div>
          <CardTitle className="text-base">Breakout CSWeb</CardTitle>
          <CardDescription>
            {v.pilote
              ? <>Relancé après chaque déclaration de dictionnaire et dès que des cas attendent. Dernière lecture : {heure(v.derniereLecture) || "pas encore"}.</>
              : <>Non piloté : renseigner CSWEB_WEBHOOK_JETON (jeton BREAKOUT_WEBHOOK_TOKEN de CSWeb) dans le .env de la plateforme.</>}
            {v.erreurLecture && <span className="block text-red-700">CSWeb ne répond pas : {v.erreurLecture}</span>}
          </CardDescription>
        </div>
        {peut("systeme.gerer") && v.pilote && <Button size="sm" variant="outline" disabled={relancer.isPending} onClick={() => relancer.mutate(undefined)}>
          <RefreshCw className={`size-4 ${relancer.isPending ? "animate-spin" : ""}`} />Relancer le breakout
        </Button>}
      </CardHeader>
      {lignes.length > 0 && <CardContent>
        <Table>
          <TableHeader><TableRow>
            <TableHead>Dictionnaire</TableHead><TableHead>État</TableHead><TableHead className="text-right">Cas CSWeb</TableHead>
            <TableHead className="text-right">Copiés</TableHead><TableHead>Dernier traitement</TableHead><TableHead>Dernière relance par la plateforme</TableHead>
          </TableRow></TableHeader>
          <TableBody>{lignes.map((l) => {
            const e = etat(l); const r = l.derniereRelance;
            return <TableRow key={l.dictionnaire}>
              <TableCell className="font-mono text-xs">{l.dictionnaire}{l.requis && <span className="ms-1 text-muted-foreground" title="Lu par le reporting">*</span>}</TableCell>
              <TableCell><Badge variant={e.variante}>{e.texte}</Badge></TableCell>
              <TableCell className="text-right tabular-nums">{l.etat?.casTotal ?? ""}</TableCell>
              <TableCell className="text-right tabular-nums">{l.etat?.casTraites ?? ""}</TableCell>
              <TableCell className="text-xs">{l.etat?.dernierTraitement ?? ""}</TableCell>
              <TableCell className="max-w-md text-xs" title={r?.message ?? r?.journal ?? undefined}>
                {r ? <>{heure(r.le)} · {r.ok ? `réussie${r.dureeMs != null ? ` en ${Math.round(r.dureeMs / 1000)} s` : ""}` : <span className="text-red-700">{r.message}</span>}</> : ""}
              </TableCell>
            </TableRow>;
          })}</TableBody>
        </Table>
      </CardContent>}
    </Card>
  );
}
