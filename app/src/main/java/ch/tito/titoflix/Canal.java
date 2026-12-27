package ch.tito.titoflix;
final class Canal { String id, nome, icone, epg, categoria, url; int num; boolean favorito, oculto;
    static final class Programa { long inicio, fim; String titulo, descricao; }
    static final class Categoria { String id, nome; boolean bloqueada; int total; } }
