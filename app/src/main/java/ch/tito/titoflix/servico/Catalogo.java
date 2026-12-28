package ch.tito.titoflix.servico;

import android.content.Context;
import android.util.*;

import ch.tito.titoflix.App;
import ch.tito.titoflix.dados.Banco;
import ch.tito.titoflix.dados.Cofre;
import ch.tito.titoflix.dados.Conta;
import ch.tito.titoflix.regra.Canal;
import ch.tito.titoflix.regra.Titulo;

import java.io.IOException;
import java.util.*;

/** Filmes e series do Xtream. Grava so o que mudou, para poupar o armazenamento lento da TV. */
public final class Catalogo {
    /** null = parado; senao, texto para a tela. */
    public static volatile String estado;

    public static volatile String erro;
    public static volatile int vez;

    public static void atualizar(Context ctx, Conta c, boolean forcar) {
        final Context a = ctx.getApplicationContext();
        Cofre f = new Cofre(a);
        long idade = System.currentTimeMillis() - f.p.getLong("acervo_em", 0);
        if (estado != null
                || c == null
                || c.ehM3u()
                || (!forcar && idade >= 0 && idade < 86400000L)) return;
        estado = "Baixando o catálogo…";
        erro = null;
        App.acervo.execute(() -> {
            try {
                baixar(Banco.de(a), c, Titulo.FILME);
                vez++;
                baixar(Banco.de(a), c, Titulo.SERIE);
                f.p.edit().putLong("acervo_em", System.currentTimeMillis()).apply();
            } catch (Rede.Falha e) {
                erro = e.getMessage();
            } catch (IOException | RuntimeException e) {
                erro = "Não consegui ler o catálogo do servidor.";
            } finally {
                estado = null;
                vez++;
            }
        });
    }

    static void baixar(Banco b, Conta c, int tipo) throws IOException {
        boolean filme = tipo == Titulo.FILME;
        List<Canal.Categoria> cats = new ArrayList<>();
        Listas.categorias(c, filme ? "get_vod_categories" : "get_series_categories", cats);
        Banco.GravadorCatalogo g = b.new GravadorCatalogo(tipo, cats);
        List<Object[]> extras = new ArrayList<>();
        int n = 0;
        Set<String> tem = new HashSet<>();
        for (Canal.Categoria k : cats) tem.add(k.id);
        try (JsonReader r = Listas.json(c, filme ? "get_vod_streams" : "get_series")) {
            if (r.peek() != JsonToken.BEGIN_ARRAY)
                throw new Rede.Falha("O servidor não enviou o catálogo.");
            r.beginArray();
            while (r.hasNext()) {
                Set<String> outras = new LinkedHashSet<>();
                Titulo t = titulo(r, tipo, outras);
                if (t.id == 0 || t.nome == null || t.nome.isEmpty()) continue;
                if (t.categoria == null || !tem.contains(t.categoria))
                    t.categoria = outras.isEmpty() ? "" : outras.iterator().next();
                for (String o : outras)
                    if (!o.equals(t.categoria) && tem.contains(o))
                        extras.add(new Object[] {tipo, t.id, o});
                g.por(t);
                if (++n % 500 == 0)
                    estado =
                            "Baixando "
                                    + (filme ? "filmes" : "séries")
                                    + "… "
                                    + String.format(new Locale("pt", "BR"), "%,d", n);
            }
            r.endArray();
        }
        g.gravar();
        if (n == 0) return; // resposta vazia: melhor manter o que ja existe
        g.terminar(extras);
    }

    /** Le um item da lista. Em outras ficam as categorias extras. */
    private static Titulo titulo(JsonReader r, int tipo, Set<String> outras) throws IOException {
        Titulo t = new Titulo();
        t.tipo = tipo;
        r.beginObject();
        while (r.hasNext())
            switch (r.nextName()) {
                case "name":
                    t.nome = Listas.texto(r).trim();
                    break;
                case "stream_id":
                case "series_id":
                    t.id = longo(Listas.texto(r));
                    break;
                case "stream_icon":
                case "cover":
                    t.capa = Listas.texto(r);
                    break;
                case "category_id":
                    t.categoria = Listas.texto(r);
                    break;
                case "category_ids":
                    if (r.peek() == JsonToken.BEGIN_ARRAY) {
                        r.beginArray();
                        while (r.hasNext()) outras.add(Listas.texto(r));
                        r.endArray();
                    } else r.skipValue();
                    break;
                case "added":
                case "last_modified":
                    t.adicionado = longo(Listas.texto(r));
                    break;
                case "year":
                    t.ano = Listas.texto(r);
                    break;
                case "release_date":
                case "releaseDate":
                    {
                        String x = Listas.texto(r);
                        if ((t.ano == null || t.ano.isEmpty()) && x.matches("\\d{4}.*"))
                            t.ano = x.substring(0, 4);
                        break;
                    }
                case "rating":
                    try {
                        t.nota = Double.parseDouble(Listas.texto(r));
                    } catch (NumberFormatException e) { // nota ilegivel: fica sem nota
                    }
                    break;
                case "genre":
                    t.genero = Listas.texto(r);
                    break;
                case "plot":
                    t.sinopse = Listas.texto(r);
                    break;
                case "cast":
                    t.elenco = Listas.texto(r);
                    break;
                case "container_extension":
                    t.ext = Listas.texto(r);
                    break;
                default:
                    r.skipValue();
            }
        r.endObject();
        return t;
    }

    static long longo(String s) {
        try {
            return (long) Double.parseDouble(s);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    public static final Map<Long, Long> tmdbSerie = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Episodios em ordem de temporada e numero. Os servidores mandam objeto por temporada ou lista
     * de listas.
     */
    public static List<Titulo.Episodio> episodios(Conta c, long serie) throws IOException {
        List<Titulo.Episodio> l = new ArrayList<>();
        try (JsonReader r = Listas.json(c, "get_series_info&series_id=" + serie)) {
            if (r.peek() != JsonToken.BEGIN_OBJECT) return l;
            r.beginObject();
            while (r.hasNext()) {
                String campo = r.nextName();
                if (campo.equals("info") && r.peek() == JsonToken.BEGIN_OBJECT) {
                    r.beginObject();
                    while (r.hasNext())
                        switch (r.nextName()) {
                            case "tmdb":
                            case "tmdb_id":
                                {
                                    long x = longo(Listas.texto(r));
                                    if (x > 0) tmdbSerie.put(serie, x);
                                    break;
                                }
                            default:
                                r.skipValue();
                        }
                    r.endObject();
                    continue;
                }
                if (!campo.equals("episodes")) {
                    r.skipValue();
                    continue;
                }
                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                    r.beginObject();
                    while (r.hasNext()) {
                        int t = (int) longo(r.nextName());
                        temporada(r, t, l);
                    }
                    r.endObject();
                } else if (r.peek() == JsonToken.BEGIN_ARRAY) {
                    r.beginArray();
                    int t = 1;
                    while (r.hasNext()) temporada(r, t++, l);
                    r.endArray();
                } else r.skipValue();
            }
            r.endObject();
        } catch (Rede.Falha e) {
            throw e;
        } catch (RuntimeException | android.util.MalformedJsonException e) {
            throw new Rede.Falha("Não entendi a lista de episódios do servidor.");
        }
        l.sort((a, b) ->
                a.temporada != b.temporada
                        ? Integer.compare(a.temporada, b.temporada)
                        : Integer.compare(a.numero, b.numero));
        return l;
    }

    private static void temporada(JsonReader r, int temp, List<Titulo.Episodio> l)
            throws IOException {
        if (r.peek() != JsonToken.BEGIN_ARRAY) {
            r.skipValue();
            return;
        }
        r.beginArray();
        int n = 0;
        while (r.hasNext()) {
            Titulo.Episodio e = new Titulo.Episodio();
            e.temporada = temp;
            e.numero = ++n;
            r.beginObject();
            while (r.hasNext())
                switch (r.nextName()) {
                    case "id":
                        e.id = longo(Listas.texto(r));
                        break;
                    case "episode_num":
                        {
                            int x = (int) longo(Listas.texto(r));
                            if (x > 0) e.numero = x;
                            break;
                        }
                    case "season":
                        {
                            int x = (int) longo(Listas.texto(r));
                            if (x > 0) e.temporada = x;
                            break;
                        }
                    case "title":
                        e.nome = Listas.texto(r);
                        break;
                    case "container_extension":
                        e.ext = Listas.texto(r);
                        break;
                    case "info":
                        if (r.peek() != JsonToken.BEGIN_OBJECT) {
                            r.skipValue();
                            break;
                        }
                        r.beginObject();
                        while (r.hasNext())
                            switch (r.nextName()) {
                                case "duration_secs":
                                    e.duracao = longo(Listas.texto(r)) * 1000;
                                    break;
                                case "plot":
                                    e.sinopse = Listas.texto(r);
                                    break;
                                default:
                                    r.skipValue();
                            }
                        r.endObject();
                        break;
                    default:
                        r.skipValue();
                }
            r.endObject();
            n = e.numero;
            if (e.id > 0) {
                e.nome = limpo(e.nome, e.numero);
                l.add(e);
            }
        }
        r.endArray();
    }

    /** "Nome da Serie - S01E05 - O Retorno" vira "O Retorno". */
    static String limpo(String nome, int numero) {
        String s =
                nome == null
                        ? ""
                        : nome.replaceFirst("(?i)^.*?S\\d{1,2}\\s*E\\d{1,4}\\s*[-–:|]?\\s*", "")
                                .trim();
        return s.isEmpty() || s.matches("(?i)(epis[oó]dio|episode)\\s*\\d+")
                ? "Episódio " + numero
                : s;
    }

    public static final class Ficha {
        public long duracao, tmdb;
        public String sinopse, elenco, genero, direcao;
    }

    public static Ficha filme(Conta c, long id) throws IOException {
        Ficha f = new Ficha();
        try (JsonReader r = Listas.json(c, "get_vod_info&vod_id=" + id)) {
            if (r.peek() != JsonToken.BEGIN_OBJECT) return f;
            r.beginObject();
            while (r.hasNext()) {
                if (!r.nextName().equals("info") || r.peek() != JsonToken.BEGIN_OBJECT) {
                    r.skipValue();
                    continue;
                }
                r.beginObject();
                while (r.hasNext())
                    switch (r.nextName()) {
                        case "duration_secs":
                            f.duracao = longo(Listas.texto(r)) * 1000;
                            break;
                        case "tmdb_id":
                        case "tmdb":
                            f.tmdb = Math.max(f.tmdb, longo(Listas.texto(r)));
                            break;
                        case "plot":
                            f.sinopse = Listas.texto(r);
                            break;
                        case "cast":
                            f.elenco = Listas.texto(r);
                            break;
                        case "genre":
                            f.genero = Listas.texto(r);
                            break;
                        case "director":
                            f.direcao = Listas.texto(r);
                            break;
                        default:
                            r.skipValue();
                    }
                r.endObject();
            }
        } catch (RuntimeException e) { // ficha e complemento: mostra o que ja leu
        }
        return f;
    }
}
