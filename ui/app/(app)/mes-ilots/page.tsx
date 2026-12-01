"use client";

import { useQuery } from "@tanstack/react-query";
import { Card, CardContent } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, EnTete, Erreur, Statut, Vide, dateHeure } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";

export default function MesIlots() {
  const q = useQuery({ queryKey: ["mes-ilots"], queryFn: api.mesIlots });
  return (
    <>
      <EnTete titre="Mes îlots" description="Îlots que votre chef d'équipe vous a confiés. La collecte se fait dans l'application CSPro de la tablette." />
      <Card><CardContent>
        {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : q.data.length === 0 ? <Vide>Aucun îlot ne vous est confié pour l&apos;instant.</Vide> : (
          <Table><TableHeader><TableRow><TableHead>Pré-ZD</TableHead><TableHead>Îlot</TableHead><TableHead>Confié le</TableHead><TableHead>Statut</TableHead></TableRow></TableHeader>
            <TableBody>{q.data.map((i) => <TableRow key={i.id}><TableCell>{i.preZdCode}</TableCell><TableCell className="font-medium">{i.numero}</TableCell>
              <TableCell>{dateHeure(i.affecteLe)}</TableCell><TableCell><Statut valeur={i.statut} /></TableCell></TableRow>)}</TableBody></Table>)}
      </CardContent></Card>
    </>
  );
}
