package ch.tito.titoflix.regra;

public final class Canal {
    public String id, nome, icone, epg, categoria, url;
    public int num;
    public boolean favorito, oculto;

    public static final class Programa {
        public long inicio, fim;
        public String titulo, descricao;
    }

    public static final class Categoria {
        public String id, nome;
        public boolean bloqueada;
        public int total;
    }

    /** Programa vindo do guia extra, ainda com o codigo do canal. */
    public static final class ItemGuia {
        public String epg, titulo, desc;
        public long inicio, fim;
    }
}
