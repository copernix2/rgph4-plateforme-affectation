"use client";

import { ArrowLeft, Download } from "lucide-react";
import { useRouter } from "next/navigation";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { apiClient, messageErreur } from "@/lib/api/client";
import { LIBELLES_ILOT, LIBELLES_PREZD, type StatutIlot, type StatutPreZd } from "@/lib/types";

export function EnTete({ titre, description, actions }: { titre: string; description?: string; actions?: React.ReactNode }) {
  return (
    <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
      <div>
        <BoutonRetour />
        <h1 className="text-xl font-semibold tracking-tight">{titre}</h1>
        {description && <p className="mt-1 max-w-3xl text-sm text-muted-foreground">{description}</p>}
      </div>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
  );
}

/** Retour à la page précédente (ou au tableau de bord quand la page a été ouverte directement). Présent sur toutes les pages via l'en-tête. */
export function BoutonRetour() {
  const router = useRouter();
  const retour = () => {
    if (typeof window !== "undefined" && window.history.length > 1) router.back();
    else router.push("/");
  };
  return (
    <button type="button" onClick={retour} className="mb-1 inline-flex items-center gap-1 rounded-md py-0.5 pe-1.5 text-sm text-muted-foreground hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 focus-visible:outline-none">
      <ArrowLeft className="size-4" />Retour
    </button>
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

/** Export CSV (séparateur « ; », UTF-8 avec BOM, lisible dans Excel) d'un tableau affiché. */
export function exporterCsv(nomFichier: string, colonnes: string[], lignes: (string | number | null | undefined)[][]) {
  const cellule = (v: string | number | null | undefined) => {
    const t = v === null || v === undefined ? "" : String(v);
    return /[;"\n]/.test(t) ? `"${t.replace(/"/g, '""')}"` : t;
  };
  const csv = [colonnes, ...lignes].map((l) => l.map(cellule).join(";")).join("\r\n");
  const url = URL.createObjectURL(new Blob(["\ufeff" + csv], { type: "text/csv;charset=utf-8" }));
  const a = document.createElement("a"); a.href = url; a.download = nomFichier.endsWith(".csv") ? nomFichier : `${nomFichier}.csv`; a.click();
  URL.revokeObjectURL(url);
}

export function BoutonExport({ nomFichier, colonnes, lignes, disabled }: { nomFichier: string; colonnes: string[]; lignes: () => (string | number | null | undefined)[][]; disabled?: boolean }) {
  return <Button variant="outline" size="sm" disabled={disabled} onClick={() => exporterCsv(nomFichier, colonnes, lignes())} title="Exporter ce tableau en CSV (Excel)">
    <Download className="size-4" />Exporter</Button>;
}

export const dateCourte = (s?: string) => (s ? new Date(s).toLocaleDateString("fr-FR", { dateStyle: "medium" }) : "—");

/** Télécharge un fichier servi par l'API (jeton inclus) et l'enregistre sous son nom. */
export async function telechargerDepuisApi(url: string, nomParDefaut: string) {
  const r = await apiClient.get(url, { responseType: "blob" });
  const dispo = String(r.headers["content-disposition"] ?? "");
  const nom = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/.exec(dispo)?.[1] ?? nomParDefaut;
  const href = URL.createObjectURL(r.data as Blob);
  const a = document.createElement("a"); a.href = href; a.download = decodeURIComponent(nom); a.click(); URL.revokeObjectURL(href);
}

/** Bouton « Télécharger le modèle » placé à côté de chaque import. */
export function BoutonModele({ type, libelle = "Télécharger le modèle" }: { type: string; libelle?: string }) {
  return <Button type="button" variant="outline" size="sm" onClick={() => telechargerDepuisApi(`/api/referentiel/modeles/${type}`, `modele_${type}.csv`)} title="Fichier d'exemple avec l'en-tête attendu">
    <Download className="size-4" />{libelle}</Button>;
}

/** Tuile d'indicateur (infobox). */
export function Tuile({ titre, valeur, detail, ton, onClick, actif }: { titre: string; valeur: React.ReactNode; detail?: string; ton?: string; onClick?: () => void; actif?: boolean }) {
  const corps = <><span className="text-xs text-muted-foreground">{titre}</span>
    <span className="text-2xl font-semibold tabular-nums" style={ton ? { color: ton } : undefined}>{valeur}</span>{detail && <span className="text-xs text-muted-foreground">{detail}</span>}</>;
  if (onClick) return <button type="button" onClick={onClick} className={`flex flex-col gap-0.5 px-4 py-3 text-left hover:bg-muted/50 ${actif ? "bg-primary/5 ring-1 ring-inset ring-primary" : ""}`}>{corps}</button>;
  return <div className="flex flex-col gap-0.5 px-4 py-3">{corps}</div>;
}

/** Couleurs des états (reprises sur toutes les pages). */
export const TONS = { ok: "#1E5E42", alerte: "#B4541A", critique: "#9B2C2C", neutre: "#5B6B7D", info: "#1F4E79" };
