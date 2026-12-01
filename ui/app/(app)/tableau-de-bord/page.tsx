"use client";

import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, dateHeure, EnTete, Erreur, nombre, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";

function Indicateur({ titre, valeur, detail }: { titre: string; valeur: string; detail?: string }) {
  return (
    <Card className="gap-1 py-4">
      <CardHeader className="px-4"><CardDescription>{titre}</CardDescription><CardTitle className="text-2xl tabular-nums">{valeur}</CardTitle></CardHeader>
      {detail && <CardContent className="px-4 text-xs text-muted-foreground">{detail}</CardContent>}
    </Card>
  );
}

export default function TableauDeBord() {
  const s = useQuery({ queryKey: ["synthese"], queryFn: api.synthese, refetchInterval: 120_000 });
  const eq = useQuery({ queryKey: ["avancement-equipes"], queryFn: api.avancementEquipes, refetchInterval: 120_000 });
  return (
    <>
      <EnTete titre="Tableau de bord" description="Avancement de la cartographie par équipe. Les chiffres se mettent à jour toutes les deux minutes." />
      {s.error ? <Erreur erreur={s.error} /> : !s.data ? <Chargement lignes={2} /> : (
        <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
          <Indicateur titre="Îlots terminés" valeur={`${s.data.tauxAvancement} %`} detail={`${nombre(s.data.ilotsTermines)} sur ${nombre(s.data.nbIlots)}`} />
          <Indicateur titre="Pré-ZD affectées" valeur={`${nombre(s.data.preZdAffectees)} / ${nombre(s.data.nbPreZd)}`} detail={`${nombre(s.data.preZdValidees)} découpages validés`} />
          <Indicateur titre="Découpages en attente" valeur={nombre(s.data.decoupagesEnAttente)} detail="À valider par la cellule centrale" />
          <Indicateur titre="Équipes" valeur={nombre(s.data.nbEquipes)} detail={`${nombre(s.data.nbCommunesAffectees)} communes affectées · ${nombre(s.data.paquetsPublies)} paquets publiés`} />
        </div>
      )}
      <Card>
        <CardHeader>
          <CardTitle className="text-base">Avancement par équipe</CardTitle>
          {s.data && !s.data.sourceBreakout && <CardDescription>Volumes collectés indisponibles : la vue de breakout CSWeb n&apos;est pas encore branchée. Les statuts viennent de la plateforme.</CardDescription>}
        </CardHeader>
        <CardContent>
          {eq.error ? <Erreur erreur={eq.error} /> : !eq.data ? <Chargement /> : eq.data.length === 0 ? <Vide>Aucune équipe dans votre périmètre.</Vide> : (
            <div className="overflow-x-auto">
              <Table>
                <TableHeader><TableRow>
                  <TableHead>Équipe</TableHead><TableHead>Chef</TableHead><TableHead className="text-right">Agents</TableHead>
                  <TableHead className="text-right">Pré-ZD</TableHead><TableHead className="text-right">Soumises</TableHead><TableHead className="text-right">Validées</TableHead>
                  <TableHead className="text-right">Îlots affectés</TableHead><TableHead className="text-right">Terminés</TableHead><TableHead className="text-right">Avancement</TableHead>
                  <TableHead className="text-right">Structures</TableHead><TableHead className="text-right">Ménages</TableHead><TableHead>Dernière synchro</TableHead>
                </TableRow></TableHeader>
                <TableBody>
                  {eq.data.map((e) => (
                    <TableRow key={e.equipeId}>
                      <TableCell className="font-medium"><Link className="underline-offset-4 hover:underline" href={`/equipes/${e.equipeId}`}>{e.equipeCode}</Link></TableCell>
                      <TableCell>{e.chef ?? <span className="text-destructive">Sans chef</span>}</TableCell>
                      <TableCell className="text-right tabular-nums">{e.nbAgents}</TableCell>
                      <TableCell className="text-right tabular-nums">{e.nbPreZd}</TableCell>
                      <TableCell className="text-right tabular-nums">{e.preZdSoumises}</TableCell>
                      <TableCell className="text-right tabular-nums">{e.preZdValidees}</TableCell>
                      <TableCell className="text-right tabular-nums">{e.ilotsAffectes} / {e.nbIlots}</TableCell>
                      <TableCell className="text-right tabular-nums">{e.ilotsTermines}</TableCell>
                      <TableCell className="text-right tabular-nums">{e.tauxAvancement} %</TableCell>
                      <TableCell className="text-right tabular-nums">{nombre(e.structuresCollectees)}</TableCell>
                      <TableCell className="text-right tabular-nums">{nombre(e.menagesCollectes)}</TableCell>
                      <TableCell>{dateHeure(e.derniereSynchro)}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </div>
          )}
        </CardContent>
      </Card>
    </>
  );
}
