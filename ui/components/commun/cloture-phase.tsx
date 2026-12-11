"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Chargement, Erreur } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";

/** Sprint G4 : confirmation de la clôture de la phase de formation (phase 0), avec l'aperçu de ce qui sera touché. */
export function DialogueCloturePhase({ ouvert, onOpenChange }: { ouvert: boolean; onOpenChange: (o: boolean) => void }) {
  const qc = useQueryClient();
  const apercu = useQuery({ queryKey: ["phase-formation"], queryFn: api.apercuPhaseFormation, enabled: ouvert });
  const clore = useMutation({
    mutationFn: api.clorePhaseFormation,
    onSuccess: (b) => {
      toast.success(`Phase de formation close : ${b.touche.equipes} équipe(s) et ${b.touche.comptes} compte(s) supprimés, archive ${b.archive}`);
      onOpenChange(false);
      qc.invalidateQueries();
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const a = apercu.data;
  return (
    <Dialog open={ouvert} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Clore la phase de formation (phase 0) ?</DialogTitle>
          <DialogDescription>{"Les équipes de formation et leurs comptes de tablette (plateforme et CSWeb) sont supprimés, les personnes retournent au vivier, les communes, pré-ZD et îlots qu'elles tenaient sont libérés et les découpages d'exercice effacés. Tout est archivé en JSON dans le stockage et l'opération est journalisée. Les équipes de terrain (phase 1) ne sont pas touchées."}</DialogDescription>
        </DialogHeader>
        {apercu.error ? <Erreur erreur={apercu.error} /> : !a ? <Chargement /> : (
          <ul className="list-disc space-y-1 pl-5 text-sm" data-testid="apercu-phase-0">
            <li><strong>{a.equipes}</strong> équipe(s) de formation : {a.codesEquipes.join(", ") || "—"}</li>
            <li><strong>{a.comptes}</strong> compte(s) de tablette supprimé(s), personnes rendues au vivier</li>
            <li><strong>{a.communesAffectees}</strong> commune(s) et <strong>{a.preZdAffectees}</strong> pré-ZD libérées, <strong>{a.ilotsAffectes}</strong> îlot(s) désaffecté(s)</li>
            <li><strong>{a.decoupages}</strong> découpage(s) d&apos;exercice effacé(s)</li>
          </ul>
        )}
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Annuler</Button>
          <Button variant="destructive" disabled={!a || a.equipes === 0 || clore.isPending} onClick={() => clore.mutate()}>Clore la phase 0</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
