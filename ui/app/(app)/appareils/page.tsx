"use client";

import Link from "next/link";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Chargement, EnTete, Erreur, TONS, Tuile, Vide, dateHeure } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { LIBELLES_ROLE } from "@/lib/types";

type Filtre = "" | "JAMAIS" | "CHANGEMENT" | "PARTAGE" | "RETARD" | "INCONNUE";

export default function PageAppareils() {
  const q = useQuery({ queryKey: ["appareils"], queryFn: api.appareils, refetchInterval: 120_000 });
  const [filtre, setFiltre] = useState<Filtre>("");
  const [texte, setTexte] = useState("");
  const t = q.data;
  const lignes = (t?.lignes ?? []).filter((l) => (filtre === "" || (filtre === "JAMAIS" ? !l.derniereSynchro : filtre === "CHANGEMENT" ? l.nbAppareils > 1 : filtre === "PARTAGE" ? l.partageAvec.length > 0 : filtre === "RETARD" ? l.aJour === false : !l.version))
    && (!texte || `${l.login} ${l.nom} ${l.equipeCode ?? ""} ${l.appareilCourant ?? ""} ${l.version ?? ""}`.toLowerCase().includes(texte.toLowerCase())));
  const bascule = (f: Filtre) => setFiltre(filtre === f ? "" : f);
  return (
    <>
      <EnTete titre="Appareils des tablettes" description="D'après l'historique de synchronisation CSWeb : quelle tablette chaque login utilise, les changements d'appareil, les tablettes partagées et la version de l'application déposée par l'appli."
        actions={<BoutonExport nomFichier="appareils" disabled={!t} colonnes={["Login", "Nom", "Profil", "Équipe", "Appareil courant", "Appareils vus", "Partagé avec", "Première synchro", "Dernière synchro", "Synchros", "Version", "À jour"]}
          lignes={() => lignes.map((l) => [l.login, l.nom, LIBELLES_ROLE[l.role], l.equipeCode ?? "", l.appareilCourant ?? "", l.appareils.join(" "), l.partageAvec.join(" "), dateHeure(l.premiereSynchro), dateHeure(l.derniereSynchro), l.nbSynchros, l.version ?? "", l.aJour === null || l.aJour === undefined ? "" : l.aJour ? "oui" : "non"])} />} />
      {t && t.source !== "DISPONIBLE" && <Alert><AlertDescription>{t.source === "NON_CONFIGUREE" ? "L'historique de synchronisation CSWeb n'est pas branché (REPORTING_CSWEB_URL) : les appareils ne sont pas connus, seule la liste des tablettes attendues s'affiche." : "L'historique de synchronisation CSWeb est injoignable pour le moment : les appareils affichés datent de la dernière lecture réussie."}</AlertDescription></Alert>}
      {t && <Card className="py-0"><CardContent className="grid grid-cols-2 divide-x p-0 md:grid-cols-6">
        <Tuile titre="Tablettes" valeur={t.tablettes} detail="chefs et agents actifs" onClick={() => setFiltre("")} actif={!filtre} />
        <Tuile titre="Jamais synchronisées" valeur={t.jamaisSynchronisees} ton={t.jamaisSynchronisees ? TONS.critique : undefined} onClick={() => bascule("JAMAIS")} actif={filtre === "JAMAIS"} />
        <Tuile titre="Changement d'appareil" valeur={t.changementsAppareil} ton={t.changementsAppareil ? TONS.alerte : undefined} detail="login vu sur plusieurs tablettes" onClick={() => bascule("CHANGEMENT")} actif={filtre === "CHANGEMENT"} />
        <Tuile titre="Tablette partagée" valeur={t.appareilsPartages} ton={t.appareilsPartages ? TONS.alerte : undefined} detail="plusieurs logins sur un appareil" onClick={() => bascule("PARTAGE")} actif={filtre === "PARTAGE"} />
        <Tuile titre="En retard de mise à jour" valeur={t.versionAttendue ? t.enRetardDeMiseAJour : "—"} ton={t.enRetardDeMiseAJour ? TONS.critique : undefined} detail={t.versionAttendue ? `version attendue ${t.versionAttendue}` : "APP_VERSION_APPLI non réglée"} onClick={() => bascule("RETARD")} actif={filtre === "RETARD"} />
        <Tuile titre="Version inconnue" valeur={t.versionsInconnues} detail="l'appli n'a rien déposé" onClick={() => bascule("INCONNUE")} actif={filtre === "INCONNUE"} />
      </CardContent></Card>}
      <Card><CardContent className="space-y-4">
        <Input placeholder="Login, nom, équipe, appareil, version" value={texte} onChange={(e) => setTexte(e.target.value)} className="max-w-sm" aria-label="Filtrer les tablettes" />
        {q.error ? <Erreur erreur={q.error} /> : !t ? <Chargement /> : lignes.length === 0 ? <Vide>{t.lignes.length === 0 ? "Aucune tablette dans votre périmètre." : "Aucune tablette pour ce filtre."}</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Login</TableHead><TableHead>Nom</TableHead><TableHead>Profil</TableHead><TableHead>Équipe</TableHead><TableHead>Appareil courant</TableHead><TableHead>Signaux</TableHead><TableHead>Dernière synchro</TableHead><TableHead className="text-right">Synchros</TableHead><TableHead>Version</TableHead></TableRow></TableHeader>
            <TableBody>{lignes.map((l) => (
              <TableRow key={l.login}>
                <TableCell className="font-medium">{l.login}</TableCell>
                <TableCell>{l.nom}</TableCell>
                <TableCell>{LIBELLES_ROLE[l.role]}</TableCell>
                <TableCell>{l.equipeCode ?? "—"}</TableCell>
                <TableCell className="font-mono text-xs">{l.appareilCourant ? <Link href={`/materiel?appareil=${encodeURIComponent(l.appareilCourant)}`} className="underline-offset-4 hover:underline" title="Retrouver la tablette au registre du matériel">{l.appareilCourant}</Link> : <span className="font-sans text-muted-foreground">inconnu</span>}</TableCell>
                <TableCell><span className="inline-flex flex-wrap gap-1">
                  {!l.derniereSynchro && <Badge variant="destructive">jamais synchronisée</Badge>}
                  {l.nbAppareils > 1 && <Badge variant="outline" className="border-orange-300 text-orange-800" title={l.appareils.join(", ")}>{l.nbAppareils} appareils</Badge>}
                  {l.partageAvec.length > 0 && <Badge variant="outline" className="border-orange-300 text-orange-800" title={l.partageAvec.join(", ")}>partagée avec {l.partageAvec.join(", ")}</Badge>}
                  {l.aJour === false && <Badge variant="destructive">à mettre à jour</Badge>}
                </span></TableCell>
                <TableCell className="whitespace-nowrap">{dateHeure(l.derniereSynchro)}</TableCell>
                <TableCell className="text-right tabular-nums">{l.nbSynchros}</TableCell>
                <TableCell>{l.version ?? <span className="text-muted-foreground">—</span>}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>)}
      </CardContent></Card>
    </>
  );
}
