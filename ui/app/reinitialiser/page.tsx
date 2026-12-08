"use client";

import { Suspense, useState } from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useMutation, useQuery } from "@tanstack/react-query";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";

function Formulaire() {
  const jeton = useSearchParams().get("jeton") ?? "";
  const router = useRouter();
  const q = useQuery({ queryKey: ["jeton-reinit", jeton], queryFn: () => api.verifierJetonReinitialisation(jeton), enabled: jeton.length > 0, retry: false });
  const [f, setF] = useState({ nouveau: "", confirmation: "" });
  const m = useMutation({
    mutationFn: () => api.reinitialiserParJeton(jeton, f.nouveau),
    onSuccess: () => { toast.success("Mot de passe changé : connectez-vous"); router.replace("/login"); },
  });
  const different = f.confirmation.length > 0 && f.confirmation !== f.nouveau;
  if (!jeton || (q.data && !q.data.valide) || q.error) {
    return (
      <div className="space-y-4">
        <Alert variant="destructive"><AlertDescription>Ce lien de réinitialisation est invalide, déjà utilisé ou expiré.</AlertDescription></Alert>
        <Button asChild variant="outline" className="w-full"><Link href="/mot-de-passe-oublie">Demander un nouveau lien</Link></Button>
      </div>
    );
  }
  if (!q.data) return <p className="text-center text-sm text-muted-foreground">Vérification du lien…</p>;
  return (
    <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); m.mutate(); }}>
      <p className="text-sm text-muted-foreground">Compte <span className="font-medium text-foreground">{q.data.login}</span>.</p>
      {m.error && <Alert variant="destructive"><AlertDescription>{messageErreur(m.error)}</AlertDescription></Alert>}
      <div className="space-y-2"><Label htmlFor="n">Nouveau mot de passe</Label>
        <Input id="n" type="password" autoFocus autoComplete="new-password" minLength={8} value={f.nouveau} onChange={(e) => setF({ ...f, nouveau: e.target.value })} required /></div>
      <div className="space-y-2"><Label htmlFor="c">Confirmation</Label>
        <Input id="c" type="password" autoComplete="new-password" value={f.confirmation} onChange={(e) => setF({ ...f, confirmation: e.target.value })} required aria-invalid={different} />
        {different && <p className="text-xs text-destructive">Les deux mots de passe ne correspondent pas.</p>}</div>
      <Button type="submit" className="w-full" disabled={m.isPending || different || f.nouveau.length < 8}>Enregistrer le mot de passe</Button>
    </form>
  );
}

/** Réinitialisation par lien reçu par courriel (G17). */
export default function PageReinitialiser() {
  return (
    <main className="flex min-h-svh items-center justify-center bg-[linear-gradient(135deg,var(--mg-maintso-nuit)_0%,var(--mg-maintso-fonce)_100%)] p-4">
      <Card className="w-full max-w-sm">
        <CardHeader className="text-center"><CardTitle>Nouveau mot de passe</CardTitle><CardDescription>Au moins 8 caractères.</CardDescription></CardHeader>
        <CardContent><Suspense><Formulaire /></Suspense></CardContent>
      </Card>
    </main>
  );
}
