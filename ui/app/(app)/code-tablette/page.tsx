"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { KeyRound } from "lucide-react";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { EnTete, Erreur } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";

/** Niveau central : réponse au code de réinitialisation affiché par la tablette, visible par tous les profils. */
export default function PageCodeTablette() {
  const [code, setCode] = useState("");
  const propre = code.replace(/\D/g, "").slice(0, 4);
  const q = useQuery({ queryKey: ["code-tablette", propre], queryFn: () => api.codeTablette(propre), enabled: propre.length === 4 });
  return (
    <>
      <EnTete titre="Code tablette" description="Quand un chef d'équipe ou un agent choisit « Effacer la configuration » sur la tablette, CARTO2027 affiche un code à 4 chiffres. Saisissez ce code : la plateforme donne la réponse à taper sur la tablette." />
      <Card className="max-w-lg">
        <CardHeader><CardTitle className="flex items-center gap-2"><KeyRound className="size-5" />Réponse au code</CardTitle><CardDescription>Le code change à chaque demande ; la réponse ne vaut que pour ce code.</CardDescription></CardHeader>
        <CardContent className="space-y-4">
          <div className="space-y-2">
            <Label htmlFor="code">Code affiché par la tablette</Label>
            <Input id="code" inputMode="numeric" autoComplete="off" placeholder="4 chiffres" maxLength={4} value={propre} onChange={(e) => setCode(e.target.value)} className="max-w-[12rem] text-2xl tracking-[0.5em] tabular-nums" aria-label="Code affiché par la tablette" />
          </div>
          {q.error ? <Erreur erreur={q.error} /> : q.data ? (
            <div className="rounded-md border bg-muted/40 p-4">
              <div className="text-sm text-muted-foreground">Réponse à taper sur la tablette pour le code {q.data.code}</div>
              <div className="mt-1 text-4xl font-semibold tracking-[0.5em] tabular-nums" data-testid="reponse-code">{q.data.reponse}</div>
            </div>
          ) : <p className="text-sm text-muted-foreground">Saisissez les 4 chiffres pour obtenir la réponse.</p>}
        </CardContent>
      </Card>
    </>
  );
}
