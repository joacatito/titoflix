package ch.tito.titoflix;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.*;
import android.util.*;
import java.io.IOException;
import java.util.*;

/** Filmes e series do Xtream. Grava so o que mudou, para poupar o armazenamento lento da TV. */
final class Catalogo {
    /** null = parado; senao, texto para a tela. */
    static volatile String estado; static volatile String erro; static volatile int vez;

    static void atualizar(Context ctx, Conta c, boolean forcar) {
        final Context a = ctx.getApplicationContext(); Cofre f = new Cofre(a); long idade = System.currentTimeMillis() - f.p.getLong("acervo_em", 0);
        if (estado != null || c == null || c.ehM3u() || (!forcar && idade >= 0 && idade < 86400000L)) return;
        estado = "Baixando o catálogo…"; erro = null;
        App.acervo.execute(() -> {
            try { baixar(Banco.de(a), c, Titulo.FILME); vez++; baixar(Banco.de(a), c, Titulo.SERIE); f.p.edit().putLong("acervo_em", System.currentTimeMillis()).apply(); }
            catch (Rede.Falha e) { erro = e.getMessage(); }
            catch (IOException | RuntimeException e) { erro = "Não consegui ler o catálogo do servidor."; }
            finally { estado = null; vez++; }
        });
    }

    static void baixar(Banco b, Conta c, int tipo) throws IOException {
        boolean filme = tipo == Titulo.FILME; List<Canal.Categoria> cats = new ArrayList<>();
        Listas.categorias(c, filme ? "get_vod_categories" : "get_series_categories", cats);
        SQLiteDatabase d = b.getWritableDatabase(); LongSparseArray<Integer> antes = new LongSparseArray<>(25000);
        d.beginTransactionNonExclusive();
        try {
            Set<String> antigas = new HashSet<>(); String[] t = { "" + tipo };
            try (Cursor q = d.rawQuery("SELECT id FROM categoria WHERE tipo=?", t)) { while (q.moveToNext()) antigas.add(q.getString(0)); }
            d.execSQL("DELETE FROM categoria WHERE tipo=?", t); int i = 0;
            for (Canal.Categoria k : cats) {
                d.execSQL("INSERT OR REPLACE INTO categoria VALUES(?,?,?,?)", new Object[] { tipo, k.id, k.nome, i++ });
                if (!antigas.contains(k.id) && Banco.pareceAdulto(k.nome)) d.execSQL("INSERT OR IGNORE INTO bloqueio VALUES(?,?)", new Object[] { tipo, k.id });
            }
            try (Cursor q = d.rawQuery("SELECT id,hash FROM titulo WHERE tipo=? ORDER BY id", t)) { while (q.moveToNext()) antes.append(q.getLong(0), q.getInt(1)); }
            d.setTransactionSuccessful();
        } finally { d.endTransaction(); }

        SQLiteStatement s = d.compileStatement("INSERT OR REPLACE INTO titulo(tipo,id,nome,busca,categoria,nota,adicionado,hash,capa,ano,genero,ext,sinopse,elenco) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)");
        List<Titulo> lote = new ArrayList<>(500); List<Object[]> extras = new ArrayList<>(); int n = 0; Set<String> tem = new HashSet<>(); for (Canal.Categoria k : cats) tem.add(k.id);
        try (JsonReader r = Listas.json(c, filme ? "get_vod_streams" : "get_series")) {
            if (r.peek() != JsonToken.BEGIN_ARRAY) throw new Rede.Falha("O servidor não enviou o catálogo.");
            r.beginArray();
            while (r.hasNext()) {
                Titulo t = new Titulo(); t.tipo = tipo; Set<String> outras = new LinkedHashSet<>(); r.beginObject();
                while (r.hasNext()) switch (r.nextName()) {
                    case "name": t.nome = Listas.texto(r).trim(); break;
                    case "stream_id": case "series_id": t.id = longo(Listas.texto(r)); break;
                    case "stream_icon": case "cover": t.capa = Listas.texto(r); break;
                    case "category_id": t.categoria = Listas.texto(r); break;
                    case "category_ids": if (r.peek() == JsonToken.BEGIN_ARRAY) { r.beginArray(); while (r.hasNext()) outras.add(Listas.texto(r)); r.endArray(); } else r.skipValue(); break;
                    case "added": case "last_modified": t.adicionado = longo(Listas.texto(r)); break;
                    case "year": t.ano = Listas.texto(r); break;
                    case "release_date": case "releaseDate": { String x = Listas.texto(r); if ((t.ano == null || t.ano.isEmpty()) && x.matches("\\d{4}.*")) t.ano = x.substring(0, 4); break; }
                    case "rating": try { t.nota = Double.parseDouble(Listas.texto(r)); } catch (NumberFormatException e) { } break;
                    case "genre": t.genero = Listas.texto(r); break;
                    case "plot": t.sinopse = Listas.texto(r); break;
                    case "cast": t.elenco = Listas.texto(r); break;
                    case "container_extension": t.ext = Listas.texto(r); break;
                    default: r.skipValue();
                }
                r.endObject();
                if (t.id == 0 || t.nome == null || t.nome.isEmpty()) continue;
                if (t.categoria == null || !tem.contains(t.categoria)) t.categoria = outras.isEmpty() ? "" : outras.iterator().next();
                for (String o : outras) if (!o.equals(t.categoria) && tem.contains(o)) extras.add(new Object[] { tipo, t.id, o });
                int h = Objects.hash(t.nome, t.capa, t.categoria, t.adicionado, t.ano, t.nota, t.genero, t.sinopse, t.elenco, t.ext); Integer v = antes.get(t.id);
                if (v == null || v != h) { lote.add(t); if (lote.size() >= 400) gravar(d, s, lote); }
                antes.remove(t.id);
                if (++n % 500 == 0) estado = "Baixando " + (filme ? "filmes" : "séries") + "… " + String.format(new Locale("pt", "BR"), "%,d", n);
            }
            r.endArray();
        }
        gravar(d, s, lote);
        if (n == 0) return; // resposta vazia: melhor manter o que ja existe
        d.beginTransactionNonExclusive();
        try {
            for (int i = 0; i < antes.size(); i++) d.execSQL("DELETE FROM titulo WHERE tipo=? AND id=?", new Object[] { tipo, antes.keyAt(i) }); // saiu do servidor
            d.execSQL("DELETE FROM pertence WHERE tipo=?", new Object[] { tipo }); for (Object[] e : extras) d.execSQL("INSERT OR IGNORE INTO pertence VALUES(?,?,?)", e);
            d.setTransactionSuccessful();
        } finally { d.endTransaction(); }
    }
    static long longo(String s) { try { return (long) Double.parseDouble(s); } catch (RuntimeException e) { return 0; } }
    private static void gravar(SQLiteDatabase d, SQLiteStatement s, List<Titulo> l) {
        if (l.isEmpty()) return;
        d.beginTransactionNonExclusive();
        try {
            for (Titulo t : l) {
                String[] x = { t.capa, t.ano, t.genero, t.ext, t.sinopse, t.elenco };
                s.bindLong(1, t.tipo); s.bindLong(2, t.id); s.bindString(3, t.nome); s.bindString(4, Banco.simples(t.nome)); s.bindString(5, t.categoria); s.bindDouble(6, t.nota); s.bindLong(7, t.adicionado);
                s.bindLong(8, Objects.hash(t.nome, t.capa, t.categoria, t.adicionado, t.ano, t.nota, t.genero, t.sinopse, t.elenco, t.ext));
                for (int i = 0; i < 6; i++) if (x[i] == null || x[i].isEmpty()) s.bindNull(9 + i); else s.bindString(9 + i, x[i]);
                s.executeInsert();
            }
            d.setTransactionSuccessful();
        } finally { d.endTransaction(); }
        l.clear();
    }

    static final Map<Long, Long> tmdbSerie = new java.util.concurrent.ConcurrentHashMap<>();
    /** Episodios em ordem de temporada e numero. Os servidores mandam objeto por temporada ou lista de listas. */
    static List<Titulo.Episodio> episodios(Conta c, long serie) throws IOException {
        List<Titulo.Episodio> l = new ArrayList<>();
        try (JsonReader r = Listas.json(c, "get_series_info&series_id=" + serie)) {
            if (r.peek() != JsonToken.BEGIN_OBJECT) return l;
            r.beginObject();
            while (r.hasNext()) {
                String campo = r.nextName();
                if (campo.equals("info") && r.peek() == JsonToken.BEGIN_OBJECT) { r.beginObject(); while (r.hasNext()) switch (r.nextName()) { case "tmdb": case "tmdb_id": { long x = longo(Listas.texto(r)); if (x > 0) tmdbSerie.put(serie, x); break; } default: r.skipValue(); } r.endObject(); continue; }
                if (!campo.equals("episodes")) { r.skipValue(); continue; }
                if (r.peek() == JsonToken.BEGIN_OBJECT) { r.beginObject(); while (r.hasNext()) { int t = (int) longo(r.nextName()); temporada(r, t, l); } r.endObject(); }
                else if (r.peek() == JsonToken.BEGIN_ARRAY) { r.beginArray(); int t = 1; while (r.hasNext()) temporada(r, t++, l); r.endArray(); }
                else r.skipValue();
            }
            r.endObject();
        } catch (Rede.Falha e) { throw e; } catch (RuntimeException | android.util.MalformedJsonException e) { throw new Rede.Falha("Não entendi a lista de episódios do servidor."); }
        l.sort((a, b) -> a.temporada != b.temporada ? Integer.compare(a.temporada, b.temporada) : Integer.compare(a.numero, b.numero));
        return l;
    }
    private static void temporada(JsonReader r, int temp, List<Titulo.Episodio> l) throws IOException {
        if (r.peek() != JsonToken.BEGIN_ARRAY) { r.skipValue(); return; }
        r.beginArray(); int n = 0;
        while (r.hasNext()) {
            Titulo.Episodio e = new Titulo.Episodio(); e.temporada = temp; e.numero = ++n; r.beginObject();
            while (r.hasNext()) switch (r.nextName()) {
                case "id": e.id = longo(Listas.texto(r)); break;
                case "episode_num": { int x = (int) longo(Listas.texto(r)); if (x > 0) e.numero = x; break; }
                case "season": { int x = (int) longo(Listas.texto(r)); if (x > 0) e.temporada = x; break; }
                case "title": e.nome = Listas.texto(r); break;
                case "container_extension": e.ext = Listas.texto(r); break;
                case "info": if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); break; }
                    r.beginObject(); while (r.hasNext()) switch (r.nextName()) { case "duration_secs": e.duracao = longo(Listas.texto(r)) * 1000; break; case "plot": e.sinopse = Listas.texto(r); break; default: r.skipValue(); } r.endObject(); break;
                default: r.skipValue();
            }
            r.endObject(); n = e.numero;
            if (e.id > 0) { e.nome = limpo(e.nome, e.numero); l.add(e); }
        }
        r.endArray();
    }
    /** "Nome da Serie - S01E05 - O Retorno" vira "O Retorno". */
    static String limpo(String nome, int numero) {
        String s = nome == null ? "" : nome.replaceFirst("(?i)^.*?S\\d{1,2}\\s*E\\d{1,4}\\s*[-–:|]?\\s*", "").trim();
        return s.isEmpty() || s.matches("(?i)(epis[oó]dio|episode)\\s*\\d+") ? "Episódio " + numero : s;
    }
    static final class Ficha { long duracao, tmdb; String sinopse, elenco, genero, direcao; }
    static Ficha filme(Conta c, long id) throws IOException {
        Ficha f = new Ficha();
        try (JsonReader r = Listas.json(c, "get_vod_info&vod_id=" + id)) {
            if (r.peek() != JsonToken.BEGIN_OBJECT) return f;
            r.beginObject();
            while (r.hasNext()) {
                if (!r.nextName().equals("info") || r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); continue; }
                r.beginObject(); while (r.hasNext()) switch (r.nextName()) { case "duration_secs": f.duracao = longo(Listas.texto(r)) * 1000; break; case "tmdb_id": case "tmdb": f.tmdb = Math.max(f.tmdb, longo(Listas.texto(r))); break; case "plot": f.sinopse = Listas.texto(r); break; case "cast": f.elenco = Listas.texto(r); break; case "genre": f.genero = Listas.texto(r); break; case "director": f.direcao = Listas.texto(r); break; default: r.skipValue(); } r.endObject();
            }
        } catch (RuntimeException e) { }
        return f;
    }
}
