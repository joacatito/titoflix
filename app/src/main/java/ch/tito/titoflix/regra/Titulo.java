package ch.tito.titoflix.regra;

/** Filme (tipo 1) ou serie (tipo 2) do provedor; 3 e 4 sao os do Jellyfin de casa. */
public final class Titulo {
    public static final int FILME = 1, SERIE = 2, FILME_LOCAL = 3, SERIE_LOCAL = 4;

    public static boolean ehSerie(int tipo) {
        return tipo == SERIE || tipo == SERIE_LOCAL;
    }

    public static boolean ehLocal(int tipo) {
        return tipo >= FILME_LOCAL;
    }

    public int tipo;
    public long id;
    public String nome, capa, categoria, ano, genero, ext, sinopse, elenco;
    public double nota;
    public long adicionado;
    public boolean favorito;

    /** Muda quando qualquer dado mostrado na tela muda. */
    public int resumo() {
        return java.util.Objects.hash(
                nome, capa, categoria, adicionado, ano, nota, genero, sinopse, elenco, ext);
    }

    public static final class Episodio {
        public long id;
        public int temporada, numero;
        public String nome, ext, sinopse;
        public long duracao;
    }

    /** Ponto de retomada. Para filme, episodio = id do filme. */
    public static final class Retomada {
        public int tipo;
        public long item, episodio;
        public int temporada, numero;
        public String nomeEp, ext;
        public long pos, dur;
        public Titulo titulo;
    }

    /**
     * Segundos que faltam, se ja e hora de oferecer o proximo episodio; senao, 0. Sao os ultimos 40
     * s, ou o quarto final dos videos muito curtos.
     */
    public static int paraOProximo(long pos, long dur) {
        long resta = dur - pos;
        return dur <= 0 || resta <= 0 || resta > Math.min(40000, dur / 4)
                ? 0
                : (int) ((resta + 999) / 1000);
    }

    public static String tempo(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600
                ? String.format(
                        java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
