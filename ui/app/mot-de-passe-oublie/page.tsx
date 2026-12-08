"use client";

import { useState } from "react";
import Link from "next/link";
import { useMutation } from "@tanstack/react-query";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";

/** Mot de passe oublié (G17) : la réponse est la même que le compte existe ou non. */
export default function PageMotDePasseOublie() {
  const [identifiant, setIdentifiant] = useState("");
  const m = useMutation({ mutationFn: () => api.motDePasseOublie(identifiant.trim()) });
  return (
    <main className="flex min-h-svh items-center justify-center bg-[linear-gradient(135deg,var(--mg-maintso-nuit)_0%,var(--mg-maintso-fonce)_100%)] p-4">
      <Card className="w-full max-w-sm">
        <CardHeader className="text-center"><CardTitle>Mot de passe oublié</CardTitle>
          <CardDescription>Comptes web uniquement. Les codes des tablettes sont remis par le superviseur.</CardDescription></CardHeader>
        <CardContent>
          {m.data ? (
            <div className="space-y-4">
              <Alert variant={m.data.courrielDisponible ? "default" : "destructive"}><AlertDescription>{m.data.message}</AlertDescription></Alert>
              <Button asChild variant="outline" className="w-full"><Link href="/login">Retour à la connexion</Link></Button>
            </div>
          ) : (
            <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); m.mutate(); }}>
              {m.error && <Alert variant="destructive"><AlertDescription>{messageErreur(m.error)}</AlertDescription></Alert>}
              <div className="space-y-2"><Label htmlFor="id">Identifiant ou adresse e-mail</Label>
                <Input id="id" autoFocus autoComplete="username" value={identifiant} onChange={(e) => setIdentifiant(e.target.value)} required /></div>
              <Button type="submit" className="w-full" disabled={m.isPending}>{m.isPending ? "Envoi…" : "Recevoir un lien"}</Button>
              <p className="text-center text-sm"><Link href="/login" className="text-muted-foreground underline-offset-4 hover:underline">Retour à la connexion</Link></p>
            </form>
          )}
        </CardContent>
      </Card>
    </main>
  );
}
