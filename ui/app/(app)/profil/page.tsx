"use client";

import { Suspense, useState } from "react";
import { useSearchParams } from "next/navigation";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { useAuth } from "@/lib/auth";
import { useMutation } from "@tanstack/react-query";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from "@/components/ui/card";
import { EnTete } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";

export default function Profil() {
  return <Suspense><FormulaireProfil /></Suspense>;
}

function FormulaireProfil() {
  const initial = useSearchParams().get("initial") === "1";
  const { utilisateur, rafraichirUtilisateur } = useAuth();
  const [f, setF] = useState({ ancien: "", nouveau: "", confirmation: "" });
  const m = useMutation({
    mutationFn: () => api.changerMotDePasse(f.ancien, f.nouveau),
    onSuccess: async () => { toast.success("Mot de passe changé"); setF({ ancien: "", nouveau: "", confirmation: "" }); await rafraichirUtilisateur(); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const different = f.confirmation.length > 0 && f.confirmation !== f.nouveau;
  return (
    <>
      <EnTete titre="Mot de passe" />
      {(initial || utilisateur?.motDePasseAChanger) && (
        <Alert className="max-w-md"><AlertDescription>Votre mot de passe a été fixé par un administrateur ou un superviseur : choisissez-en un nouveau, personnel, avant de continuer. Passé 14 jours sans changement, la connexion serait refusée.</AlertDescription></Alert>
      )}
      <Card className="max-w-md"><CardHeader><CardTitle className="text-base">Changer mon mot de passe</CardTitle>
        <CardDescription>Pour un chef d&apos;équipe ou un agent, le mot de passe de la tablette change aussi.</CardDescription></CardHeader>
        <CardContent>
          <form className="space-y-3" onSubmit={(e) => { e.preventDefault(); m.mutate(); }}>
            <div className="space-y-1"><Label htmlFor="a">Mot de passe actuel</Label><Input id="a" type="password" autoComplete="current-password" value={f.ancien} onChange={(e) => setF({ ...f, ancien: e.target.value })} required /></div>
            <div className="space-y-1"><Label htmlFor="n">Nouveau mot de passe</Label><Input id="n" type="password" autoComplete="new-password" minLength={8} value={f.nouveau} onChange={(e) => setF({ ...f, nouveau: e.target.value })} required /></div>
            <div className="space-y-1"><Label htmlFor="c">Confirmation</Label><Input id="c" type="password" autoComplete="new-password" value={f.confirmation} onChange={(e) => setF({ ...f, confirmation: e.target.value })} required aria-invalid={different} />
              {different && <p className="text-xs text-destructive">Les deux mots de passe ne correspondent pas.</p>}</div>
            <Button type="submit" disabled={m.isPending || different || f.nouveau.length < 8}>Changer le mot de passe</Button>
          </form>
        </CardContent></Card>
    </>
  );
}
