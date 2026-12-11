import { Skeleton } from "@/components/ui/skeleton";

/** Squelette affiché pendant la navigation entre pages (segment en cours de chargement). */
export default function ChargementPage() {
  return (
    <div role="status" aria-live="polite" className="space-y-4">
      <Skeleton className="h-7 w-64" />
      <Skeleton className="h-24 w-full" />
      <Skeleton className="h-64 w-full" />
      <span className="sr-only">Chargement…</span>
    </div>
  );
}
