"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api/endpoints";

/** Phase par défaut réglée par l'administrateur ("0" formation, "1" terrain) ; terrain tant que le réglage n'est pas lu. */
export function usePhaseParDefaut(): string {
  const q = useQuery({ queryKey: ["parametres"], queryFn: api.parametres, staleTime: 60_000 });
  return String(q.data?.phaseParDefaut ?? 1);
}
