"use client";

import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { messageErreur } from "@/lib/api/client";
import { LIBELLES_ILOT, LIBELLES_PREZD, type StatutIlot, type StatutPreZd } from "@/lib/types";

export function EnTete({ titre, description, actions }: { titre: string; description?: string; actions?: React.ReactNode }) {
  return (
    <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">{titre}</h1>
        {description && <p className="mt-1 max-w-3xl text-sm text-muted-foreground">{description}</p>}
      </div>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
  );
}

const TON: Record<string, "default" | "secondary" | "outline" | "destructive"> = {
  A_AFFECTER: "outline", AFFECTEE: "secondary", EN_COURS: "secondary", DECOUPAGE_SOUMIS: "default", VALIDEE: "default",
  A_FAIRE: "outline", TERMINE: "default", BROUILLON: "outline", PUBLIE: "default", RETIRE: "secondary",
  SOUMIS: "default", VALIDE: "secondary", REJETE: "destructive",
};
const LIBELLES: Record<string, string> = {
  ...LIBELLES_PREZD, ...LIBELLES_ILOT, BROUILLON: "Brouillon", PUBLIE: "Publié", RETIRE: "Retiré",
  SOUMIS: "En attente", VALIDE: "Validé", REJETE: "Rejeté",
};

export function Statut({ valeur }: { valeur: StatutPreZd | StatutIlot | string }) {
  return <Badge variant={TON[valeur] ?? "outline"}>{LIBELLES[valeur] ?? valeur}</Badge>;
}

export function Chargement({ lignes = 4 }: { lignes?: number }) {
  return <div className="space-y-2">{Array.from({ length: lignes }).map((_, i) => <Skeleton key={i} className="h-9 w-full" />)}</div>;
}

export function Erreur({ erreur }: { erreur: unknown }) {
  return <Alert variant="destructive"><AlertDescription>{messageErreur(erreur)}</AlertDescription></Alert>;
}

export function Vide({ children }: { children: React.ReactNode }) {
  return <div className="rounded-md border border-dashed p-8 text-center text-sm text-muted-foreground">{children}</div>;
}

export const dateHeure = (s?: string) => (s ? new Date(s).toLocaleString("fr-FR", { dateStyle: "short", timeStyle: "short" }) : "—");
export const nombre = (n?: number | null) => (n === undefined || n === null ? "—" : n.toLocaleString("fr-FR"));
export const taille = (o: number) => (o > 1e9 ? `${(o / 1e9).toFixed(2)} Go` : o > 1e6 ? `${(o / 1e6).toFixed(1)} Mo` : `${Math.ceil(o / 1e3)} Ko`);

/** Liste déroulante native (lisible sur tablette et clavier). */
export function Choix({ id, value, onChange, children, className = "", ...rest }:
  { id?: string; value: string; onChange: (v: string) => void; children: React.ReactNode; className?: string } & Omit<React.SelectHTMLAttributes<HTMLSelectElement>, "onChange" | "value">) {
  return (
    <select id={id} value={value} onChange={(e) => onChange(e.target.value)} {...rest}
      className={`h-9 rounded-md border border-input bg-background px-3 text-sm shadow-xs focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 ${className}`}>
      {children}
    </select>
  );
}
