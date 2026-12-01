"use client";

import { useRef, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Upload } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle } from "@/components/ui/alert-dialog";
import { Chargement, EnTete, Erreur, Statut, Vide, dateHeure, taille } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import type { Paquet } from "@/lib/types";

const RASTER = /^([0-9A-Za-z]{2,8})_([0-9]{3})_v([0-9]{2})\.mbtiles$/;
const VECTEUR = /^([0-9A-Za-z]{2,8})_v([0-9]{2})_vect\.mbtiles$/;

export default function PagePaquets() {
  const { a } = useAuth();
  const gerer = a("ADMIN", "SUPERVISEUR_NATIONAL");
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["paquets"], queryFn: api.paquets });
  const champ = useRef<HTMLInputElement>(null);
  const [fichier, setFichier] = useState<File | null>(null);
  const [tampon, setTampon] = useState("200");
  const [commentaire, setCommentaire] = useState("");
  const [pct, setPct] = useState(0);
  const [aRetirer, setARetirer] = useState<Paquet | null>(null);
  const estRaster = fichier ? RASTER.test(fichier.name) : false;
  const nomValide = fichier ? estRaster || VECTEUR.test(fichier.name) : true;
  const maj = () => qc.invalidateQueries({ queryKey: ["paquets"] });

  const envoyer = useMutation({
    mutationFn: () => api.envoyerPaquet(fichier!, estRaster ? Number(tampon) : undefined, commentaire || undefined, setPct),
    onSuccess: (p) => { toast.success(`${p.nomFichier} enregistré (brouillon). Publiez-le pour l'envoyer aux équipes.`); setFichier(null); setCommentaire(""); setPct(0); if (champ.current) champ.current.value = ""; maj(); },
    onError: (e) => { toast.error(messageErreur(e)); setPct(0); },
  });
  const publier = useMutation({
    mutationFn: (id: number) => api.publierPaquet(id),
    onSuccess: (p) => { toast.success(`${p.nomFichier} publié dans CSWeb ; manifestes des équipes mis à jour`); maj(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const retirer = useMutation({
    mutationFn: (id: number) => api.retirerPaquet(id),
    onSuccess: (p) => { toast.success(`${p.nomFichier} retiré des manifestes`); setARetirer(null); maj(); },
    onError: (e) => toast.error(messageErreur(e)),
  });

  return (
    <>
      <EnTete titre="Paquets de cartes" description="Raster par pré-ZD avec zone tampon (COMMUNE_PPP_vNN.mbtiles) et mosaïque vectorielle de la commune (COMMUNE_vNN_vect.mbtiles). Toutes les versions sont conservées ; une seule est publiée à la fois." />
      {gerer && (
        <Card><CardHeader><CardTitle className="text-base">Envoyer un paquet</CardTitle>
          <CardDescription>Le nom du fichier détermine la commune, la pré-ZD et la version. La version doit être supérieure à la précédente.</CardDescription></CardHeader>
          <CardContent>
            <form className="flex flex-wrap items-end gap-3" onSubmit={(e) => { e.preventDefault(); envoyer.mutate(); }}>
              <div className="space-y-1"><Label htmlFor="fichier">Fichier MBTiles</Label>
                <Input id="fichier" ref={champ} type="file" accept=".mbtiles" onChange={(e) => setFichier(e.target.files?.[0] ?? null)} className="w-80" /></div>
              {estRaster && <div className="space-y-1"><Label htmlFor="tampon">Zone tampon (m)</Label><Input id="tampon" className="w-28" inputMode="numeric" value={tampon} onChange={(e) => setTampon(e.target.value.replace(/\D/g, ""))} /></div>}
              <div className="space-y-1"><Label htmlFor="commentaire">Commentaire</Label><Input id="commentaire" className="w-64" value={commentaire} onChange={(e) => setCommentaire(e.target.value)} /></div>
              <Button type="submit" disabled={!fichier || !nomValide || envoyer.isPending || (estRaster && !tampon)}>
                <Upload className="size-4" />{envoyer.isPending ? `Envoi ${pct} %` : "Envoyer"}</Button>
            </form>
            {fichier && !nomValide && <p className="mt-2 text-sm text-destructive">Nom non conforme. Renommez le fichier, par exemple 1101_007_v02.mbtiles ou 1101_v03_vect.mbtiles.</p>}
          </CardContent></Card>
      )}
      <Card><CardContent>
        {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : q.data.length === 0 ? <Vide>Aucun paquet envoyé.</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Fichier</TableHead><TableHead>Type</TableHead><TableHead className="text-right">Taille</TableHead><TableHead>Tampon</TableHead>
              <TableHead>MD5</TableHead><TableHead>Statut</TableHead><TableHead>Envoyé</TableHead><TableHead>Publié</TableHead>{gerer && <TableHead />}</TableRow></TableHeader>
            <TableBody>{q.data.map((p) => (
              <TableRow key={p.id}>
                <TableCell className="font-medium">{p.nomFichier}</TableCell>
                <TableCell>{p.type === "RASTER_PREZD" ? `Raster ${p.preZdCode}` : `Vecteur ${p.communeCode}`}</TableCell>
                <TableCell className="text-right tabular-nums">{taille(p.tailleOctets)}</TableCell>
                <TableCell>{p.zoneTamponM ? `${p.zoneTamponM} m` : "—"}</TableCell>
                <TableCell className="font-mono text-xs" title={`SHA-256 ${p.sha256}`}>{p.md5.slice(0, 10)}…</TableCell>
                <TableCell><Statut valeur={p.statut} /></TableCell>
                <TableCell>{dateHeure(p.creeLe)}<div className="text-xs text-muted-foreground">{p.creePar}</div></TableCell>
                <TableCell>{dateHeure(p.publieLe)}{p.publiePar && <div className="text-xs text-muted-foreground">{p.publiePar}</div>}</TableCell>
                {gerer && <TableCell className="text-right whitespace-nowrap">
                  {p.statut !== "PUBLIE" && <Button size="sm" disabled={publier.isPending} onClick={() => publier.mutate(p.id)}>Publier</Button>}
                  {p.statut === "PUBLIE" && <Button size="sm" variant="outline" onClick={() => setARetirer(p)}>Retirer</Button>}
                </TableCell>}
              </TableRow>))}
            </TableBody></Table></div>
        )}
      </CardContent></Card>
      <AlertDialog open={!!aRetirer} onOpenChange={(o) => !o && setARetirer(null)}>
        <AlertDialogContent>
          <AlertDialogHeader><AlertDialogTitle>Retirer {aRetirer?.nomFichier} ?</AlertDialogTitle>
            <AlertDialogDescription>Les équipes ne recevront plus cette carte à leur prochaine synchronisation. Le fichier reste conservé et peut être republié.</AlertDialogDescription></AlertDialogHeader>
          <AlertDialogFooter><AlertDialogCancel>Garder publié</AlertDialogCancel>
            <AlertDialogAction onClick={() => aRetirer && retirer.mutate(aRetirer.id)}>Retirer {aRetirer?.nomFichier}</AlertDialogAction></AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  );
}
