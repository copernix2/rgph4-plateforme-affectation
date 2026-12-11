import * as React from "react"

const MOBILE_BREAKPOINT = 768

const abonner = (rappel: () => void) => {
  const mql = window.matchMedia(`(max-width: ${MOBILE_BREAKPOINT - 1}px)`)
  mql.addEventListener("change", rappel)
  return () => mql.removeEventListener("change", rappel)
}
const lire = () => window.innerWidth < MOBILE_BREAKPOINT
const lireServeur = () => false

/** Largeur d'écran mobile (< 768 px), lue comme un état externe : pas de rendu en cascade, rendu serveur à « non ». */
export function useIsMobile() {
  return React.useSyncExternalStore(abonner, lire, lireServeur)
}
