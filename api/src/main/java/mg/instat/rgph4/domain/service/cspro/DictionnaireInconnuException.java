package mg.instat.rgph4.domain.service.cspro;

/** CSWeb ne connaît pas le dictionnaire visé : la plateforme peut le déclarer à partir de sa copie embarquée puis réessayer. */
public class DictionnaireInconnuException extends IllegalStateException {
    private final String dictionnaire;
    public DictionnaireInconnuException(String dictionnaire) {
        super("CSWeb ne connaît pas le dictionnaire " + dictionnaire);
        this.dictionnaire = dictionnaire;
    }
    public String dictionnaire() { return dictionnaire; }
}
