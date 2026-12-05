import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { Statut, Vide, dateHeure, taille } from "@/components/commun/commun";

describe("composants communs", () => {
  it("Statut affiche le libellé français du statut, ou la valeur brute", () => {
    render(<><Statut valeur="PUBLIE" /><Statut valeur="RETIRE" /><Statut valeur="INCONNU" /></>);
    expect(screen.getByText("Publié")).toBeInTheDocument();
    expect(screen.getByText("Retiré")).toBeInTheDocument();
    expect(screen.getByText("INCONNU")).toBeInTheDocument();
  });

  it("Vide et formats", () => {
    render(<Vide>Aucune pré-ZD</Vide>);
    expect(screen.getByText("Aucune pré-ZD")).toBeInTheDocument();
    expect(dateHeure(undefined)).toBe("—");
    expect(taille(1536)).toBe("2 Ko");
    expect(taille(1_500_000)).toBe("1.5 Mo");
  });
});
