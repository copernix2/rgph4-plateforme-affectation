package mg.instat.rgph4.infrastructure.rapport;

import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.RedacteurRapport;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/** Mise en page du rapport de coordination avec OpenPDF (sprint G9) : A4, polices standard, tableaux simples, lisible imprimé. */
@Component
public class RedacteurRapportOpenPdf implements RedacteurRapport {

    private static final Font TITRE = new Font(Font.HELVETICA, 16, Font.BOLD);
    private static final Font SOUS_TITRE = new Font(Font.HELVETICA, 10, Font.NORMAL, Color.DARK_GRAY);
    private static final Font SECTION = new Font(Font.HELVETICA, 12, Font.BOLD, new Color(0x1f, 0x4e, 0x79));
    private static final Font TEXTE = new Font(Font.HELVETICA, 9);
    private static final Font GRAS = new Font(Font.HELVETICA, 9, Font.BOLD);
    private static final Font ENTETE = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
    private static final Font CELLULE = new Font(Font.HELVETICA, 8);
    private static final Color FOND_ENTETE = new Color(0x1f, 0x4e, 0x79);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private final ZoneId fuseau;

    public RedacteurRapportOpenPdf(@org.springframework.beans.factory.annotation.Value("${app.alertes.metier.fuseau:Indian/Antananarivo}") String fuseau) {
        this.fuseau = ZoneId.of(fuseau);
    }

    @Override
    public byte[] pdf(Vues.RapportHebdo r) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 40, 40, 40, 40);
        PdfWriter.getInstance(doc, sortie);
        doc.addTitle(r.titre());
        doc.addAuthor("Plateforme RGPH-4 Madagascar");
        doc.open();
        doc.add(new Paragraph("RGPH-4 Madagascar – cartographie censitaire", SOUS_TITRE));
        doc.add(new Paragraph(r.titre(), TITRE));
        doc.add(new Paragraph("Périmètre : " + r.perimetre() + " · généré le " + DATE_HEURE.withZone(fuseau).format(r.genereLe())
                + (r.generePar() == null ? "" : " par " + r.generePar()), SOUS_TITRE));
        doc.add(Chunk.NEWLINE);

        section(doc, "1. Situation d'ensemble");
        Vues.Synthese s = r.synthese();
        Vues.Calendrier c = r.calendrier();
        PdfPTable t = tableau(4, 1f, 1f, 1f, 1f);
        tuile(t, "Équipes", String.valueOf(s.nbEquipes()));
        tuile(t, "Communes affectées", s.nbCommunesAffectees() + " / " + s.nbCommunes());
        tuile(t, "Pré-ZD affectées", s.preZdAffectees() + " / " + s.nbPreZd());
        tuile(t, "Pré-ZD validées", String.valueOf(s.preZdValidees()));
        tuile(t, "Îlots terminés", s.ilotsTermines() + " / " + s.nbIlots() + " (" + pourcent(s.tauxAvancement()) + ")");
        tuile(t, "Découpages à valider", String.valueOf(s.decoupagesEnAttente()));
        tuile(t, "Cartes publiées", String.valueOf(s.paquetsPublies()));
        tuile(t, "Jour du test", c.jourN() == null ? "—" : "J" + c.jourN() + " / " + c.dureeJours());
        doc.add(t);
        Paragraph rythme = new Paragraph();
        rythme.add(new Chunk("Rythme : ", GRAS));
        rythme.add(new Chunk(r.rythmeMenagesParJour() == null ? "non mesurable (pas de données journalières)" : Math.round(r.rythmeMenagesParJour()) + " ménages listés par jour", TEXTE));
        rythme.add(new Chunk("   Fin projetée : ", GRAS));
        rythme.add(new Chunk(r.dateFinProjetee() == null ? "—" : DATE.format(r.dateFinProjetee()), TEXTE));
        rythme.add(new Chunk("   Fin prévue : ", GRAS));
        rythme.add(new Chunk(c.dateFinPrevue() == null ? "non fixée" : DATE.format(c.dateFinPrevue()), TEXTE));
        rythme.setSpacingBefore(6);
        doc.add(rythme);
        if (!s.sourceBreakout()) doc.add(new Paragraph("Source des avancements : démonstration ou SIG (CSWeb non branché) ; les volumes terrain ne sont pas encore reçus.", SOUS_TITRE));

        section(doc, "2. Points d'attention");
        if (r.pointsAttention().isEmpty()) doc.add(new Paragraph("Aucun point d'attention cette semaine.", TEXTE));
        else {
            com.lowagie.text.List liste = new com.lowagie.text.List(false, 12);
            for (String p : r.pointsAttention()) liste.add(new ListItem(p, TEXTE));
            doc.add(liste);
        }

        section(doc, "3. Avancement par région et district");
        PdfPTable terr = tableau(9, 2f, 0.8f, 1f, 0.9f, 1f, 0.9f, 1.1f, 1f, 1.3f);
        entetes(terr, "Territoire", "Équipes", "Pré-ZD aff.", "Avec carte", "Avec données", "Validées", "Îlots terminés", "Ménages listés", "Avancement");
        for (Vues.AvancementTerritoire a : r.territoires()) {
            boolean region = a.districtCode() == null;
            Font f = region ? new Font(Font.HELVETICA, 8, Font.BOLD) : CELLULE;
            cellule(terr, (region ? a.regionNom() : "   " + a.districtNom()), f, Element.ALIGN_LEFT);
            cellule(terr, String.valueOf(a.nbEquipes()), f, Element.ALIGN_RIGHT);
            cellule(terr, a.preZdAffectees() + " / " + a.nbPreZd(), f, Element.ALIGN_RIGHT);
            cellule(terr, String.valueOf(a.preZdAvecCarte()), f, Element.ALIGN_RIGHT);
            cellule(terr, String.valueOf(a.preZdAvecDonnees()), f, Element.ALIGN_RIGHT);
            cellule(terr, String.valueOf(a.preZdValidees()), f, Element.ALIGN_RIGHT);
            cellule(terr, a.ilotsTermines() + " / " + a.nbIlots(), f, Element.ALIGN_RIGHT);
            cellule(terr, a.menagesListes() == null ? "—" : String.valueOf(a.menagesListes()), f, Element.ALIGN_RIGHT);
            cellule(terr, pourcent(a.tauxAvancement()), f, Element.ALIGN_RIGHT);
        }
        if (r.territoires().isEmpty()) cellule(terr, "Aucun territoire affecté.", CELLULE, Element.ALIGN_LEFT, 9);
        doc.add(terr);

        section(doc, "4. Équipes sans synchronisation depuis 48 h (" + r.equipesEnRetard().size() + ")");
        if (r.equipesEnRetard().isEmpty()) doc.add(new Paragraph("Toutes les équipes ont synchronisé.", TEXTE));
        else {
            PdfPTable eq = tableau(5, 1f, 2f, 1f, 1.2f, 1.4f);
            entetes(eq, "Équipe", "Chef", "District", "Avancement", "Dernière synchro");
            for (Vues.AvancementEquipe e : r.equipesEnRetard()) {
                cellule(eq, e.equipeCode(), CELLULE, Element.ALIGN_LEFT);
                cellule(eq, e.chef() == null ? "—" : e.chef(), CELLULE, Element.ALIGN_LEFT);
                cellule(eq, e.districtCode() == null ? "—" : e.districtCode(), CELLULE, Element.ALIGN_LEFT);
                cellule(eq, pourcent(e.tauxAvancement()), CELLULE, Element.ALIGN_RIGHT);
                cellule(eq, e.derniereSynchro() == null ? "jamais" : DATE_HEURE.withZone(fuseau).format(e.derniereSynchro()), CELLULE, Element.ALIGN_LEFT);
            }
            doc.add(eq);
        }

        section(doc, "5. Anomalies des contrôles automatiques");
        if (r.anomaliesParType().isEmpty()) doc.add(new Paragraph("Aucune anomalie.", TEXTE));
        else {
            PdfPTable types = tableau(2, 4f, 1f);
            entetes(types, "Type", "Nombre");
            for (Map.Entry<String, Long> e : r.anomaliesParType().entrySet()) {
                cellule(types, e.getKey(), CELLULE, Element.ALIGN_LEFT);
                cellule(types, String.valueOf(e.getValue()), CELLULE, Element.ALIGN_RIGHT);
            }
            doc.add(types);
            PdfPTable an = tableau(5, 1.6f, 1.2f, 1f, 1f, 2.6f);
            entetes(an, "Type", "Commune", "Pré-ZD", "Équipe", "Détail");
            for (Vues.Anomalie a : r.anomalies()) {
                cellule(an, a.libelle(), CELLULE, Element.ALIGN_LEFT);
                cellule(an, a.communeNom() == null ? "—" : a.communeNom(), CELLULE, Element.ALIGN_LEFT);
                cellule(an, a.preZdCode() == null ? "—" : a.preZdCode(), CELLULE, Element.ALIGN_LEFT);
                cellule(an, a.equipeCode() == null ? "—" : a.equipeCode(), CELLULE, Element.ALIGN_LEFT);
                cellule(an, a.detail() == null ? "" : a.detail(), CELLULE, Element.ALIGN_LEFT);
            }
            an.setSpacingBefore(6);
            doc.add(an);
        }

        section(doc, "6. Signalements");
        Vues.SyntheseSignalements sg = r.signalements();
        PdfPTable sig = tableau(4, 1f, 1f, 1f, 1f);
        tuile(sig, "À traiter", String.valueOf(sg.aTraiter()));
        tuile(sig, "En cours", String.valueOf(sg.enCours()));
        tuile(sig, "Résolus", String.valueOf(sg.resolus()));
        tuile(sig, "Ouverts depuis plus de 7 jours", String.valueOf(sg.plusDe7Jours()));
        doc.add(sig);
        if (!sg.parDistrict().isEmpty()) {
            PdfPTable d = tableau(3, 3f, 1f, 1.4f);
            entetes(d, "District", "Ouverts", "Ancienneté max (jours)");
            for (Vues.CompteurDistrict cd : sg.parDistrict()) {
                cellule(d, cd.districtNom() == null ? cd.districtCode() : cd.districtNom(), CELLULE, Element.ALIGN_LEFT);
                cellule(d, String.valueOf(cd.ouverts()), CELLULE, Element.ALIGN_RIGHT);
                cellule(d, String.valueOf(cd.ancienneteMax()), CELLULE, Element.ALIGN_RIGHT);
            }
            d.setSpacingBefore(6);
            doc.add(d);
        }
        doc.close();
        return sortie.toByteArray();
    }

    private static void section(Document doc, String titre) {
        Paragraph p = new Paragraph(titre, SECTION);
        p.setSpacingBefore(12);
        p.setSpacingAfter(4);
        doc.add(p);
    }

    private static PdfPTable tableau(int colonnes, float... largeurs) {
        PdfPTable t = new PdfPTable(colonnes);
        t.setWidthPercentage(100);
        t.setWidths(largeurs);
        t.setHeaderRows(0);
        return t;
    }

    private static void entetes(PdfPTable t, String... libelles) {
        for (String l : libelles) {
            PdfPCell c = new PdfPCell(new Phrase(l, ENTETE));
            c.setBackgroundColor(FOND_ENTETE);
            c.setPadding(3);
            t.addCell(c);
        }
        t.setHeaderRows(1);
    }

    private static void cellule(PdfPTable t, String texte, Font f, int alignement) { cellule(t, texte, f, alignement, 1); }

    private static void cellule(PdfPTable t, String texte, Font f, int alignement, int colspan) {
        PdfPCell c = new PdfPCell(new Phrase(texte, f));
        c.setHorizontalAlignment(alignement);
        c.setPadding(3);
        c.setColspan(colspan);
        c.setBorderColor(Color.LIGHT_GRAY);
        t.addCell(c);
    }

    private static void tuile(PdfPTable t, String libelle, String valeur) {
        Phrase p = new Phrase();
        p.add(new Chunk(valeur + "\n", new Font(Font.HELVETICA, 13, Font.BOLD)));
        p.add(new Chunk(libelle, new Font(Font.HELVETICA, 7, Font.NORMAL, Color.DARK_GRAY)));
        PdfPCell c = new PdfPCell(p);
        c.setPadding(6);
        c.setBorderColor(Color.LIGHT_GRAY);
        t.addCell(c);
    }

    private static String pourcent(double taux) { return Math.round(taux * 10) / 10.0 + " %"; }

}
