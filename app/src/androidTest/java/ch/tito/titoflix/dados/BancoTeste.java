package ch.tito.titoflix.dados;

import static org.junit.Assert.*;

import android.database.sqlite.SQLiteDatabase;

import ch.tito.titoflix.regra.*;

import org.junit.Test;

import java.util.*;
import java.util.stream.*;

public class BancoTeste extends Cenario {
    static Canal canal(String id, String nome, String epg, String cat) {
        Canal n = new Canal();
        n.id = id;
        n.nome = nome;
        n.epg = epg;
        n.categoria = cat;
        return n;
    }

    static Canal.Categoria cat(String id, String nome) {
        Canal.Categoria k = new Canal.Categoria();
        k.id = id;
        k.nome = nome;
        return k;
    }

    static Titulo titulo(int tipo, long id, String nome, String cat) {
        Titulo t = new Titulo();
        t.tipo = tipo;
        t.id = id;
        t.nome = nome;
        t.categoria = cat;
        return t;
    }

    static Titulo.Episodio ep(long id, int t, int n) {
        Titulo.Episodio e = new Titulo.Episodio();
        e.id = id;
        e.temporada = t;
        e.numero = n;
        e.nome = "Ep " + n;
        e.ext = "mp4";
        return e;
    }

    void tresCanais() {
        b.trocarCanais(
                Arrays.asList(cat("1", "Abertos"), cat("9", "Adultos")),
                Arrays.asList(
                        canal("a", "Canal A HD", "ga", "1"),
                        canal("b", "Canal B", null, "1"),
                        canal("x", "Canal X", null, "9")));
    }

    void catalogo(int tipo, List<Canal.Categoria> k, List<Object[]> extras, Titulo... l) {
        Banco.GravadorCatalogo g = b.new GravadorCatalogo(tipo, k);
        for (Titulo t : l) g.por(t);
        g.gravar();
        g.terminar(extras);
    }

    List<String> favoritos(boolean liberado) {
        return b.canais(Banco.FAVORITOS, null, liberado).stream()
                .map(x -> x.id)
                .collect(Collectors.toList());
    }

    // ---- atualizacao do app: nada da pessoa pode se perder ----
    static final String[] V1 = {
        "CREATE TABLE categoria(tipo INT, id TEXT, nome TEXT, ordem INT, PRIMARY KEY(tipo,id))",
        "CREATE TABLE canal(id TEXT PRIMARY KEY, num INT, nome TEXT, busca TEXT, icone TEXT, epg"
                + " TEXT, categoria TEXT, url TEXT, ordem INT)",
        "CREATE INDEX canal_cat ON canal(categoria, ordem)",
        "CREATE TABLE favorito(tipo INT, id TEXT, quando INT, PRIMARY KEY(tipo,id))",
        "CREATE TABLE bloqueio(tipo INT, id TEXT, PRIMARY KEY(tipo,id))",
        "CREATE TABLE programa(epg TEXT, inicio INT, fim INT, titulo TEXT, descricao TEXT)",
        "CREATE INDEX programa_i ON programa(epg, inicio)",
        "INSERT INTO categoria VALUES(0,'1','Abertos',0),(0,'9','Adultos',1)",
        "INSERT INTO canal"
            + " VALUES('a',1,'A','a',NULL,NULL,'1',NULL,0),('b',2,'B','b',NULL,NULL,'1',NULL,1),('x',3,'X','x',NULL,NULL,'9',NULL,2)",
        "INSERT INTO favorito VALUES(0,'b',1),(0,'a',2)",
        "INSERT INTO bloqueio VALUES(0,'9')"
    };

    void bancoAntigo(int versao, String... mais) {
        Banco.esquecer();
        c.deleteDatabase("titoflix.db");
        try (SQLiteDatabase d =
                SQLiteDatabase.openOrCreateDatabase(c.getDatabasePath("titoflix.db"), null)) {
            for (String q : V1) d.execSQL(q);
            for (String q : mais) d.execSQL(q);
            d.setVersion(versao);
        }
        b = Banco.de(c);
    }

    void tudoNoLugar() {
        assertEquals(Arrays.asList("b", "a"), favoritos(false));
        assertTrue(b.bloqueada("9"));
        assertEquals(2, b.canais(Banco.TODOS, null, false).size());
        assertEquals(0, b.continuar(10, true).size());
        assertNull(b.legenda(1, 1));
        assertEquals("nao-encontrado", b.guid(1));
        assertEquals(6, b.getReadableDatabase().getVersion());
    }

    @Test
    public void atualizaDaVersao1() {
        bancoAntigo(1);
        tudoNoLugar();
    }

    @Test
    public void atualizaDaVersao4SemORestoDoPi() {
        bancoAntigo(
                4,
                "CREATE TABLE ajuste(epg TEXT PRIMARY KEY, ms INT)",
                "CREATE TABLE extra(id TEXT PRIMARY KEY, epg TEXT, oculto INT, pendente INT)",
                "CREATE TABLE legenda(tipo INT, id INT, nome TEXT, atraso INT, texto TEXT, PRIMARY"
                        + " KEY(tipo,id))",
                "CREATE TABLE titulo(tipo INT, id INT, nome TEXT, busca TEXT, categoria TEXT, nota"
                    + " REAL, adicionado INT, hash INT, capa TEXT, ano TEXT, genero TEXT, ext TEXT,"
                    + " sinopse TEXT, elenco TEXT, PRIMARY KEY(tipo,id))",
                "CREATE TABLE pertence(tipo INT, id INT, categoria TEXT, PRIMARY"
                        + " KEY(tipo,id,categoria))",
                "CREATE TABLE visto(tipo INT, id INT, item INT, pos INT, dur INT, quando INT,"
                        + " PRIMARY KEY(tipo,id))",
                "CREATE TABLE continuar(tipo INT, item INT, episodio INT, temporada INT, numero"
                        + " INT, nome TEXT, ext TEXT, quando INT, PRIMARY KEY(tipo,item))",
                "INSERT INTO programa VALUES('pi:1',1,2,'x','')",
                "INSERT INTO extra VALUES('b','pi:1',1,0)",
                "INSERT INTO ajuste VALUES('*',3600000)");
        tudoNoLugar();
        assertEquals(0, b.contar("programa", "epg LIKE 'pi:%'"));
        assertEquals("ajuste do guia continua", 3600000, b.ajuste("*"));
        assertTrue("guia oculto continua oculto", b.canais("1", "b", false).get(0).oculto);
    }

    // ---- favoritos ----
    @Test
    public void ordemDosFavoritosPoupaOsEscondidos() throws Exception {
        tresCanais();
        for (String i : new String[] {"a", "x", "b"}) {
            b.favoritar(i, true);
            Thread.sleep(3);
        }
        assertEquals("o bloqueado nao aparece", Arrays.asList("a", "b"), favoritos(false));
        b.ordenarFavoritos(Arrays.asList("b", "a"));
        assertEquals(Arrays.asList("b", "a"), favoritos(false));
        assertEquals(
                "o bloqueado segue no lugar dele", Arrays.asList("b", "x", "a"), favoritos(true));
        b.ordenarFavoritos(Arrays.asList("a", "nao-existe"));
        assertEquals("lista furada nao muda nada", Arrays.asList("b", "a"), favoritos(false));
        b.favoritar("b", true);
        assertEquals(
                "favoritar de novo nao muda o lugar", Arrays.asList("b", "a"), favoritos(false));
        tresCanais();
        assertEquals(
                "lista baixada de novo mantem a ordem", Arrays.asList("b", "a"), favoritos(false));
    }

    // ---- controle parental: nenhum atalho ----
    @Test
    public void bloqueadoNaoApareceEmLugarNenhum() {
        tresCanais();
        b.favoritar("x", true);
        assertTrue("categoria adulta ja nasce bloqueada", b.bloqueada("9"));
        for (String k : new String[] {Banco.TODOS, Banco.FAVORITOS, "9"})
            assertTrue(k, b.canais(k, null, false).stream().noneMatch(n -> n.id.equals("x")));
        assertEquals("nem na busca", 0, b.canais(Banco.TODOS, "canal x", false).size());
        assertEquals(1, b.canais("9", null, true).size());

        catalogo(
                1,
                Arrays.asList(cat("10", "Drama"), cat("19", "Filmes +18")),
                Collections.singletonList(new Object[] {1, 4L, "19"}),
                titulo(1, 1, "Livre", "10"),
                titulo(1, 4, "Preso", "10"));
        b.favoritar(1, 4, true);
        b.andamento(retomada(1, 4, 4, 60000, 6000000), null);
        for (String k : new String[] {Banco.TODOS, Banco.FAVORITOS, Banco.CONTINUAR, "10", "19"})
            assertTrue(k, LongStream.of(b.ids(1, k, null, false, 0)).noneMatch(i -> i == 4));
        assertEquals(0, b.ids(1, Banco.TODOS, "preso", false, 0).length);
        assertEquals("nem na tela inicial", 0, b.continuar(10, false).size());
        assertTrue("basta uma das categorias", b.tituloBloqueado(1, 4));
        assertFalse(b.tituloBloqueado(1, 1));
        assertEquals("com o PIN aparece", 1, b.continuar(10, true).size());
    }

    @Test
    public void desbloqueioDaPessoaSobreviveAAtualizacao() {
        tresCanais();
        b.bloquear("9", false);
        b.bloquear("1", true);
        tresCanais();
        assertFalse(b.bloqueada("9"));
        assertTrue(b.bloqueada("1"));
    }

    // ---- andamento ----
    @Test
    public void filmeRetomaETermina() {
        catalogo(
                1,
                Collections.singletonList(cat("10", "Drama")),
                new ArrayList<>(),
                titulo(1, 1, "F", "10"));
        b.andamento(retomada(1, 1, 1, 5000, 6000000), null);
        assertEquals("abriu e fechou nao conta", 0, b.continuar(10, true).size());
        b.andamento(retomada(1, 1, 1, 60000, 6000000), null);
        assertEquals(60000, b.continuar(10, true).get(0).pos);
        b.andamento(retomada(1, 1, 1, 5990000, 6000000), null);
        assertEquals("terminou: sai da lista", 0, b.continuar(10, true).size());
        assertTrue(b.vistos(1, 1).containsKey(1L));
    }

    @Test
    public void serieAvancaParaOProximo() {
        catalogo(
                2,
                Collections.singletonList(cat("20", "S")),
                new ArrayList<>(),
                titulo(2, 50, "S", "20"));
        b.andamento(retomada(2, 50, 511, 5000, 1500000), ep(512, 1, 2));
        assertEquals("serie conta desde o inicio", 511, b.retomada(2, 50).episodio);
        b.andamento(retomada(2, 50, 511, 1490000, 1500000), ep(512, 1, 2));
        Titulo.Retomada r = b.retomada(2, 50);
        assertEquals(512, r.episodio);
        assertEquals(2, r.numero);
        assertEquals(0, r.pos);
        b.andamento(retomada(2, 50, 512, 1490000, 1500000), null);
        assertNull("acabou a serie", b.retomada(2, 50));
        b.marcarVisto(2, 511, 50, false);
        assertEquals(Collections.singleton(512L), b.vistos(2, 50).keySet());
    }

    // ---- guia ----
    @Test
    public void guiaInterrompidoMantemOAnterior() {
        tresCanais();
        long t = System.currentTimeMillis();
        try (Banco.GravadorGuia g = b.new GravadorGuia()) {
            g.por("ga", t - 1000, t + 100000, "Bom", "");
            g.confirmar();
        }
        try (Banco.GravadorGuia g = b.new GravadorGuia()) {
            g.por("ga", t - 1000, t + 100000, "Pela metade", "");
        }
        assertEquals("Bom", b.programas("ga", t, 3).get(0).titulo);
    }

    /** Defeito das versoes 0.5 a 0.8: o guia do provedor apagava o extra a cada 6 horas. */
    @Test
    public void guiaDoProvedorPoupaOExtra() {
        tresCanais();
        long t = System.currentTimeMillis();
        Canal.ItemGuia p = new Canal.ItemGuia();
        p.epg = "extra:f:1";
        p.titulo = "Do extra";
        p.desc = "";
        p.inicio = t - 1000;
        p.fim = t + 3600000;
        assertTrue(b.semGuia(t).containsKey(Nome.chave("Canal B")));
        b.guardarExtra(Collections.singletonMap("b", p.epg), Collections.singletonList(p));
        try (Banco.GravadorGuia g = b.new GravadorGuia()) {
            g.por("ga", t - 1000, t + 100000, "Provedor", "");
            g.confirmar();
        }
        b.deslocarGuia(3600000);
        assertEquals("extra:f:1", b.canais("1", "canal b", false).get(0).epg);
        assertEquals(
                "nem apagado nem deslocado",
                t - 1000,
                b.programas("extra:f:1", t, 3).get(0).inicio);
        assertFalse(b.extraVazio(t));
        assertTrue(b.extraVazio(t + 7200000));
        assertFalse(
                "quem tem guia do provedor nao entra",
                b.semGuia(t).containsKey(Nome.chave("Canal A")));
    }

    @Test
    public void ajusteManualVaiNaLeitura() {
        tresCanais();
        long t = System.currentTimeMillis(), h = 3600000;
        try (Banco.GravadorGuia g = b.new GravadorGuia()) {
            g.por("ga", t - h / 2, t + h / 2, "Agora", "");
            g.confirmar();
        }
        b.ajustar("*", 2 * h);
        assertEquals(t + 3 * h / 2, b.programas("ga", t, 1).get(0).inicio);
        b.ajustar("ga", -2 * h);
        assertEquals(
                "o do canal soma com o geral", t - h / 2, b.programas("ga", t, 1).get(0).inicio);
    }

    @Test
    public void ocultarGuiaValeParaTodasAsVersoesDoCanal() {
        b.trocarCanais(
                Collections.singletonList(cat("1", "A")),
                Arrays.asList(
                        canal("a", "Canal A HD", "g", "1"),
                        canal("a2", "Canal A FHD", "g", "1"),
                        canal("b", "Canal B", "g", "1")));
        assertEquals(2, b.ocultarGuia("Canal A SD", true));
        assertEquals("", b.canais("1", null, true).get(0).epg);
        assertEquals("g", b.canais("1", null, true).get(2).epg);
        b.ocultarGuia("Canal A", false);
        assertEquals("g", b.canais("1", null, true).get(0).epg);
    }

    // ---- legendas ----
    @Test
    public void sincroniaPassaParaORestoDaSerie() {
        b.guardarLegenda(2, 511, "pt", 0, "texto");
        b.atrasoLegenda(2, 511, 5500);
        b.andamento(retomada(2, 50, 511, 5000, 1500000), null);
        assertEquals(5500, b.atrasoDaSerie(2, 50, 512));
        assertEquals("nao herda de si mesmo", 0, b.atrasoDaSerie(2, 50, 511));
        assertEquals("nem de outra serie", 0, b.atrasoDaSerie(2, 51, 612));
        assertEquals(5500L, b.legenda(2, 511)[1]);
        for (int i = 0; i < 70; i++) b.guardarLegenda(1, i, "pt", 0, "x");
        assertEquals("nao cresce para sempre", 60, b.contar("legenda", "1"));
        assertNotNull(b.legenda(1, 69));
    }

    @Test
    public void sairApagaTudo() {
        tresCanais();
        b.favoritar("a", true);
        b.ajustar("*", 1);
        b.apagarTudo();
        for (String t :
                new String[] {
                    "canal", "favorito", "bloqueio", "ajuste", "titulo", "visto", "continuar"
                }) assertEquals(t, 0, b.contar(t, "1"));
        assertEquals(0, b.ajuste("*"));
    }
}
