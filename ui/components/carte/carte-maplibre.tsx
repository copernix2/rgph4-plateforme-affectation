"use client";

import { useEffect, useRef } from "react";
import maplibregl, { type ExpressionSpecification, type Map as CarteGl, type MapMouseEvent } from "maplibre-gl";
import "maplibre-gl/dist/maplibre-gl.css";
import { getAccessToken, rafraichirSession } from "@/lib/api/client";
import { emprise } from "@/components/carte/emprise";
import { CLASSES_TAUX, COULEURS_CLASSE, COULEURS_ILOT, COULEURS_SITUATION, COULEURS_TYPE, COULEUR_BATI_INITIAL, COULEUR_SANS_PRE_ZD, LIBELLES_COLORATION, LIBELLES_SITUATION, expressionColoration, type ColorationCarte } from "./couleurs";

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
  /** Bâtiments initiaux détectés au bureau (points ; propriétés : code, ilot, numero), sous les concessions. */
  batis?: GeoJSON.FeatureCollection | null;
  /** Fond raster de la pré-ZD servi par l'API (MBTiles). */
  fond?: Fond | null;
  /** Code de l'unité mise en évidence. */
  selection?: string | null;
  /** Coloration des unités : situation (défaut) ou choroplèthe sur un taux (sprint G8). */
  coloration?: ColorationCarte;
  /** Reçoit la fonction d'export PNG (carte + titre + légende) dès que la carte est prête. */
  onExportPret?: (exporter: (titre: string) => Promise<Blob | null>) => void;
  onClicUnite?: (props: Record<string, unknown>) => void;
  onClicPoint?: (props: Record<string, unknown>) => void;
  onSurvolUnite?: (props: Record<string, unknown> | null) => void;
  /** Erreur de chargement d'une couche ou d'une tuile (401, 404, 503…) : affichée par la page au lieu d'un fond muet. */
  onErreur?: (message: string) => void;
  className?: string;
};

const SITUATION: ExpressionSpecification = ["match", ["get", "situation"],
  "SANS_DECOUPAGE", COULEURS_SITUATION.SANS_DECOUPAGE, "NON_AFFECTEE", COULEURS_SITUATION.NON_AFFECTEE, "PARTIELLE", COULEURS_SITUATION.PARTIELLE, "AFFECTEE", COULEURS_SITUATION.AFFECTEE,
  "EN_COURS", COULEURS_SITUATION.EN_COURS, "TERMINEE", COULEURS_SITUATION.TERMINEE, COULEURS_SITUATION.NON_AFFECTEE];
const SURFACES: ExpressionSpecification = ["any", ["==", ["geometry-type"], "Polygon"], ["==", ["geometry-type"], "MultiPolygon"]];
const POINTS: ExpressionSpecification = ["==", ["geometry-type"], "Point"];
/** Couleur d'une concession : classe servie par l'API (forme du bâtiment ou type d'unité), sinon type P00. */
const TYPE = ["case", ["has", "classe"],
  ["match", ["get", "classe"], ...Object.entries(COULEURS_CLASSE).flat(), COULEURS_CLASSE.T0],
  ["match", ["get", "type"], 1, COULEURS_TYPE[1], 2, COULEURS_TYPE[2], 3, COULEURS_TYPE[3], 4, COULEURS_TYPE[4], "#374151"]] as unknown as ExpressionSpecification;
const ILOT: ExpressionSpecification = ["match", ["get", "statut"], "EN_COURS", COULEURS_ILOT.EN_COURS, "TERMINE", COULEURS_ILOT.TERMINE, COULEURS_ILOT.A_FAIRE];
const VIDE: GeoJSON.FeatureCollection = { type: "FeatureCollection", features: [] };
const FOND_EXTERNE = process.env.NEXT_PUBLIC_FOND_CARTE; // URL de tuiles raster {z}/{x}/{y}, facultative (serveur hors ligne sinon)


/** Carte MapLibre sans fond externe par défaut : contours colorés par situation, îlots, points des concessions, fond MBTiles. */
export default function CarteMapLibre({ unites, ilots, limite, fokontany, points, batis, fond, selection, coloration = "situation", onExportPret, onClicUnite, onClicPoint, onSurvolUnite, onErreur, className }: Props) {
  const conteneur = useRef<HTMLDivElement>(null);
  const carte = useRef<CarteGl | null>(null);
  const prete = useRef(false);
  const rappels = useRef({ onClicUnite, onClicPoint, onSurvolUnite, onErreur });
  useEffect(() => { rappels.current = { onClicUnite, onClicPoint, onSurvolUnite, onErreur }; }, [onClicUnite, onClicPoint, onSurvolUnite, onErreur]);

  useEffect(() => {
    if (!conteneur.current || carte.current) return;
    const m = new maplibregl.Map({
      container: conteneur.current, center: [47.52, -18.9], zoom: 10, attributionControl: false, dragRotate: false,
      canvasContextAttributes: { preserveDrawingBuffer: true }, // export PNG (sprint G8)
      style: { version: 8, sources: {}, layers: [{ id: "arriere-plan", type: "background", paint: { "background-color": "#F3F4F6" } }] },
      transformRequest: (url) => {
        if (url.startsWith("/api/") || url.startsWith(window.location.origin + "/api/")) {
          const j = getAccessToken();
          return { url, headers: j ? { Authorization: `Bearer ${j}` } : {} };
        }
        return { url };
      },
    });
    // Tuiles ou couches en échec : jeton expiré (401) → session rafraîchie puis fond rechargé ; sinon message à la page
    let rafraichissement: Promise<unknown> | null = null;
    m.on("error", (ev) => {
      const err = (ev as { error?: { status?: number; message?: string } }).error;
      const statut = err?.status;
      if (statut === 401) {
        if (!rafraichissement) rafraichissement = rafraichirSession().then(() => {
          const src = m.getSource("fond-prezd") as (maplibregl.RasterTileSource & { setTiles?: (t: string[]) => void }) | undefined;
          const tuiles = (src as { tiles?: string[] } | undefined)?.tiles;
          if (src?.setTiles && tuiles) src.setTiles([...tuiles]);
        }).catch(() => rappels.current.onErreur?.("Session expirée : reconnectez-vous pour afficher la carte")).finally(() => { rafraichissement = null; });
        return;
      }
      if (statut === 204 || statut === 404) return; // tuile absente du MBTiles : normal hors emprise
      rappels.current.onErreur?.(statut ? `Fond de carte indisponible (erreur ${statut})` : err?.message ?? "Fond de carte indisponible");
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
      m.addSource("batis", { type: "geojson", data: VIDE });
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
      m.addLayer({ id: "batis", type: "circle", source: "batis", paint: {
        "circle-color": COULEUR_BATI_INITIAL.fond, "circle-opacity": 0.85, "circle-radius": ["interpolate", ["linear"], ["zoom"], 12, 1.5, 16, 3, 19, 5],
        "circle-stroke-color": COULEUR_BATI_INITIAL.bord, "circle-stroke-width": 1 } });
      m.addLayer({ id: "points", type: "circle", source: "points", paint: {
        "circle-color": TYPE, "circle-radius": ["interpolate", ["linear"], ["zoom"], 12, 3.5, 16, 6.5, 19, 9.5],
        "circle-stroke-color": "#FFFFFF", "circle-stroke-width": 1.5 } });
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
          if (!f) return;
          e.preventDefault();
          // Au toucher (tablette), pas de survol : le détail s'affiche sur le clic avant de descendre d'un niveau
          rappels.current.onSurvolUnite?.(f.properties as Record<string, unknown>);
          rappels.current.onClicUnite?.(f.properties as Record<string, unknown>);
        });
      }
      m.on("mouseenter", "points", () => { m.getCanvas().style.cursor = "pointer"; });
      m.on("mouseleave", "points", () => { m.getCanvas().style.cursor = ""; });
      m.on("click", "points", (e: MapMouseEvent & { features?: GeoJSON.Feature[] }) => {
        const f = e.features?.[0];
        if (f) { e.preventDefault(); rappels.current.onClicPoint?.(f.properties as Record<string, unknown>); }
      });
      // Bâtiment initial : bulle légère (n°, îlot, estimations du labo), sans ouvrir de fiche
      m.on("mouseenter", "batis", () => { m.getCanvas().style.cursor = "pointer"; });
      m.on("mouseleave", "batis", () => { m.getCanvas().style.cursor = ""; });
      m.on("click", "batis", (e: MapMouseEvent & { features?: GeoJSON.Feature[] }) => {
        const f = e.features?.[0];
        if (!f || e.defaultPrevented) return;
        const p = (f.properties ?? {}) as Record<string, unknown>;
        const div = document.createElement("div");
        div.className = "text-xs";
        const lignes = [`Bâtiment initial ${p.numero ?? ""} · îlot ${p.ilot ?? ""}`, "Détecté au bureau (labo SIG)", `Code : ${p.code ?? ""}`];
        if (p.menagesAv != null) lignes.push(`Ménages estimés : ${p.menagesAv}`);
        lignes.forEach((t, i) => { const l = document.createElement(i === 0 ? "strong" : "div"); l.textContent = t; div.appendChild(l); });
        new maplibregl.Popup({ closeButton: true, maxWidth: "240px" }).setLngLat(e.lngLat).setDOMContent(div).addTo(m);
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
      (m.getSource("batis") as maplibregl.GeoJSONSource).setData(batis ?? VIDE);
      (m.getSource("fokontany") as maplibregl.GeoJSONSource).setData(fokontany ?? VIDE);
      const e = emprise(unites && unites.features.length ? unites : limite ?? ilots ?? points);
      if (e) m.fitBounds(e, { padding: 32, duration: 400, maxZoom: fond ? 18 : unites?.features.length === 1 && unites.features[0].geometry?.type === "Point" ? 11 : 15 });
    };
    if (prete.current) appliquer(); else m.once("donnees-pretes", appliquer);
  }, [unites, ilots, limite, fokontany, points, batis, fond]);

  // Coloration des unités (situation ou choroplèthe) : sprint G8
  useEffect(() => {
    const m = carte.current;
    if (!m) return;
    const appliquer = () => {
      const e = expressionColoration(coloration) as ExpressionSpecification;
      m.setPaintProperty("unites-remplissage", "fill-color", e);
      m.setPaintProperty("unites-points", "circle-color", e);
      // choroplèthe : teintes pleines pour que la carte corresponde à la légende
      const survol = coloration === "situation" ? [0.75, 0.5] : [0.95, 0.85];
      m.setPaintProperty("unites-remplissage", "fill-opacity", ["case", ["boolean", ["feature-state", "survol"], false], survol[0], survol[1]]);
    };
    if (prete.current) appliquer(); else m.once("donnees-pretes", appliquer);
  }, [coloration]);

  // Export PNG : carte rendue + bandeau de titre + légende, pour les réunions (sprint G8)
  const colorationCourante = useRef(coloration);
  useEffect(() => { colorationCourante.current = coloration; }, [coloration]);
  useEffect(() => {
    if (!onExportPret) return;
    onExportPret((titre: string) => new Promise((resoudre) => {
      const m = carte.current;
      if (!m) return resoudre(null);
      m.once("idle", () => {
        const src = m.getCanvas();
        const ratio = window.devicePixelRatio || 1;
        const marge = 24, bandeau = 44, legende = 54;
        const c = document.createElement("canvas");
        c.width = src.width + 2 * marge * ratio; c.height = src.height + (bandeau + legende + 2 * marge) * ratio;
        const g = c.getContext("2d");
        if (!g) return resoudre(null);
        g.scale(ratio, ratio);
        g.fillStyle = "#FFFFFF"; g.fillRect(0, 0, c.width, c.height);
        g.fillStyle = "#111827"; g.font = "bold 16px sans-serif"; g.fillText(titre, marge, marge + 18);
        g.fillStyle = "#6B7280"; g.font = "11px sans-serif"; g.fillText(`RGPH-4 Madagascar – ${new Date().toLocaleString("fr-FR")}`, marge, marge + 36);
        g.drawImage(src, marge * ratio, (marge + bandeau) * ratio, src.width, src.height);
        const mode = colorationCourante.current;
        const items = mode === "situation"
          ? (Object.keys(COULEURS_SITUATION) as (keyof typeof COULEURS_SITUATION)[]).map((k) => ({ couleur: COULEURS_SITUATION[k], libelle: LIBELLES_SITUATION[k] }))
          : [...CLASSES_TAUX.map((k) => ({ couleur: k.couleur, libelle: k.libelle })), { couleur: COULEUR_SANS_PRE_ZD, libelle: "Découpage non chargé" }];
        const largeur = c.width / ratio - marge;
        let x = marge, y = marge + bandeau + src.height / ratio + 20;
        g.font = "11px sans-serif";
        if (mode !== "situation") { g.fillStyle = "#111827"; g.fillText(LIBELLES_COLORATION[mode] + " :", x, y + 4); x += g.measureText(LIBELLES_COLORATION[mode] + " :").width + 10; }
        for (const it of items) {
          const l = 16 + g.measureText(it.libelle).width + 14;
          if (x + l > largeur) { x = marge; y += 18; } // légende sur deux lignes si la carte est étroite
          g.fillStyle = it.couleur; g.fillRect(x, y - 6, 12, 12); x += 16;
          g.fillStyle = "#374151"; g.fillText(it.libelle, x, y + 4); x += g.measureText(it.libelle).width + 14;
        }
        c.toBlob((b) => resoudre(b), "image/png");
      });
      m.triggerRepaint();
    }));
  }, [onExportPret]);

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

  return <div ref={conteneur} className={className ?? "h-[60dvh] min-h-[360px] w-full rounded-md border"} role="application" aria-label="Carte de situation : zoom et déplacement à la souris ou au doigt, clic sur une unité pour descendre d'un niveau" />;
}
