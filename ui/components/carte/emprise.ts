import type { LngLatBoundsLike } from "maplibre-gl";

/** Emprise [[ouest, sud], [est, nord]] d'un GeoJSON, ou null s'il n'a aucune coordonnée. */
export function emprise(fc: GeoJSON.FeatureCollection | GeoJSON.Feature | null | undefined): LngLatBoundsLike | null {
  if (!fc) return null;
  let o = 180, s = 90, e = -180, n = -90, trouve = false;
  const visiter = (c: unknown) => {
    if (typeof c?.[0 as keyof typeof c] === "number") { const [x, y] = c as number[]; o = Math.min(o, x); e = Math.max(e, x); s = Math.min(s, y); n = Math.max(n, y); trouve = true; }
    else if (Array.isArray(c)) c.forEach(visiter);
  };
  (fc.type === "FeatureCollection" ? fc.features : [fc]).forEach((f) => f.geometry && "coordinates" in f.geometry && visiter(f.geometry.coordinates));
  return trouve ? [[o, s], [e, n]] : null;
}
