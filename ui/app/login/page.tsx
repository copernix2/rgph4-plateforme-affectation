"use client";

import { Suspense, useState } from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { accueil, useAuth } from "@/lib/auth";
import { messageErreur } from "@/lib/api/client";

function Formulaire() {
  const { connecter } = useAuth();
  const router = useRouter();
  const expire = useSearchParams().get("expire");
  const [login, setLogin] = useState("");
  const [mdp, setMdp] = useState("");
  const [erreur, setErreur] = useState<string | null>(null);
  const [envoi, setEnvoi] = useState(false);

  async function soumettre(e: React.FormEvent) {
    e.preventDefault();
    setErreur(null);
    setEnvoi(true);
    try {
      const u = await connecter(login.trim(), mdp);
      router.replace(accueil(u.role, u));
    } catch (err) {
      setErreur(messageErreur(err));
      setEnvoi(false);
    }
  }

  return (
    <form onSubmit={soumettre} className="space-y-4">
      {expire && !erreur && (
        <Alert><AlertDescription>Votre session a expiré. Reconnectez-vous pour continuer.</AlertDescription></Alert>
      )}
      {erreur && <Alert variant="destructive"><AlertDescription>{erreur}</AlertDescription></Alert>}
      <div className="space-y-2">
        <Label htmlFor="login">Identifiant</Label>
        <Input id="login" autoComplete="username" autoFocus value={login} onChange={(e) => { setLogin(e.target.value); setErreur(null); }} required />
      </div>
      <div className="space-y-2">
        <Label htmlFor="mdp">Mot de passe</Label>
        <Input id="mdp" type="password" autoComplete="current-password" value={mdp} onChange={(e) => { setMdp(e.target.value); setErreur(null); }} required />
      </div>
      <Button type="submit" className="w-full" disabled={envoi}>{envoi ? "Connexion…" : "Se connecter"}</Button>
      <p className="text-center text-sm"><Link href="/mot-de-passe-oublie" className="text-muted-foreground underline-offset-4 hover:underline">Mot de passe oublié ?</Link></p>
    </form>
  );
}

export default function PageConnexion() {
  return (
    <main className="flex min-h-svh flex-col bg-[linear-gradient(135deg,var(--mg-maintso-nuit)_0%,var(--mg-maintso-fonce)_100%)]">
      <div className="bande-saina" aria-hidden />
      <div className="flex flex-1 items-center justify-center p-4">
      <Card className="w-full max-w-sm overflow-hidden pt-0">
        <div className="bande-saina" aria-hidden />
        <CardHeader className="text-center">
          {/* eslint-disable-next-line @next/next/no-img-element -- logo statique de public/, pas d'optimiseur d'images en sortie autonome hors ligne */}
          <img src="/logo_instat.png" alt="INSTAT Madagascar" className="mx-auto mb-3 h-16 w-auto" />
          <CardTitle>RGPH-4 Madagascar</CardTitle>
          <CardDescription>Affectation et suivi de la cartographie censitaire</CardDescription>
        </CardHeader>
        <CardContent>
          <Suspense><Formulaire /></Suspense>
          <p className="mt-6 text-center text-xs text-muted-foreground">Accès réservé aux comptes nominatifs de l&apos;INSTAT. Toutes les actions sont journalisées.</p>
        </CardContent>
      </Card>
      </div>
      <p className="pb-4 text-center text-xs tracking-wide text-white/70">INSTAT Madagascar · Système National de Cartographie · RGPH-4</p>
    </main>
  );
}
