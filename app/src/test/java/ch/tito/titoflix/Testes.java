package ch.tito.titoflix;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.content.Context;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;

@RunWith(RobolectricTestRunner.class)
public class Testes {
    Servidor s; String base; Context c; final List<String> pedidos = Collections.synchronizedList(new ArrayList<>()); boolean quebrado;
    @Before public void antes() throws Exception {
        byte[] k = new byte[32]; Cofre.chaveTeste = new javax.crypto.spec.SecretKeySpec(k, "AES"); c = RuntimeEnvironment.getApplication(); Banco.esquecer();
        s = new Servidor(u -> {
            pedidos.add(u); String r; int cod = 200;
            boolean ok = u.contains("username=joao&password=s%26nha");
            if (u.startsWith("/player_api")) {
                if (!ok) r = "{\"user_info\":{\"auth\":0}}";
                else if (u.contains("get_live_categories")) r = quebrado ? "<html>erro</html>" : "[{\"category_id\":\"1\",\"category_name\":\"Abertos\",\"parent_id\":0},{\"category_id\":\"2\",\"category_name\":\"Notícias\"},{\"category_id\":\"3\",\"category_name\":\"Esportes\"},{\"category_id\":\"9\",\"category_name\":\"ADULTOS | XXX\"}]";
                else if (u.contains("get_live_streams")) { StringBuilder b = new StringBuilder("["); String[] n = { "Canal Um HD", "Praça TV", "Notícia 24h", "Rede Azul", "Futebol Já", "Cine Tarde", "Documenta", "Infantil Lua", "Música+", "Canal do Vale" };
                    for (int i = 0; i < 40; i++) b.append(i > 0 ? "," : "").append("{\"num\":").append(i + 1).append(",\"name\":\"").append(n[i % 10]).append(i >= 10 ? " " + (i / 10 + 1) : "").append("\",\"stream_id\":").append(100 + i).append(",\"stream_icon\":null,\"epg_channel_id\":").append(i < 20 ? "\"c" + i + "\"" : "null").append(",\"category_id\":\"").append(i % 3 + 1).append("\",\"direct_source\":\"\"}");
                    r = b + ",{\"num\":99,\"name\":\"Canal Proibido\",\"stream_id\":\"999\",\"category_id\":\"9\"}]"; }
                else r = "{\"user_info\":{\"username\":\"joao\",\"auth\":1,\"status\":\"Active\",\"exp_date\":\"" + (System.currentTimeMillis() / 1000 + 90000) + "\",\"max_connections\":\"1\"},\"server_info\":{}}";
            } else if (u.startsWith("/xmltv")) {
                StringBuilder b = new StringBuilder("<?xml version=\"1.0\"?><tv>"); DateTimeFormatter f = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z"); ZonedDateTime t = ZonedDateTime.now(ZoneId.of("America/Sao_Paulo")).truncatedTo(java.time.temporal.ChronoUnit.HOURS);
                String[] p = { "Jornal da Noite", "Filme: A Travessia", "Esporte em Debate", "Cozinha de Casa", "Série Mistério &amp; Cia" };
                for (int i = 0; i < 20; i++) for (int j = -2; j < 8; j++) b.append("<programme channel=\"c").append(i).append("\" start=\"").append(f.format(t.plusHours(j))).append("\" stop=\"").append(f.format(t.plusHours(j + 1))).append("\"><title lang=\"pt\">").append(p[Math.floorMod(i + j, 5)]).append("</title><desc>Resumo do programa com os principais assuntos do dia, convidados e reportagens especiais.</desc></programme>");
                r = b + "<programme channel=\"naoexiste\" start=\"20200101000000 +0000\" stop=\"20300101000000 +0000\"><title>x</title></programme></tv>";
            } else { cod = 403; r = "nao"; }
            return cod + "|" + r;
        }); base = "http://127.0.0.1:" + s.porta();
    }
    @After public void depois() { s.fechar(); }
    Conta conta() { Conta k = Conta.criar(base, "joao", "s&nha"); k.semCripto = true; return k; }

    @Test public void contaAceitaFormatosComuns() {
        Conta k = Conta.criar("servidor.tv", "u", "p"); assertEquals("https://servidor.tv", k.servidor); assertFalse(k.usaHttp());
        assertEquals("https://a.tv:8443", Conta.criar("https://a.tv:8443/player_api.php", "u", "p").servidor);
        k = Conta.criar("https://a.tv/get.php?username=x&password=y%26z&type=m3u_plus", "", ""); assertFalse(k.ehM3u()); assertEquals("y&z", k.senha);
        assertTrue(Conta.criar("https://a.tv/lista.m3u", "", "").ehM3u()); assertTrue(Conta.criar("http://a.tv", "u", "p").usaHttp());
        for (String ruim : new String[] { "", "ftp://x" }) try { Conta.criar(ruim, "u", "p"); fail(); } catch (IllegalArgumentException e) { }
    }
    @Test public void recusaHttpSemPermissao() throws Exception {
        Conta k = conta(); k.semCripto = false;
        try { Listas.entrarEAtualizar(c, k, m -> { }); fail(); } catch (Rede.Falha e) { assertTrue(e.getMessage().contains("sem criptografia")); }
        assertEquals("nada pode ter sido enviado", 0, pedidos.size());
    }
    @Test public void senhaErradaNaoVazaNaMensagem() throws Exception {
        Conta k = Conta.criar(base, "joao", "segredo"); k.semCripto = true;
        try { Listas.entrarEAtualizar(c, k, m -> { }); fail(); } catch (Rede.Falha e) { assertEquals("Usuário ou senha incorretos.", e.getMessage()); }
        s.fechar(); try { Listas.entrarEAtualizar(c, k, m -> { }); fail(); } catch (Rede.Falha e) { assertFalse(e.getMessage().contains("segredo")); }
    }
    @Test public void loginGuardadoCifrado() throws Exception {
        Cofre f = new Cofre(c); conta().salvar(f); assertFalse(f.p.getAll().toString().contains("nha")); assertEquals("s&nha", Conta.carregar(f).senha);
    }
    @Test public void listasGuiaEBloqueio() throws Exception {
        Listas.entrarEAtualizar(c, conta(), m -> { }); Listas.atualizarGuia(c, conta()); Banco b = Banco.de(c);
        assertEquals(4, b.categorias().size()); assertTrue(b.bloqueada("9")); assertFalse(b.bloqueada("1"));
        assertEquals(40, b.canais(Banco.TODOS, null, false).size()); assertEquals(41, b.canais(Banco.TODOS, null, true).size());
        assertEquals(0, b.canais(Banco.TODOS, "proibido", false).size()); assertEquals(4, b.canais(Banco.TODOS, "NOTICIA", false).size());
        b.favoritar("999", true); b.favoritar("105", true); assertEquals(1, b.canais(Banco.FAVORITOS, null, false).size());
        long agora = System.currentTimeMillis(); List<Canal.Programa> p = b.programas("c0", agora, 3); assertEquals(3, p.size()); assertTrue(p.get(0).inicio <= agora && p.get(0).fim > agora);
        // desbloqueio do usuario sobrevive a uma atualizacao, e falha no meio nao apaga nada
        b.bloquear("9", false); Listas.entrarEAtualizar(c, conta(), m -> { }); assertFalse(b.bloqueada("9"));
        quebrado = true; try { Listas.entrarEAtualizar(c, conta(), m -> { }); } catch (Rede.Falha e) { } assertFalse(b.canais(Banco.TODOS, null, true).isEmpty()); assertEquals(2, b.canais(Banco.FAVORITOS, null, true).size());
    }
    @Test public void m3u() throws Exception {
        List<Canal.Categoria> k = new ArrayList<>(); List<Canal> l = new ArrayList<>();
        String g = Listas.m3u(new BufferedReader(new StringReader("\uFEFF#EXTM3U url-tvg=\"https://g/x.xml\"\n#EXTINF:-1 tvg-id=\"a\" tvg-logo=\"https://i/a.png\" group-title=\"Abertos, SP\",Canal, com vírgula\n#EXTVLCOPT:x\nhttps://s/1.ts\n#EXTINF:-1,Sem grupo\nhttps://s/2.m3u8\n#EXTINF:-1 group-title=\"Filmes\",F\nhttps://s/movie/u/p/3.mp4\n#EXTINF:-1,Sem grupo\nhttps://s/4.ts\n")), k, l);
        assertEquals("https://g/x.xml", g); assertEquals(3, l.size()); assertEquals("Canal, com vírgula", l.get(0).nome); assertEquals("a", l.get(0).epg); assertEquals(2, k.size()); assertNotEquals(l.get(1).id, l.get(2).id);
        try { Listas.m3u(new BufferedReader(new StringReader("<html>")), k, l); fail(); } catch (Rede.Falha e) { }
    }
    @Test public void horaDoGuia() { assertEquals(Instant.parse("2026-12-23T16:00:01Z").toEpochMilli(), Listas.hora("20261223130001 -0300", java.time.ZoneOffset.UTC)); assertEquals(0, Listas.hora("lixo", java.time.ZoneOffset.UTC)); assertEquals(0, Listas.hora(null, java.time.ZoneOffset.UTC)); }
    @Test public void pinTravaDepoisDe5Erros() {
        Cofre f = new Cofre(c); f.definirPin("1234"); long t = 1_000_000_000L; assertTrue(f.conferirPin("1234", t));
        for (int i = 0; i < 5; i++) assertFalse(f.conferirPin("0000", t)); assertFalse("travado", f.conferirPin("1234", t + 1000)); assertTrue(f.conferirPin("1234", t + 301_000));
        assertFalse(f.p.getAll().toString().contains("1234"));
    }

    // ---- telas ----
    void esperar() throws Exception { for (int i = 0; i < 25; i++) { Thread.sleep(40); shadowOf(Looper.getMainLooper()).idleFor(60, TimeUnit.MILLISECONDS); } }
    void foto(View v, String nome) throws Exception {
        v.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 1280, 720);
        Bitmap b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888); v.draw(new Canvas(b)); new File("/tmp/telas").mkdirs(); try (FileOutputStream o = new FileOutputStream("/tmp/telas/" + nome + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }
    void tecla(android.app.Activity a, int k) throws Exception { a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, k)); a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, k)); shadowOf(Looper.getMainLooper()).idle(); }
    @Test public void navegacaoPeloControle() throws Exception {
        conta().salvar(new Cofre(c)); Listas.entrarEAtualizar(c, conta(), m -> { }); Listas.atualizarGuia(c, conta());
        ActivityController<Principal> ac = Robolectric.buildActivity(Principal.class).setup(); Principal p = ac.get(); esperar();
        assertEquals("busca+fav+todos+4+ajustes", 8, p.cats.size()); assertEquals(40, p.canais.size()); assertTrue(p.listaCat.hasFocus());
        tecla(p, KeyEvent.KEYCODE_DPAD_RIGHT); assertTrue(p.listaCan.hasFocus());
        tecla(p, KeyEvent.KEYCODE_DPAD_DOWN); tecla(p, KeyEvent.KEYCODE_DPAD_DOWN); assertEquals(2, p.listaCan.getSelectedItemPosition());
        tecla(p, KeyEvent.KEYCODE_PROG_GREEN); esperar(); assertEquals(1, Banco.de(c).canais(Banco.FAVORITOS, null, false).size()); foto(p.raiz, "1_navegador");
        tecla(p, KeyEvent.KEYCODE_DPAD_CENTER); assertEquals("102", p.tocando.id); assertFalse(p.cheia); esperar(); foto(p.raiz, "2_tocando");
        assertTrue("pediu o canal ao servidor", pedidos.stream().anyMatch(u -> u.startsWith("/live/joao/s%26nha/102.")));
        tecla(p, KeyEvent.KEYCODE_DPAD_CENTER); assertTrue(p.cheia); foto(p.raiz, "3_cheia");
        tecla(p, KeyEvent.KEYCODE_CHANNEL_UP); assertEquals("103", p.tocando.id); tecla(p, KeyEvent.KEYCODE_2); tecla(p, KeyEvent.KEYCODE_0); shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS); assertEquals("119", p.tocando.id);
        tecla(p, KeyEvent.KEYCODE_BACK); assertFalse(p.cheia); assertTrue(p.listaCan.hasFocus()); assertEquals(19, p.listaCan.getSelectedItemPosition());
        tecla(p, KeyEvent.KEYCODE_BACK); assertTrue(p.listaCat.hasFocus());
        // categoria bloqueada nao mostra canais nem depois de sair e voltar
        p.catAtual = "9"; p.carregarCanais(); esperar(); assertEquals(0, p.canais.size()); foto(p.raiz, "4_bloqueada");
        App.liberado = true; p.carregarCanais(); esperar(); assertEquals(1, p.canais.size()); p.fila = p.canais; p.tocar(0);
        ac.pause().stop(); esperar(); assertNull(p.tocador); assertNull(p.tocando); assertEquals(0, p.canais.size()); ac.restart().resume(); esperar(); assertEquals(0, p.canais.size());
        ac.pause().stop().destroy();
    }
    @Test public void telaDeEntrada() throws Exception {
        Entrar e = Robolectric.buildActivity(Entrar.class).setup().get(); esperar(); foto(e.findViewById(android.R.id.content), "0_entrar");
        e.servidor.setText(base); e.usuario.setText("joao"); e.senha.setText("s&nha"); e.entrar(true); esperar(); assertNotNull(e.recado.getText().toString(), shadowOf(e).getNextStartedActivity()); assertNotNull(Conta.carregar(new Cofre(c)));
    }
}
