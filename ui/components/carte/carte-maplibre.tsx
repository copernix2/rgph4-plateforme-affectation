"use client";

import { useEffect, useRef } from "react";
import maplibregl, { type ExpressionSpecification, type LngLatBoundsLike, type Map as CarteGl, type MapMouseEvent } from "maplibre-gl";
import "maplibre-gl/dist/maplibre-gl.css";
import { getAccessToken } from "@/lib/api/client";
import { COULEURS_ILOT, COULEURS_SITUATION, COULEURS_TYPE } from "./couleurs";

export type Fond = { tuiles: string; zoomMin: number; zoomMax: number; emprise: number[] };

type Props = {
  /** Contours du niveau (propriétés = UniteCarte). */
  unites?: GeoJSON.FeatureCollection | null;
  /** Îlots d'une pré-ZD (propriétés : numero, statut, concessions). */
  ilots?: GeoJSON.FeatureCollection | null;
  /** Limite de la pré-ZD. */
  limite?: GeoJSON.Feature | null;
  /** Fokontany de la commune (surimpression, propriétés : code, nom). */
  fokontany?: GeoJSON.FeatureCollection | null;
  /** Concessions (points ; propriétés : cle, type, nbMenages…). */
  points?: GeoJSON.FeatureCollection | null;
  /** Fond raster de la pré-ZD servi par l'API (MBTiles). */
  fond?: Fond | null;
  /** Code de l'unité mise en évidence. */
  selection?: string | null;
  onClicUnite?: (props: Record<string, unknown>) => void;
  onClicPoint?: (props: Record<string, unknown>) => void;
  onSurvolUnite?: (props: Record<string, unknown> | null) => void;
  className?: string;
};

const SITUATION: ExpressionSpecification = ["match", ["get", "situation"],
  "SANS_DECOUPAGE", COULEURS_SITUATION.SANS_DECOUPAGE, "NON_AFFECTEE", COULEURS_SITUATION.NON_AFFECTEE, "AFFECTEE", COULEURS_SITUATION.AFFECTEE,
  "EN_COURS", COULEURS_SITUATION.EN_COURS, "TERMINEE", COULEURS_SITUATION.TERMINEE, COULEURS_SITUATION.NON_AFFECTEE];
const SURFACES: ExpressionSpecification = ["any", ["==", ["geometry-type"], "Polygon"], ["==", ["geometry-type"], "MultiPolygon"]];
const POINTS: ExpressionSpecification = ["==", ["geometry-type"], "Point"];
const TYPE: ExpressionSpecification = ["match", ["get", "type"], 1, COULEURS_TYPE[1], 2, COULEURS_TYPE[2], 3, COULEURS_TYPE[3], 4, COULEURS_TYPE[4], "#374151"];
const ILOT: ExpressionSpecification = ["match", ["get", "statut"], "EN_COURS", COULEURS_ILOT.EN_COURS, "TERMINE", COULEURS_ILOT.TERMINE, COULEURS_ILOT.A_FAIRE];
const VIDE: GeoJSON.FeatureCollection = { type: "FeatureCollection", features: [] };
const FOND_EXTERNE = process.env.NEXT_PUBLIC_FOND_CARTE; // URL de tuiles raster {z}/{x}/{y}, facultative (serveur hors ligne sinon)

function emprise(fc: GeoJSON.FeatureCollection | GeoJSON.Feature | null | undefined): LngLatBoundsLike | null {
  if (!fc) return null;
  let o = 180, s = 90, e = -180, n = -90, trouve = false;
  const visiter = (c: unknown) => {
    if (typeof c?.[0 as keyof typeof c] === "number") { const [x, y] = c as number[]; o = Math.min(o, x); e = Math.max(e, x); s = Math.min(s, y); n = Math.max(n, y); trouve = true; }
    else if (Array.isArray(c)) c.forEach(visiter);
  };
  (fc.type === "FeatureCollection" ? fc.features : [fc]).forEach((f) => f.geometry && "coordinates" in f.geometry && visiter(f.geometry.coordinates));
  return trouve ? [[o, s], [e, n]] : null;
}

/** Carte MapLibre sans fond externe par défaut : contours colorés par situation, îlots, points des concessions, fond MBTiles. */
export default function CarteMapLibre({ unites, ilots, limite, fokontany, points, fond, selection, onClicUnite, onClicPoint, onSurvolUnite, className }: Props) {
  const conteneur = useRef<HTMLDivElement>(null);
  const carte = useRef<CarteGl | null>(null);
  const prete = useRef(false);
  const rappels = useRef({ onClicUnite, onClicPoint, onSurvolUnite });
  useEffect(() => { rappels.current = { onClicUnite, onClicPoint, onSurvolUnite }; }, [onClicUnite, onClicPoint, onSurvolUnite]);

  useEffect(() => {
    if (!conteneur.current || carte.current) return;
    const m = new maplibregl.Map({
      container: conteneur.current, center: [47.52, -18.9], zoom: 10, attributionControl: false, dragRotate: false,
      style: { version: 8, sources: {}, layers: [{ id: "arriere-plan", type: "background", paint: { "background-color": "#F3F4F6" } }] },
      transformRequest: (url) => {
        if (url.startsWith("/api/") || url.startsWith(window.location.origin + "/api/")) {
          const j = getAccessToken();
          return { url, headers: j ? { Authorization: `Bearer ${j}` } : {} };
        }
        return { url };
      },
    });
    m.addControl(new maplibregl.NavigationControl({ showCompass: false }), "top-right");
    m.addControl(new maplibregl.ScaleControl({ unit: "metric" }), "bottom-left");
    m.on("load", () => {
      if (FOND_EXTERNE) {
        m.addSource("fond-externe", { type: "raster", tiles: [FOND_EXTERNE], tileSize: 256, attribution: "" });
        m.addLayer({ id: "fond-externe", type: "raster", source: "fond-externe", paint: { "raster-opacity": 0.8 } });
      }
      m.addSource("unites", { type: "geojson", data: VIDE });
      m.addSource("ilots", { type: "geojson", data: VIDE });
      m.addSource("limite", { type: "geojson", data: VIDE });
      m.addSource("points", { type: "geojson", data: VIDE });
      m.addSource("fokontany", { type: "geojson", data: VIDE });
      m.addLayer({ id: "unites-remplissage", type: "fill", source: "unites", filter: SURFACES, paint: { "fill-color": SITUATION, "fill-opacity": ["case", ["boolean", ["feature-state", "survol"], false], 0.75, 0.5] } });
      m.addLayer({ id: "unites-contour", type: "line", source: "unites", filter: SURFACES, paint: { "line-color": "#FFFFFF", "line-width": 1.2 } });
      m.addLayer({ id: "unites-selection", type: "line", source: "unites", filter: ["all", SURFACES, ["==", ["get", "code"], ""]], paint: { "line-color": "#111827", "line-width": 3 } });
      // Unités sans contour (liste nationale des communes) : un point par unité, même couleur de situation
      m.addLayer({ id: "unites-points", type: "circle", source: "unites", filter: POINTS, paint: {
        "circle-color": SITUATION, "circle-radius": ["case", ["boolean", ["feature-state", "survol"], false], 8, 6],
        "circle-stroke-color": ["case", ["boolean", ["feature-state", "selection"], false], "#111827", "#FFFFFF"],
        "circle-stroke-width": ["case", ["boolean", ["feature-state", "selection"], false], 3, 1.5] } });
      m.addLayer({ id: "ilots-remplissage", type: "fill", source: "ilots", paint: { "fill-color": ILOT, "fill-opacity": 0.45 } });
      m.addLayer({ id: "ilots-contour", type: "line", source: "ilots", paint: { "line-color": "#6B7280", "line-width": 1, "line-dasharray": [2, 2] } });
      m.addLayer({ id: "limite", type: "line", source: "limite", paint: { "line-color": "#111827", "line-width": 2.5 } });
      m.addLayer({ id: "fokontany-contour", type: "line", source: "fokontany", paint: { "line-color": "#7C2D12", "line-width": 1.5, "line-dasharray": [4, 3] } });
      m.addLayer({ id: "points", type: "circle", source: "points", paint: {
        "circle-color": TYPE, "circle-radius": ["interpolate", ["linear"], ["zoom"], 12, 3, 16, 6, 19, 9],
        "circle-stroke-color": "#FFFFFF", "circle-stroke-width": 1 } });
      let survol: string | number | undefined;
      for (const couche of ["unites-remplissage", "unites-points"]) {
        m.on("mousemove", couche, (e: MapMouseEvent & { features?: GeoJSON.Feature[] }) => {
          const f = e.features?.[0];
          m.getCanvas().style.cursor = f ? "pointer" : "";
          const id = f?.id;
          if (survol !== undefined && survol !== id) m.setFeatureState({ source: "unites", id: survol }, { survol: false });
          if (id !== undefined) m.setFeatureState({ source: "unites", id }, { survol: true });
          survol = id;
          rappels.current.onSurvolUnite?.(f ? (f.properties as Record<string, unknown>) : null);
        });
        m.on("mouseleave", couche, () => {
          m.getCanvas().style.cursor = "";
          if (survol !== undefined) m.setFeatureState({ source: "unites", id: survol }, { survol: false });
          survol = undefined;
          rappels.current.onSurvolUnite?.(null);
        });
        m.on("click", couche, (e: MapMouseEvent & { features?: GeoJSON.Feature[] }) => {
          const f = e.features?.[0];
          if (f) { e.preventDefault(); rappels.current.onClicUnite?.(f.properties as Record<string, unknown>); }
        });
      }
      m.on("mouseenter", "points", () => { m.getCanvas().style.cursor = "pointer"; });
      m.on("mouseleave", "points", () => { m.getCanvas().style.cursor = ""; });
      m.on("click", "points", (e: MapMouseEvent & { features?: GeoJSON.Feature[] }) => {
        const f = e.features?.[0];
        if (f) { e.preventDefault(); rappels.current.onClicPoint?.(f.properties as Record<string, unknown>); }
      });
      prete.current = true;
      m.fire("donnees-pretes");
    });
    carte.current = m;
    // Le conteneur peut changer de taille après la création (grille, panneau latéral) : on resynchronise le canevas.
    const observateur = new ResizeObserver(() => m.resize());
    observateur.observe(conteneur.current);
    (conteneur.current as HTMLDivElement & { __carte?: maplibregl.Map }).__carte = m;
    return () => { observateur.disconnect(); m.remove(); carte.current = null; prete.current = false; };
  }, []);

  // Données : rejouées quand la carte est prête
  useEffect(() => {
    const m = carte.current;
    if (!m) return;
    const appliquer = () => {
      const u = unites ? { ...unites, features: unites.features.map((f, i) => ({ ...f, id: i + 1 })) } : VIDE;
      (m.getSource("unites") as maplibregl.GeoJSONSource).setData(u);
      (m.getSource("ilots") as maplibregl.GeoJSONSource).setData(ilots ?? VIDE);
      (m.getSource("limite") as maplibregl.GeoJSONSource).setData(limite ? { type: "FeatureCollection", features: [limite] } : VIDE);
      (m.getSource("points") as maplibregl.GeoJSONSource).setData(points ?? VIDE);
      (m.getSource("fokontany") as maplibregl.GeoJSONSource).setData(fokontany ?? VIDE);
      const e = emprise(unites && unites.features.length ? unites : limite ?? ilots ?? points);
      if (e) m.fitBounds(e, { padding: 32, duration: 400, maxZoom: fond ? 18 : unites?.features.length === 1 && unites.features[0].geometry?.type === "Point" ? 11 : 15 });
    };
    if (prete.current) appliquer(); else m.once("donnees-pretes", appliquer);
  }, [unites, ilots, limite, fokontany, points, fond]);

  // Fond raster de la pré-ZD (MBTiles via l'API)
  useEffect(() => {
    const m = carte.current;
    if (!m) return;
    const appliquer = () => {
      if (m.getLayer("fond-prezd")) m.removeLayer("fond-prezd");
      if (m.getSource("fond-prezd")) m.removeSource("fond-prezd");
      if (!fond) return;
      const src: maplibregl.RasterSourceSpecification = { type: "raster", tiles: [fond.tuiles], tileSize: 256, minzoom: fond.zoomMin, maxzoom: fond.zoomMax };
      if (fond.emprise?.length === 4) src.bounds = fond.emprise as [number, number, number, number];
      m.addSource("fond-prezd", src);
      m.addLayer({ id: "fond-prezd", type: "raster", source: "fond-prezd" }, "unites-remplissage");
    };
    if (prete.current) appliquer(); else m.once("donnees-pretes", appliquer);
  }, [fond]);

  const idsSelection = useRef<(string | number)[]>([]);
  useEffect(() => {
    const m = carte.current;
    if (!m || !prete.current) return;
    m.setFilter("unites-selection", ["all", SURFACES, ["==", ["get", "code"], selection ?? ""]]);
    idsSelection.current.forEach((id) => m.setFeatureState({ source: "unites", id }, { selection: false }));
    idsSelection.current = (unites?.features ?? []).map((f, i) => ({ f, id: i + 1 })).filter(({ f }) => f.properties?.code === selection).map(({ id }) => id);
    idsSelection.current.forEach((id) => m.setFeatureState({ source: "unites", id }, { selection: true }));
  }, [selection, unites]);

  return <div ref={conteneur} className={className ?? "h-[520px] w-full rounded-md border"} role="img" aria-label="Carte de situation" />;
}
