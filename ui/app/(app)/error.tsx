"use client";

import { useEffect } from "react";
import { AlertTriangle } from "lucide-react";
import { Button } from "@/components/ui/button";

/** Erreur de rendu d'une page : message lisible et bouton « Réessayer » au lieu d'un écran blanc. */
export default function ErreurPage({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  useEffect(() => { console.error("Erreur de page", error); }, [error]);
  return (
    <div role="alert" className="mx-auto mt-10 max-w-lg space-y-3 rounded-md border border-red-300 bg-red-50 p-4 text-sm text-red-900">
      <div className="flex items-center gap-2 font-medium"><AlertTriangle className="size-4" />La page n&apos;a pas pu s&apos;afficher</div>
      <p>{error.message || "Erreur inattendue."} Réessayez ; si le problème persiste, signalez-le à l&apos;administrateur{error.digest ? ` (référence ${error.digest})` : ""}.</p>
      <Button variant="outline" onClick={reset}>Réessayer</Button>
    </div>
  );
}
