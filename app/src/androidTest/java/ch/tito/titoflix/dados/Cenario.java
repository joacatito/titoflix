package ch.tito.titoflix.dados;

import static org.junit.Assert.*;

import android.content.Context;

import androidx.test.platform.app.InstrumentationRegistry;

import ch.tito.titoflix.App;
import ch.tito.titoflix.regra.Titulo;

import org.junit.After;
import org.junit.Before;

import java.io.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.*;

/**
 * Ponto de partida dos testes de integracao: app zerado e um provedor falso, com 41 canais, guia, 4
 * filmes e 2 series. Tudo inventado.
 */
public abstract class Cenario {
    public static final String USUARIO = "joao", SENHA = "s&nha";
    protected Servidor s;
    protected Context c;
    protected Banco b;

    /** Muda o comportamento do provedor no meio do teste. */
    protected volatile boolean quebrado, catalogoVazio, semFilme3;

    protected volatile String nomeFilme1 = "Mar Aberto";
    protected volatile int desvioDoGuia;

    @Before
    public final void preparar() throws Exception {
        c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertTrue("so roda no app de teste", c.getPackageName().endsWith(".teste"));
        esperarFilas();
        Banco.esquecer();
        c.deleteDatabase("titoflix.db");
        new Cofre(c).p.edit().clear().commit();
        App.liberado = false;
        b = Banco.de(c);
        s = new Servidor(this::provedor);
    }

    @After
    public final void limpar() throws Exception {
        s.fechar();
        esperarFilas();
    }

    /** Deixa terminar o que o app pos nas filas de fundo. */
    protected static void esperarFilas() throws Exception {
        for (ExecutorService e :
                new ExecutorService[] {App.rede, App.acervo, App.consulta, App.local, App.banco})
            e.submit(() -> {}).get(60, TimeUnit.SECONDS);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    protected final Conta conta() {
        Conta k = Conta.criar(s.base(), USUARIO, SENHA);
        k.semCripto = true;
        return k;
    }

    protected static byte[] arquivo(String nome) throws IOException {
        try (InputStream in =
                InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(nome)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] x = new byte[8192];
            int n;
            while ((n = in.read(x)) > 0) o.write(x, 0, n);
            return o.toByteArray();
        }
    }

    private Servidor.Resposta provedor(Servidor.Pedido p) throws Exception {
        String u = p.caminho;
        if (u.startsWith("/live/joao/s%26nha/"))
            return new Servidor.Resposta(u.endsWith(".ts") ? 200 : 404, arquivo("canal.ts"));
        if (u.startsWith("/movie/joao/s%26nha/") || u.startsWith("/series/joao/s%26nha/"))
            return new Servidor.Resposta(200, arquivo("video.mp4"));
        if (u.startsWith("/xmltv")) return new Servidor.Resposta(200, guia());
        if (!u.startsWith("/player_api")) return new Servidor.Resposta(403, "nao");
        if (!u.contains("username=joao&password=s%26nha"))
            return new Servidor.Resposta(200, "{\"user_info\":{\"auth\":0}}");
        if (quebrado && u.contains("action="))
            return new Servidor.Resposta(200, "<html>erro</html>");
        return new Servidor.Resposta(200, api(u.replaceAll(".*&action=([a-z_]+).*|.*", "$1"), u));
    }

    private String api(String acao, String u) {
        switch (acao) {
            case "get_live_categories":
                return "[{'category_id':'1','category_name':'Abertos','parent_id':0},{'category_id':'2','category_name':'Notícias'},{'category_id':'3','category_name':'Esportes'},{'category_id':'9','category_name':'ADULTOS | XXX'}]"
                        .replace('\'', '"');
            case "get_live_streams":
                return canais();
            case "get_vod_categories":
                return "[{\"category_id\":\"10\",\"category_name\":\"Drama\"},{\"category_id\":\"11\",\"category_name\":\"Infantil\"},{\"category_id\":\"19\",\"category_name\":\"Filmes"
                           + " +18\"}]";
            case "get_vod_streams":
                return catalogoVazio
                        ? "[]"
                        : ("[{'name':'"
                                        + nomeFilme1
                                        + "','stream_id':1,'category_id':'10','added':'1700000001','rating':'7.4','container_extension':'mp4','stream_icon':''},{'name':'Lua"
                                        + " Nova','stream_id':'2','category_id':'10','category_ids':[10,11],'added':'1700000002','rating':'','container_extension':'mp4'},"
                                        + (semFilme3
                                                ? ""
                                                : "{'name':'Coração de"
                                                      + " Aço','stream_id':3,'category_id':null,'category_ids':['11'],'added':1700000003,'rating':8,'container_extension':'mp4'},")
                                        + "{'name':'Proibido','stream_id':4,'category_id':'10','category_ids':[10,19],'added':'1700000004','container_extension':'mp4'}]")
                                .replace('\'', '"');
            case "get_series_categories":
                return "[{\"category_id\":\"20\",\"category_name\":\"Séries\"}]";
            case "get_series":
                return "[{\"name\":\"Distrito"
                           + " Norte\",\"series_id\":50,\"category_id\":\"20\",\"last_modified\":\"1700000000\",\"releaseDate\":\"2021-03-04\"},{\"name\":\"Vila"
                           + " Clara\",\"series_id\":51,\"category_id\":\"20\"}]";
            case "get_series_info":
                return u.contains("series_id=50")
                        ? "{'info':{'tmdb':'777'},'episodes':{'2':[{'id':'521','episode_num':1,'title':'Distrito Norte - S02E01 - A Volta','container_extension':'mp4'}],'1':[{'id':'512','episode_num':'2','title':'','container_extension':'mp4','info':{'duration_secs':60}},{'id':'511','episode_num':1,'title':'Distrito Norte S01E01','container_extension':'mp4','info':[]}]}}"
                                .replace('\'', '"')
                        : "{'episodes':[[{'id':611,'title':'Um'},{'id':612,'title':'Dois'}],[{'id':621,'title':'Tres'}]]}"
                                .replace('\'', '"');
            case "get_vod_info":
                return "{\"info\":{\"duration_secs\":60,\"plot\":\"Uma viagem.\",\"cast\":\"Ana"
                        + " Prado\",\"tmdb_id\":\"123\"},\"movie_data\":{}}";
            case "get_short_epg":
                return curto(Integer.parseInt(u.replaceAll(".*stream_id=(\\d+).*", "$1")) - 100);
            default:
                return "{\"user_info\":{\"auth\":1,\"status\":\"Active\",\"exp_date\":\"4102444800\",\"max_connections\":\"1\"},\"server_info\":{\"timezone\":\"America/Sao_Paulo\",\"timestamp_now\":"
                        + System.currentTimeMillis() / 1000
                        + "}}";
        }
    }

    private static final String[] NOMES = {
        "Canal Um HD",
        "Praça TV",
        "Notícia 24h",
        "Rede Azul",
        "Futebol Já",
        "Cine Tarde",
        "Documenta",
        "Infantil Lua",
        "Música+",
        "Canal do Vale"
    };

    private static String canais() {
        StringBuilder x = new StringBuilder("[");
        for (int i = 0; i < 40; i++)
            x.append("{\"num\":")
                    .append(i + 1)
                    .append(",\"name\":\"")
                    .append(NOMES[i % 10])
                    .append(i >= 10 ? " " + (i / 10 + 1) : "")
                    .append("\",\"stream_id\":")
                    .append(100 + i)
                    .append(",\"stream_icon\":null,\"epg_channel_id\":")
                    .append(i < 20 ? "\"c" + i + "\"" : "null")
                    .append(",\"category_id\":\"")
                    .append(i % 3 + 1)
                    .append("\"},");
        return x
                + "{\"num\":99,\"name\":\"Canal"
                + " Proibido\",\"stream_id\":\"999\",\"category_id\":\"9\"}]";
    }

    private static ZonedDateTime hora() {
        return ZonedDateTime.now(ZoneId.of("America/Sao_Paulo")).truncatedTo(ChronoUnit.HOURS);
    }

    /** Programa que passa no canal na hora j, contada a partir da atual. Cada hora tem o seu. */
    protected static String programa(int canal, int j) {
        return "Programa " + canal + " & Cia " + (j + 100);
    }

    private String guia() {
        StringBuilder x = new StringBuilder("<?xml version=\"1.0\"?><tv>");
        DateTimeFormatter f = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z");
        for (int i = 0; i < 20; i++)
            for (int j = -4; j < 10; j++)
                x.append("<programme channel=\"c")
                        .append(i)
                        .append("\" start=\"")
                        .append(f.format(hora().plusHours(j + desvioDoGuia)))
                        .append("\" stop=\"")
                        .append(f.format(hora().plusHours(j + 1 + desvioDoGuia)))
                        .append("\"><title lang=\"pt\">")
                        .append(programa(i, j).replace("&", "&amp;"))
                        .append("</title><desc>Resumo.</desc></programme>");
        return x
                + "<programme channel=\"naoexiste\" start=\"20200101000000 +0000\""
                + " stop=\"20300101000000 +0000\"><title>x</title></programme></tv>";
    }

    /** O horario certo, em segundos absolutos, como o Xtream informa por canal. */
    private static String curto(int canal) {
        StringBuilder x = new StringBuilder("{\"epg_listings\":[");
        for (int j = 0; j < 6; j++)
            x.append(j > 0 ? "," : "")
                    .append("{\"title\":\"")
                    .append(
                            java.util.Base64.getEncoder()
                                    .encodeToString(
                                            programa(canal, j)
                                                    .getBytes(
                                                            java.nio.charset.StandardCharsets
                                                                    .UTF_8)))
                    .append("\",\"start_timestamp\":\"")
                    .append(hora().plusHours(j).toEpochSecond())
                    .append("\"}");
        return x + "]}";
    }

    // ---- atalhos ----
    protected static Titulo.Retomada retomada(int tipo, long item, long ep, long pos, long dur) {
        Titulo.Retomada r = new Titulo.Retomada();
        r.tipo = tipo;
        r.item = item;
        r.episodio = ep;
        r.pos = pos;
        r.dur = dur;
        r.ext = "mp4";
        return r;
    }

    public interface Condicao {
        boolean vale() throws Exception;
    }

    /** Espera ate valer. O emulador e lento: o limite e largo, mas volta assim que der. */
    protected static void ate(String oque, Condicao q) throws Exception {
        long fim = System.currentTimeMillis() + 60000;
        while (!q.vale()) {
            if (System.currentTimeMillis() > fim) fail("nao aconteceu em 60 s: " + oque);
            Thread.sleep(100);
        }
    }
}
