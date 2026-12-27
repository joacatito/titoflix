package ch.tito.titoflix;
/** Filme (tipo 1) ou serie (tipo 2) do provedor; 3 e 4 sao os do Jellyfin de casa. */
final class Titulo {
    static final int FILME = 1, SERIE = 2, FILME_LOCAL = 3, SERIE_LOCAL = 4;
    static boolean ehSerie(int tipo) { return tipo == SERIE || tipo == SERIE_LOCAL; }
    static boolean ehLocal(int tipo) { return tipo >= FILME_LOCAL; }
    int tipo; long id; String nome, capa, categoria, ano, genero, ext, sinopse, elenco; double nota; long adicionado; boolean favorito;
    static final class Episodio { long id; int temporada, numero; String nome, ext, sinopse; long duracao; }
    /** Ponto de retomada. Para filme, episodio = id do filme. */
    static final class Retomada { int tipo; long item, episodio; int temporada, numero; String nomeEp, ext; long pos, dur; Titulo titulo; }
    static String tempo(long ms) { long s = Math.max(0, ms) / 1000; return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60); }
}
