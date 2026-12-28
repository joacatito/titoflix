package ch.tito.titoflix.dados;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.*;
import android.util.LongSparseArray;

import ch.tito.titoflix.regra.Canal;
import ch.tito.titoflix.regra.Fuso;
import ch.tito.titoflix.regra.Nome;
import ch.tito.titoflix.regra.Titulo;

import java.util.*;

public final class Banco extends SQLiteOpenHelper {
    public static final String FAVORITOS = "*fav", TODOS = "*todos";
    private static Banco unico;

    public static synchronized Banco de(Context c) {
        if (unico == null) unico = new Banco(c.getApplicationContext());
        return unico;
    }

    static synchronized void esquecer() {
        if (unico != null) unico.close();
        unico = null;
    }

    private Banco(Context c) {
        super(c, "titoflix.db", null, 6);
        setWriteAheadLoggingEnabled(true);
    }

    // tipo: 0 = ao vivo (1 e 2 ficam para filmes e series)
    @Override
    public void onCreate(SQLiteDatabase d) {
        d.execSQL(
                "CREATE TABLE categoria(tipo INT, id TEXT, nome TEXT, ordem INT, PRIMARY"
                        + " KEY(tipo,id))");
        d.execSQL(
                "CREATE TABLE canal(id TEXT PRIMARY KEY, num INT, nome TEXT, busca TEXT, icone"
                        + " TEXT, epg TEXT, categoria TEXT, url TEXT, ordem INT)");
        d.execSQL("CREATE INDEX canal_cat ON canal(categoria, ordem)");
        d.execSQL("CREATE TABLE favorito(tipo INT, id TEXT, quando INT, PRIMARY KEY(tipo,id))");
        d.execSQL("CREATE TABLE bloqueio(tipo INT, id TEXT, PRIMARY KEY(tipo,id))");
        d.execSQL(
                "CREATE TABLE programa(epg TEXT, inicio INT, fim INT, titulo TEXT, descricao"
                        + " TEXT)");
        d.execSQL("CREATE INDEX programa_i ON programa(epg, inicio)");
        onUpgrade(d, 1, 6);
    }

    @Override
    public void onUpgrade(SQLiteDatabase d, int a, int b) {
        if (a < 2) d.execSQL("CREATE TABLE ajuste(epg TEXT PRIMARY KEY, ms INT)");
        if (a < 4) {
            d.execSQL(
                    "CREATE TABLE extra(id TEXT"
                            + " PRIMARY KEY, epg TEXT,"
                            + " oculto"
                            + " INT,"
                            + " pendente"
                            + " INT)"); // guia extra, ou guia oculto pelo usuario
            d.execSQL(
                    "CREATE TABLE legenda(tipo INT, id INT, nome TEXT, atraso INT, texto TEXT,"
                            + " PRIMARY KEY(tipo,id))");
        }
        if (a < 6)
            d.execSQL(
                    "CREATE TABLE local(id INTEGER PRIMARY KEY, guid TEXT, tmdb INT)"); // itens do
        // Jellyfin
        if (a == 4) {
            d.execSQL("DELETE FROM programa WHERE epg LIKE 'pi:%'");
            d.execSQL("UPDATE extra SET epg='', pendente=0");
        } // a 0.4 usava um servico no Raspberry Pi
        if (a < 3) {
            d.execSQL(
                    "CREATE TABLE titulo(tipo INT, id INT, nome TEXT, busca TEXT, categoria TEXT,"
                        + " nota REAL, adicionado INT, hash INT, capa TEXT, ano TEXT, genero TEXT,"
                        + " ext TEXT, sinopse TEXT, elenco TEXT, PRIMARY KEY(tipo,id))");
            d.execSQL("CREATE INDEX titulo_novo ON titulo(tipo, adicionado, categoria, id)");
            d.execSQL("CREATE INDEX titulo_cat ON titulo(tipo, categoria, adicionado, id)");
            d.execSQL("CREATE INDEX titulo_nome ON titulo(tipo, busca, categoria, id)");
            d.execSQL(
                    "CREATE TABLE pertence(tipo INT, id INT, categoria TEXT, PRIMARY"
                            + " KEY(tipo,id,categoria))");
            d.execSQL(
                    "CREATE TABLE visto(tipo INT, id INT, item INT, pos INT, dur INT, quando INT,"
                            + " PRIMARY KEY(tipo,id))");
            d.execSQL("CREATE INDEX visto_item ON visto(tipo, item)");
            d.execSQL(
                    "CREATE TABLE continuar(tipo INT, item INT, episodio INT, temporada INT, numero"
                            + " INT, nome TEXT, ext TEXT, quando INT, PRIMARY KEY(tipo,item))");
        }
    }

    // ajuste manual do guia: geral ("*") + por canal, aplicado na leitura, sem baixar de novo
    private Map<String, Long> ajustes;

    public synchronized long ajuste(String epg) {
        if (ajustes == null) {
            ajustes = new HashMap<>();
            try (Cursor c = getReadableDatabase().rawQuery("SELECT epg,ms FROM ajuste", null)) {
                while (c.moveToNext()) ajustes.put(c.getString(0), c.getLong(1));
            }
        }
        Long v = ajustes.get(epg);
        return v == null ? 0 : v;
    }

    public synchronized void ajustar(String epg, long ms) {
        getWritableDatabase()
                .execSQL("INSERT OR REPLACE INTO ajuste VALUES(?,?)", new Object[] {epg, ms});
        ajustes = null;
    }

    /** Canais com guia agora, para conferir o fuso: id do canal -> epg. */
    public Map<String, String> amostra(int n, long agora) {
        Map<String, String> m = new LinkedHashMap<>();
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT MIN(id),epg FROM canal WHERE epg IN (SELECT epg FROM"
                                    + " programa WHERE inicio BETWEEN ? AND ? GROUP BY epg HAVING"
                                    + " COUNT(DISTINCT titulo)>=6) GROUP BY epg ORDER BY MIN(ordem)"
                                    + " LIMIT "
                                        + n,
                                new String[] {
                                    "" + (agora - Fuso.MAXIMO), "" + (agora + Fuso.MAXIMO)
                                })) {
            while (c.moveToNext()) m.put(c.getString(0), c.getString(1));
        }
        return m;
    }

    public List<Fuso.Item> itens(String epg) {
        List<Fuso.Item> l = new ArrayList<>();
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT titulo,inicio FROM programa WHERE epg=?",
                                new String[] {epg})) {
            while (c.moveToNext()) l.add(new Fuso.Item(c.getString(0), c.getLong(1)));
        }
        return l;
    }

    public void deslocarGuia(long ms) {
        getWritableDatabase()
                .execSQL(
                        "UPDATE programa SET inicio=inicio+?, fim=fim+? WHERE epg NOT LIKE"
                                + " 'extra:%'",
                        new Object[] {ms, ms});
    }

    public void limparGuiaVelho(long agora) {
        getWritableDatabase()
                .execSQL("DELETE FROM programa WHERE fim<?", new Object[] {agora - Fuso.MAXIMO});
    }

    static boolean pareceAdulto(String nome) {
        return java.util.regex.Pattern.compile(
                        "adult|xxx|\\+ ?18|18 ?\\+|porn|erotic|\\bsex|\\bhot\\b")
                .matcher(Nome.simples(nome))
                .find();
    }

    /** Troca as listas de uma vez: se algo falhar no meio, ficam as antigas. */
    public void trocarCanais(List<Canal.Categoria> cats, List<Canal> canais) {
        SQLiteDatabase d = getWritableDatabase();
        d.beginTransactionNonExclusive();
        try {
            Set<String> antigas = new HashSet<>();
            try (Cursor c = d.rawQuery("SELECT id FROM categoria WHERE tipo=0", null)) {
                while (c.moveToNext()) antigas.add(c.getString(0));
            }
            d.execSQL("DELETE FROM categoria WHERE tipo=0");
            d.execSQL("DELETE FROM canal");
            int i = 0;
            for (Canal.Categoria k : cats) {
                d.execSQL(
                        "INSERT OR REPLACE INTO categoria VALUES(0,?,?,?)",
                        new Object[] {k.id, k.nome, i++});
                // categoria nova com nome de conteudo adulto ja nasce bloqueada
                if (!antigas.contains(k.id) && pareceAdulto(k.nome))
                    d.execSQL("INSERT OR IGNORE INTO bloqueio VALUES(0,?)", new Object[] {k.id});
            }
            SQLiteStatement s =
                    d.compileStatement("INSERT OR REPLACE INTO canal VALUES(?,?,?,?,?,?,?,?,?)");
            i = 0;
            for (Canal c : canais) {
                String[] v = {
                    c.id, null, c.nome, Nome.simples(c.nome), c.icone, c.epg, c.categoria, c.url
                };
                for (int n = 0; n < v.length; n++)
                    if (v[n] == null) s.bindNull(n + 1);
                    else s.bindString(n + 1, v[n]);
                s.bindLong(2, c.num);
                s.bindLong(9, i++);
                s.executeInsert();
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    public List<Canal.Categoria> categorias() {
        List<Canal.Categoria> l = new ArrayList<>();
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT k.id,k.nome,EXISTS(SELECT 1 FROM bloqueio b WHERE b.tipo=0"
                                    + " AND b.id=k.id),(SELECT COUNT(*) FROM canal n WHERE"
                                    + " n.categoria=k.id) t FROM categoria k WHERE k.tipo=0 AND t>0"
                                    + " ORDER BY k.ordem",
                                null)) {
            while (c.moveToNext()) {
                Canal.Categoria k = new Canal.Categoria();
                k.id = c.getString(0);
                k.nome = c.getString(1);
                k.bloqueada = c.getInt(2) == 1;
                k.total = c.getInt(3);
                l.add(k);
            }
        }
        return l;
    }

    public void bloquear(String id, boolean sim) {
        getWritableDatabase()
                .execSQL(
                        sim
                                ? "INSERT OR IGNORE INTO bloqueio VALUES(0,?)"
                                : "DELETE FROM bloqueio WHERE tipo=0 AND id=?",
                        new Object[] {id});
    }

    public boolean bloqueada(String categoria) {
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT 1 FROM bloqueio WHERE tipo=0 AND id=?",
                                new String[] {categoria == null ? "" : categoria})) {
            return c.moveToFirst();
        }
    }

    /**
     * categoria: id, FAVORITOS ou TODOS. busca pode ser null. liberado = PIN ja digitado nesta
     * sessao.
     */
    public List<Canal> canais(String categoria, String busca, boolean liberado) {
        StringBuilder q =
                new StringBuilder(
                        "SELECT c.id,c.num,c.nome,c.icone,CASE WHEN x.oculto=1 THEN '' WHEN"
                            + " x.epg<>'' THEN x.epg ELSE c.epg END,c.categoria,c.url,f.id IS NOT"
                            + " NULL,IFNULL(x.oculto,0) FROM canal c LEFT JOIN favorito f ON"
                            + " f.tipo=0 AND f.id=c.id LEFT JOIN extra x ON x.id=c.id WHERE 1");
        List<String> a = new ArrayList<>();
        if (FAVORITOS.equals(categoria)) q.append(" AND f.id IS NOT NULL");
        else if (!TODOS.equals(categoria)) {
            q.append(" AND c.categoria=?");
            a.add(categoria);
        }
        if (busca != null)
            for (String p : Nome.simples(busca).trim().split("\\s+")) {
                q.append(" AND instr(c.busca,?)>0");
                a.add(p);
            }
        if (!liberado) q.append(" AND c.categoria NOT IN (SELECT id FROM bloqueio WHERE tipo=0)");
        q.append(FAVORITOS.equals(categoria) ? " ORDER BY f.quando" : " ORDER BY c.ordem");
        List<Canal> l = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(q.toString(), a.toArray(new String[0]))) {
            while (c.moveToNext()) {
                Canal n = new Canal();
                n.id = c.getString(0);
                n.num = c.getInt(1);
                n.nome = c.getString(2);
                n.icone = c.getString(3);
                n.epg = c.getString(4);
                n.categoria = c.getString(5);
                n.url = c.getString(6);
                n.favorito = c.getInt(7) == 1;
                n.oculto = c.getInt(8) == 1;
                l.add(n);
            }
        }
        return l;
    }

    public void favoritar(String id, boolean sim) {
        if (sim)
            getWritableDatabase()
                    .execSQL(
                            "INSERT OR IGNORE INTO favorito VALUES(0,?,?)",
                            new Object[] {id, System.currentTimeMillis()});
        else
            getWritableDatabase()
                    .execSQL("DELETE FROM favorito WHERE tipo=0 AND id=?", new Object[] {id});
    }

    /**
     * Nova ordem dos favoritos mostrados. Reaproveita os lugares deles, para nao mexer nos que
     * estao escondidos pelo PIN.
     */
    public void ordenarFavoritos(List<String> ids) {
        SQLiteDatabase d = getWritableDatabase();
        d.beginTransactionNonExclusive();
        try {
            List<Long> q = new ArrayList<>();
            for (String i : ids)
                try (Cursor c =
                        d.rawQuery(
                                "SELECT quando FROM favorito WHERE tipo=0 AND id=?",
                                new String[] {i})) {
                    if (c.moveToFirst()) q.add(c.getLong(0));
                }
            if (q.size() != ids.size()) return;
            Collections.sort(q);
            long antes = Long.MIN_VALUE;
            for (int i = 0; i < ids.size(); i++) {
                long v = Math.max(q.get(i), antes + 1);
                antes = v;
                d.execSQL(
                        "UPDATE favorito SET quando=? WHERE tipo=0 AND id=?",
                        new Object[] {v, ids.get(i)});
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    public Set<String> idsDoGuia() {
        Set<String> s = new HashSet<>();
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery("SELECT DISTINCT epg FROM canal WHERE epg<>''", null)) {
            while (c.moveToNext()) s.add(c.getString(0));
        }
        return s;
    }

    /** Programas que terminam depois de "agora", em ordem. O primeiro pode ser o atual. */
    public List<Canal.Programa> programas(String epg, long agora, int quantos) {
        List<Canal.Programa> l = new ArrayList<>();
        if (epg == null || epg.isEmpty()) return l;
        final long aj = (epg.startsWith("extra:") ? 0 : ajuste("*")) + ajuste(epg);
        agora -= aj;
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT inicio,fim,titulo,descricao FROM programa WHERE epg=? AND"
                                        + " fim>? AND inicio>? ORDER BY inicio LIMIT "
                                        + quantos,
                                new String[] {epg, "" + agora, "" + (agora - 86400000L)})) {
            while (c.moveToNext()) {
                Canal.Programa p = new Canal.Programa();
                p.inicio = c.getLong(0) + aj;
                p.fim = c.getLong(1) + aj;
                p.titulo = c.getString(2);
                p.descricao = c.getString(3);
                l.add(p);
            }
        }
        return l;
    }

    // ================= filmes e series =================
    public static final String CONTINUAR = "*continuar";
    static final String[] ORDENS = {"adicionado DESC, id DESC", "busca", "nota DESC, busca"};

    public List<Canal.Categoria> categorias(int tipo) {
        List<Canal.Categoria> l = new ArrayList<>();
        String t = "" + tipo;
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                Titulo.ehLocal(tipo)
                                        ? "SELECT k.id,k.nome,EXISTS(SELECT 1 FROM bloqueio b WHERE"
                                                + " b.tipo=3 AND b.id=k.id),(SELECT COUNT(*) FROM"
                                                + " titulo n WHERE n.tipo IN (3,4) AND"
                                                + " n.categoria=k.id) t FROM categoria k WHERE"
                                                + " k.tipo=? ORDER BY k.ordem"
                                        : "SELECT k.id,k.nome,EXISTS(SELECT 1 FROM bloqueio b WHERE"
                                              + " b.tipo=k.tipo AND b.id=k.id),(SELECT COUNT(*)"
                                              + " FROM titulo n WHERE n.tipo=k.tipo AND"
                                              + " n.categoria=k.id)+(SELECT COUNT(*) FROM pertence"
                                              + " p WHERE p.tipo=k.tipo AND p.categoria=k.id) t"
                                              + " FROM categoria k WHERE k.tipo=? AND t>0 ORDER BY"
                                              + " k.ordem",
                                new String[] {t})) {
            while (c.moveToNext()) {
                Canal.Categoria k = new Canal.Categoria();
                k.id = c.getString(0);
                k.nome = c.getString(1);
                k.bloqueada = c.getInt(2) == 1;
                k.total = c.getInt(3);
                l.add(k);
            }
        }
        return l;
    }

    public void bloquear(int tipo, String id, boolean sim) {
        if (tipo == Titulo.FILME_LOCAL) bloquear(Titulo.SERIE_LOCAL, id, sim);
        getWritableDatabase()
                .execSQL(
                        sim
                                ? "INSERT OR IGNORE INTO bloqueio VALUES(?,?)"
                                : "DELETE FROM bloqueio WHERE tipo=? AND id=?",
                        new Object[] {tipo, id});
    }

    public boolean bloqueada(int tipo, String categoria) {
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT 1 FROM bloqueio WHERE tipo=? AND id=?",
                                new String[] {"" + tipo, categoria})) {
            return c.moveToFirst();
        }
    }

    public long contar(String tabela, String onde) {
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery("SELECT COUNT(*) FROM " + tabela + " WHERE " + onde, null)) {
            c.moveToFirst();
            return c.getLong(0);
        }
    }

    private static String permitido(boolean liberado) {
        return liberado
                ? ""
                : " AND t.categoria NOT IN (SELECT id FROM bloqueio WHERE tipo=t.tipo) AND NOT"
                        + " EXISTS (SELECT 1 FROM pertence p JOIN bloqueio b ON b.tipo=p.tipo AND"
                        + " b.id=p.categoria WHERE p.tipo=t.tipo AND p.id=t.id)";
    }

    /** So os ids: com 20 mil titulos, o resto e lido quando a capa aparece na tela. */
    public long[] ids(int tipo, String categoria, String busca, boolean liberado, int ordem) {
        List<String> a = new ArrayList<>();
        StringBuilder q = new StringBuilder("SELECT t.id FROM titulo t");
        String fim = ORDENS[ordem];
        if (FAVORITOS.equals(categoria)) {
            q.append(" JOIN favorito f ON f.tipo=t.tipo AND CAST(f.id AS INTEGER)=t.id");
            fim = "f.quando DESC";
        } else if (CONTINUAR.equals(categoria)) {
            q.append(" JOIN continuar f ON f.tipo=t.tipo AND f.item=t.id");
            fim = "f.quando DESC";
        }
        q.append(" WHERE t.tipo").append(Titulo.ehLocal(tipo) ? " IN (3,4)" : "=" + tipo);
        if (!categoria.startsWith("*")) {
            q.append(" AND (t.categoria=? OR t.id IN (SELECT id FROM pertence WHERE tipo=")
                    .append(tipo)
                    .append(" AND categoria=?))");
            a.add(categoria);
            a.add(categoria);
        }
        if (busca != null)
            for (String p : Nome.simples(busca).trim().split("\\s+")) {
                q.append(" AND instr(t.busca,?)>0");
                a.add(p);
            }
        q.append(permitido(liberado)).append(" ORDER BY ").append(fim);
        try (Cursor c = getReadableDatabase().rawQuery(q.toString(), a.toArray(new String[0]))) {
            long[] r = new long[c.getCount()];
            for (int i = 0; c.moveToNext(); i++) r[i] = c.getLong(0);
            return r;
        }
    }

    public Titulo titulo(int tipo, long id) {
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT"
                                    + " nome,capa,categoria,ano,nota,genero,ext,adicionado,sinopse,elenco,EXISTS(SELECT"
                                    + " 1 FROM favorito f WHERE f.tipo=t.tipo AND f.id=CAST(t.id AS"
                                    + " TEXT)) FROM titulo t WHERE tipo=? AND id=?",
                                new String[] {"" + tipo, "" + id})) {
            if (!c.moveToFirst()) return null;
            Titulo t = new Titulo();
            t.tipo = tipo;
            t.id = id;
            t.nome = c.getString(0);
            t.capa = c.getString(1);
            t.categoria = c.getString(2);
            t.ano = c.getString(3);
            t.nota = c.getDouble(4);
            t.genero = c.getString(5);
            t.ext = c.getString(6);
            t.adicionado = c.getLong(7);
            t.sinopse = c.getString(8);
            t.elenco = c.getString(9);
            t.favorito = c.getInt(10) == 1;
            return t;
        }
    }

    /** Categoria principal ou extra bloqueada. */
    public boolean tituloBloqueado(int tipo, long id) {
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT 1 FROM titulo t WHERE t.tipo=? AND t.id=?"
                                        + permitido(false),
                                new String[] {"" + tipo, "" + id})) {
            return !c.moveToFirst();
        }
    }

    public void favoritar(int tipo, long id, boolean sim) {
        if (sim)
            getWritableDatabase()
                    .execSQL(
                            "INSERT OR IGNORE INTO favorito VALUES(?,?,?)",
                            new Object[] {tipo, "" + id, System.currentTimeMillis()});
        else
            getWritableDatabase()
                    .execSQL(
                            "DELETE FROM favorito WHERE tipo=? AND id=?",
                            new Object[] {tipo, "" + id});
    }

    // ---- andamento ----
    public static boolean terminou(long pos, long dur) {
        return dur > 0 && (pos >= dur * 0.95 || dur - pos < 60000 && dur > 600000);
    }

    /**
     * Guarda onde parou. "proximo" (series) passa a ser o ponto de retomada quando o episodio
     * termina.
     */
    public void andamento(Titulo.Retomada r, Titulo.Episodio proximo) {
        SQLiteDatabase d = getWritableDatabase();
        boolean fim = terminou(r.pos, r.dur);
        long agora = System.currentTimeMillis();
        if (r.pos < 15000 && !fim && !Titulo.ehSerie(r.tipo)) return; // abriu e fechou: nao conta
        d.beginTransactionNonExclusive();
        try {
            d.execSQL(
                    "INSERT OR REPLACE INTO visto VALUES(?,?,?,?,?,?)",
                    new Object[] {r.tipo, r.episodio, r.item, r.pos, r.dur, agora});
            if (!fim)
                d.execSQL(
                        "INSERT OR REPLACE INTO continuar VALUES(?,?,?,?,?,?,?,?)",
                        new Object[] {
                            r.tipo,
                            r.item,
                            r.episodio,
                            r.temporada,
                            r.numero,
                            r.nomeEp,
                            r.ext,
                            agora
                        });
            else if (proximo != null)
                d.execSQL(
                        "INSERT OR REPLACE INTO continuar VALUES(?,?,?,?,?,?,?,?)",
                        new Object[] {
                            r.tipo,
                            r.item,
                            proximo.id,
                            proximo.temporada,
                            proximo.numero,
                            proximo.nome,
                            proximo.ext,
                            agora
                        });
            else
                d.execSQL(
                        "DELETE FROM continuar WHERE tipo=? AND item=?",
                        new Object[] {r.tipo, r.item});
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    public Titulo.Retomada retomada(int tipo, long item) {
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT k.episodio,k.temporada,k.numero,k.nome,k.ext,v.pos,v.dur"
                                        + " FROM continuar k LEFT JOIN visto v ON v.tipo=k.tipo AND"
                                        + " v.id=k.episodio WHERE k.tipo=? AND k.item=?",
                                new String[] {"" + tipo, "" + item})) {
            if (!c.moveToFirst()) return null;
            Titulo.Retomada r = new Titulo.Retomada();
            r.tipo = tipo;
            r.item = item;
            r.episodio = c.getLong(0);
            r.temporada = c.getInt(1);
            r.numero = c.getInt(2);
            r.nomeEp = c.getString(3);
            r.ext = c.getString(4);
            r.pos = c.getLong(5);
            r.dur = c.getLong(6);
            if (terminou(r.pos, r.dur)) r.pos = 0;
            return r;
        }
    }

    /** Os mais recentes de filmes e series juntos, para a tela inicial. */
    public List<Titulo.Retomada> continuar(int max, boolean liberado) {
        List<long[]> k = new ArrayList<>();
        List<Titulo.Retomada> l = new ArrayList<>();
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT f.tipo,f.item FROM continuar f JOIN titulo t ON"
                                        + " t.tipo=f.tipo AND t.id=f.item WHERE 1"
                                        + permitido(liberado)
                                        + " ORDER BY f.quando DESC LIMIT "
                                        + max,
                                null)) {
            while (c.moveToNext()) k.add(new long[] {c.getLong(0), c.getLong(1)});
        }
        for (long[] x : k) {
            Titulo.Retomada r = retomada((int) x[0], x[1]);
            if (r != null && (r.titulo = titulo(r.tipo, r.item)) != null) l.add(r);
        }
        return l;
    }

    public void tirarDeContinuar(int tipo, long item) {
        getWritableDatabase()
                .execSQL(
                        "DELETE FROM continuar WHERE tipo=? AND item=?", new Object[] {tipo, item});
        if (!Titulo.ehSerie(tipo))
            getWritableDatabase()
                    .execSQL("DELETE FROM visto WHERE tipo=? AND id=?", new Object[] {tipo, item});
    }

    /** episodio -> { posicao, duracao } */
    public Map<Long, long[]> vistos(int tipo, long serie) {
        Map<Long, long[]> m = new HashMap<>();
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT id,pos,dur FROM visto WHERE tipo=? AND item=?",
                                new String[] {"" + tipo, "" + serie})) {
            while (c.moveToNext()) m.put(c.getLong(0), new long[] {c.getLong(1), c.getLong(2)});
        }
        return m;
    }

    // ---- guia extra e canais com guia oculto ----
    /**
     * Canais sem guia do provedor, ou com um guia que ele repete em canais diferentes (HBO e HBO+):
     * nome normalizado -> ids.
     */
    public Map<String, List<String>> semGuia(long agora) {
        Map<String, List<String>> m = new HashMap<>();
        Set<String> tem = new HashSet<>();
        Map<String, Set<String>> donos = new HashMap<>();
        List<String[]> l = new ArrayList<>();
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT DISTINCT epg FROM programa WHERE fim>? AND epg NOT LIKE"
                                        + " 'extra:%'",
                                new String[] {"" + agora})) {
            while (c.moveToNext()) tem.add(c.getString(0));
        }
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id,nome,epg FROM canal", null)) {
            while (c.moveToNext()) {
                String k = Nome.chave(c.getString(1)), e = c.getString(2);
                l.add(new String[] {c.getString(0), k, e});
                if (e != null) donos.computeIfAbsent(e, x -> new HashSet<>()).add(k);
            }
        }
        for (String[] x : l)
            if (x[2] == null || !tem.contains(x[2]) || donos.get(x[2]).size() > 1)
                m.computeIfAbsent(x[1], y -> new ArrayList<>()).add(x[0]);
        return m;
    }

    /** Algum canal ligado ao guia extra ficou sem programacao? */
    public boolean extraVazio(long agora) {
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT 1 FROM extra WHERE epg<>'' AND epg NOT IN (SELECT epg FROM"
                                        + " programa WHERE fim>?) LIMIT 1",
                                new String[] {"" + agora})) {
            return c.moveToFirst();
        }
    }

    public void guardarExtra(Map<String, String> canais, List<Canal.ItemGuia> progs) {
        SQLiteDatabase d = getWritableDatabase();
        d.beginTransactionNonExclusive();
        try {
            d.execSQL("DELETE FROM programa WHERE epg LIKE 'extra:%'");
            d.execSQL("UPDATE extra SET epg=''");
            for (Map.Entry<String, String> e : canais.entrySet()) {
                d.execSQL(
                        "INSERT OR IGNORE INTO extra VALUES(?,'',0,0)", new Object[] {e.getKey()});
                d.execSQL(
                        "UPDATE extra SET epg=? WHERE id=?",
                        new Object[] {e.getValue(), e.getKey()});
            }
            d.execSQL("DELETE FROM extra WHERE epg='' AND oculto=0");
            SQLiteStatement s = d.compileStatement("INSERT INTO programa VALUES(?,?,?,?,?)");
            for (Canal.ItemGuia p : progs) {
                s.bindString(1, p.epg);
                s.bindLong(2, p.inicio);
                s.bindLong(3, p.fim);
                s.bindString(4, p.titulo);
                s.bindString(5, p.desc);
                s.executeInsert();
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    /** Vale para todas as versoes do canal (SD, HD, FHD). Devolve quantas mudou. */
    public int ocultarGuia(String nome, boolean sim) {
        String k = Nome.chave(nome);
        List<String> ids = new ArrayList<>();
        SQLiteDatabase d = getWritableDatabase();
        try (Cursor c = d.rawQuery("SELECT id,nome FROM canal", null)) {
            while (c.moveToNext())
                if (Nome.chave(c.getString(1)).equals(k)) ids.add(c.getString(0));
        }
        d.beginTransactionNonExclusive();
        try {
            for (String i : ids) {
                d.execSQL("INSERT OR IGNORE INTO extra VALUES(?,'',0,0)", new Object[] {i});
                d.execSQL("UPDATE extra SET oculto=? WHERE id=?", new Object[] {sim ? 1 : 0, i});
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
        return ids.size();
    }

    // ---- TitoFlix Local (Jellyfin) ----
    public String guid(long id) {
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery("SELECT guid FROM local WHERE id=?", new String[] {"" + id})) {
            return c.moveToFirst() ? c.getString(0) : "nao-encontrado";
        }
    }

    public long tmdbLocal(long id) {
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery("SELECT tmdb FROM local WHERE id=?", new String[] {"" + id})) {
            return c.moveToFirst() ? c.getLong(0) : 0;
        }
    }

    /** Na grade local os ids vem misturados: descobre se e filme ou serie. */
    public int tipoDe(int tipo, long id) {
        if (!Titulo.ehLocal(tipo)) return tipo;
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT tipo FROM titulo WHERE tipo IN (3,4) AND id=?",
                                new String[] {"" + id})) {
            return c.moveToFirst() ? c.getInt(0) : tipo;
        }
    }

    public void guardarLocal(List<Canal.Categoria> cats, List<Titulo> l, Map<Long, Object[]> ids) {
        SQLiteDatabase d = getWritableDatabase();
        d.beginTransactionNonExclusive();
        try {
            Set<String> antigas = new HashSet<>();
            try (Cursor c = d.rawQuery("SELECT id FROM categoria WHERE tipo=3", null)) {
                while (c.moveToNext()) antigas.add(c.getString(0));
            }
            d.execSQL("DELETE FROM categoria WHERE tipo=3");
            d.execSQL("DELETE FROM titulo WHERE tipo IN (3,4)");
            int i = 0;
            for (Canal.Categoria k : cats) {
                d.execSQL(
                        "INSERT OR REPLACE INTO categoria VALUES(3,?,?,?)",
                        new Object[] {k.id, k.nome, i++});
                if (!antigas.contains(k.id) && pareceAdulto(k.nome)) {
                    d.execSQL("INSERT OR IGNORE INTO bloqueio VALUES(3,?)", new Object[] {k.id});
                    d.execSQL("INSERT OR IGNORE INTO bloqueio VALUES(4,?)", new Object[] {k.id});
                }
            }
            for (Titulo t : l)
                d.execSQL(
                        "INSERT OR REPLACE INTO"
                            + " titulo(tipo,id,nome,busca,categoria,nota,adicionado,hash,capa,ano,genero,sinopse)"
                            + " VALUES(?,?,?,?,?,?,?,0,?,?,?,?)",
                        new Object[] {
                            t.tipo,
                            t.id,
                            t.nome,
                            Nome.simples(t.nome),
                            t.categoria,
                            t.nota,
                            t.adicionado,
                            t.capa,
                            t.ano,
                            t.genero,
                            t.sinopse
                        });
            for (Map.Entry<Long, Object[]> e : ids.entrySet())
                d.execSQL(
                        "INSERT OR REPLACE INTO local VALUES(?,?,?)",
                        new Object[] {e.getKey(), e.getValue()[0], e.getValue()[1]});
            long agora = System.currentTimeMillis();
            for (Titulo t : l)
                if (t.favorito)
                    d.execSQL(
                            "INSERT OR IGNORE INTO favorito VALUES(?,?,?)",
                            new Object[] {t.tipo, "" + t.id, agora});
                else
                    d.execSQL(
                            "DELETE FROM favorito WHERE tipo=? AND id=?",
                            new Object[] {t.tipo, "" + t.id});
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    public void andamentoLocal(List<Titulo.Retomada> l, List<Long> quando, Map<Long, String> ids) {
        SQLiteDatabase d = getWritableDatabase();
        d.beginTransactionNonExclusive();
        try {
            Map<Long, Long> antes = new HashMap<>();
            try (Cursor c =
                    d.rawQuery("SELECT item,quando FROM continuar WHERE tipo IN (3,4)", null)) {
                while (c.moveToNext()) antes.put(c.getLong(0), c.getLong(1));
            }
            d.execSQL("DELETE FROM continuar WHERE tipo IN (3,4)");
            long velho = System.currentTimeMillis() - 30 * 86400000L;
            for (Map.Entry<Long, String> e : ids.entrySet())
                d.execSQL(
                        "INSERT OR IGNORE INTO local VALUES(?,?,0)",
                        new Object[] {e.getKey(), e.getValue()});
            for (int i = 0; i < l.size(); i++) {
                Titulo.Retomada r = l.get(i);
                Long a = antes.get(r.item);
                long q = quando.get(i) > 0 ? quando.get(i) : a != null ? a : velho - i;
                d.execSQL(
                        "INSERT OR IGNORE INTO continuar VALUES(?,?,?,?,?,?,NULL,?)",
                        new Object[] {
                            r.tipo, r.item, r.episodio, r.temporada, r.numero, r.nomeEp, q
                        });
                if (r.pos > 0)
                    d.execSQL(
                            "INSERT OR REPLACE INTO visto VALUES(?,?,?,?,?,?)",
                            new Object[] {r.tipo, r.episodio, r.item, r.pos, r.dur, q});
                else
                    d.execSQL(
                            "DELETE FROM visto WHERE tipo=? AND id=?",
                            new Object[] {r.tipo, r.episodio});
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    public void vistosLocal(long serie, Map<Long, String> ids, Map<Long, long[]> vistos) {
        SQLiteDatabase d = getWritableDatabase();
        d.beginTransactionNonExclusive();
        try {
            for (Map.Entry<Long, String> e : ids.entrySet())
                d.execSQL(
                        "INSERT OR IGNORE INTO local VALUES(?,?,0)",
                        new Object[] {e.getKey(), e.getValue()});
            for (Map.Entry<Long, long[]> e : vistos.entrySet()) {
                long[] v = e.getValue();
                if (v == null)
                    d.execSQL("DELETE FROM visto WHERE tipo=4 AND id=?", new Object[] {e.getKey()});
                else
                    d.execSQL(
                            "INSERT OR REPLACE INTO visto VALUES(4,?,?,?,?,?)",
                            new Object[] {e.getKey(), serie, v[0], v[1], v[2]});
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    public void apagarLocal() {
        SQLiteDatabase d = getWritableDatabase();
        for (String t :
                new String[] {
                    "categoria", "titulo", "favorito", "bloqueio", "visto", "continuar", "legenda"
                }) d.execSQL("DELETE FROM " + t + " WHERE tipo IN (3,4)");
        d.execSQL("DELETE FROM local");
    }

    // ---- legenda escolhida por video ----
    public void guardarLegenda(int tipo, long id, String nome, long atraso, String texto) {
        getWritableDatabase()
                .execSQL(
                        "INSERT OR REPLACE INTO legenda VALUES(?,?,?,?,?)",
                        new Object[] {tipo, id, nome, atraso, texto});
        getWritableDatabase()
                .execSQL(
                        "DELETE FROM legenda WHERE rowid NOT IN (SELECT rowid FROM legenda ORDER BY"
                                + " rowid DESC LIMIT 60)");
    }

    /**
     * Ajuste usado no ultimo episodio visto com legenda baixada: versoes da mesma serie costumam
     * ter a mesma diferenca.
     */
    public long atrasoDaSerie(int tipo, long serie, long menos) {
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT l.atraso FROM legenda l JOIN visto v ON v.tipo=l.tipo AND"
                                    + " v.id=l.id WHERE l.tipo=? AND v.item=? AND l.id<>? ORDER BY"
                                    + " v.quando DESC LIMIT 1",
                                new String[] {"" + tipo, "" + serie, "" + menos})) {
            return c.moveToFirst() ? c.getLong(0) : 0;
        }
    }

    public void atrasoLegenda(int tipo, long id, long ms) {
        getWritableDatabase()
                .execSQL(
                        "UPDATE legenda SET atraso=? WHERE tipo=? AND id=?",
                        new Object[] {ms, tipo, id});
    }

    public void tirarLegenda(int tipo, long id) {
        getWritableDatabase()
                .execSQL("DELETE FROM legenda WHERE tipo=? AND id=?", new Object[] {tipo, id});
    }

    /** { nome, atraso, texto } ou null */
    public Object[] legenda(int tipo, long id) {
        try (Cursor c =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT nome,atraso,texto FROM legenda WHERE tipo=? AND id=?",
                                new String[] {"" + tipo, "" + id})) {
            return c.moveToFirst()
                    ? new Object[] {c.getString(0), c.getLong(1), c.getString(2)}
                    : null;
        }
    }

    public void apagarTudo() {
        SQLiteDatabase d = getWritableDatabase();
        for (String t :
                new String[] {
                    "categoria",
                    "canal",
                    "favorito",
                    "bloqueio",
                    "programa",
                    "ajuste",
                    "extra",
                    "legenda",
                    "local",
                    "titulo",
                    "pertence",
                    "visto",
                    "continuar"
                }) d.execSQL("DELETE FROM " + t);
        synchronized (this) {
            ajustes = null;
        }
    }

    /** Marca ou desmarca a mao. Posicao 1 de 1 conta como terminado. */
    public void marcarVisto(int tipo, long id, long item, boolean visto) {
        if (visto)
            getWritableDatabase()
                    .execSQL(
                            "INSERT OR REPLACE INTO visto VALUES(?,?,?,1,1,?)",
                            new Object[] {tipo, id, item, System.currentTimeMillis()});
        else
            getWritableDatabase()
                    .execSQL("DELETE FROM visto WHERE tipo=? AND id=?", new Object[] {tipo, id});
    }

    /** Troca o guia do provedor inteiro. Sem confirmar(), o guia anterior continua. */
    public final class GravadorGuia implements AutoCloseable {
        private final SQLiteDatabase d = getWritableDatabase();
        private final SQLiteStatement s;

        public GravadorGuia() {
            d.beginTransactionNonExclusive();
            d.execSQL("DELETE FROM programa WHERE epg NOT LIKE 'extra:%'");
            s = d.compileStatement("INSERT INTO programa VALUES(?,?,?,?,?)");
        }

        public void por(String epg, long inicio, long fim, String titulo, String desc) {
            s.bindString(1, epg);
            s.bindLong(2, inicio);
            s.bindLong(3, fim);
            s.bindString(4, titulo);
            s.bindString(5, desc);
            s.executeInsert();
        }

        public void confirmar() {
            d.setTransactionSuccessful();
        }

        @Override
        public void close() {
            d.endTransaction();
        }
    }

    /** Catalogo de filmes ou series: grava em lotes, e so o que mudou desde a ultima vez. */
    public final class GravadorCatalogo {
        private final SQLiteDatabase d = getWritableDatabase();
        private final int tipo;
        private final LongSparseArray<Integer> antes = new LongSparseArray<>(25000);
        private final List<Titulo> lote = new ArrayList<>(500);
        private final SQLiteStatement s;

        public GravadorCatalogo(int tipo, List<Canal.Categoria> cats) {
            this.tipo = tipo;
            d.beginTransactionNonExclusive();
            try {
                Set<String> antigas = new HashSet<>();
                String[] t = {"" + tipo};
                try (Cursor q = d.rawQuery("SELECT id FROM categoria WHERE tipo=?", t)) {
                    while (q.moveToNext()) antigas.add(q.getString(0));
                }
                d.execSQL("DELETE FROM categoria WHERE tipo=?", t);
                int i = 0;
                for (Canal.Categoria k : cats) {
                    d.execSQL(
                            "INSERT OR REPLACE INTO categoria VALUES(?,?,?,?)",
                            new Object[] {tipo, k.id, k.nome, i++});
                    if (!antigas.contains(k.id) && Banco.pareceAdulto(k.nome))
                        d.execSQL(
                                "INSERT OR IGNORE INTO bloqueio VALUES(?,?)",
                                new Object[] {tipo, k.id});
                }
                try (Cursor q =
                        d.rawQuery("SELECT id,hash FROM titulo WHERE tipo=? ORDER BY id", t)) {
                    while (q.moveToNext()) antes.append(q.getLong(0), q.getInt(1));
                }
                d.setTransactionSuccessful();
            } finally {
                d.endTransaction();
            }
            s =
                    d.compileStatement(
                            "INSERT OR REPLACE INTO"
                                + " titulo(tipo,id,nome,busca,categoria,nota,adicionado,hash,capa,ano,genero,ext,sinopse,elenco)"
                                + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)");
        }

        public void por(Titulo t) {
            Integer v = antes.get(t.id);
            if (v == null || v != t.resumo()) {
                lote.add(t);
                if (lote.size() >= 400) gravar();
            }
            antes.remove(t.id);
        }

        public void gravar() {
            if (lote.isEmpty()) return;
            d.beginTransactionNonExclusive();
            try {
                for (Titulo t : lote) {
                    String[] x = {t.capa, t.ano, t.genero, t.ext, t.sinopse, t.elenco};
                    s.bindLong(1, t.tipo);
                    s.bindLong(2, t.id);
                    s.bindString(3, t.nome);
                    s.bindString(4, Nome.simples(t.nome));
                    s.bindString(5, t.categoria);
                    s.bindDouble(6, t.nota);
                    s.bindLong(7, t.adicionado);
                    s.bindLong(8, t.resumo());
                    for (int i = 0; i < 6; i++)
                        if (x[i] == null || x[i].isEmpty()) s.bindNull(9 + i);
                        else s.bindString(9 + i, x[i]);
                    s.executeInsert();
                }
                d.setTransactionSuccessful();
            } finally {
                d.endTransaction();
            }
            lote.clear();
        }

        /** Tira o que saiu do servidor e refaz as categorias extras de cada titulo. */
        public void terminar(List<Object[]> extras) {
            d.beginTransactionNonExclusive();
            try {
                for (int i = 0; i < antes.size(); i++)
                    d.execSQL(
                            "DELETE FROM titulo WHERE tipo=? AND id=?",
                            new Object[] {tipo, antes.keyAt(i)}); // saiu do servidor
                d.execSQL("DELETE FROM pertence WHERE tipo=?", new Object[] {tipo});
                for (Object[] e : extras)
                    d.execSQL("INSERT OR IGNORE INTO pertence VALUES(?,?,?)", e);
                d.setTransactionSuccessful();
            } finally {
                d.endTransaction();
            }
        }
    }
}
