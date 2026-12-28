package ch.tito.titoflix.servico;

import static org.junit.Assert.*;

import ch.tito.titoflix.dados.*;
import ch.tito.titoflix.regra.*;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.*;
import java.time.Instant;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
public class ListasTeste extends Cenario {
    @Test
    public void recusaHttpSemPermissao() throws Exception {
        Conta k = conta();
        k.semCripto = false;
        try {
            Listas.entrarEAtualizar(c, k, m -> {});
            fail();
        } catch (Rede.Falha e) {
            assertTrue(e.getMessage().contains("sem criptografia"));
        }
        assertEquals("nada pode ter sido enviado", 0, pedidos.size());
    }

    @Test
    public void senhaErradaNaoVazaNaMensagem() throws Exception {
        Conta k = Conta.criar(base, "joao", "segredo");
        k.semCripto = true;
        try {
            Listas.entrarEAtualizar(c, k, m -> {});
            fail();
        } catch (Rede.Falha e) {
            assertEquals("Usuário ou senha incorretos.", e.getMessage());
        }
        desligar();
        try {
            Listas.entrarEAtualizar(c, k, m -> {});
            fail();
        } catch (Rede.Falha e) {
            assertFalse(e.getMessage().contains("segredo"));
        }
    }

    @Test
    public void listasGuiaEBloqueio() throws Exception {
        Listas.entrarEAtualizar(c, conta(), m -> {});
        Listas.atualizarGuia(c, conta());
        Banco b = Banco.de(c);
        assertEquals(4, b.categorias().size());
        assertTrue(b.bloqueada("9"));
        assertFalse(b.bloqueada("1"));
        assertEquals(40, b.canais(Banco.TODOS, null, false).size());
        assertEquals(41, b.canais(Banco.TODOS, null, true).size());
        assertEquals(0, b.canais(Banco.TODOS, "proibido", false).size());
        assertEquals(4, b.canais(Banco.TODOS, "NOTICIA", false).size());
        b.favoritar("999", true);
        b.favoritar("105", true);
        assertEquals(1, b.canais(Banco.FAVORITOS, null, false).size());
        long agora = System.currentTimeMillis();
        List<Canal.Programa> p = b.programas("c0", agora, 3);
        assertEquals(3, p.size());
        assertTrue(p.get(0).inicio <= agora && p.get(0).fim > agora);
        // desbloqueio do usuario sobrevive a uma atualizacao, e falha no meio nao apaga nada
        b.bloquear("9", false);
        Listas.entrarEAtualizar(c, conta(), m -> {});
        assertFalse(b.bloqueada("9"));
        quebrado = true;
        try {
            Listas.entrarEAtualizar(c, conta(), m -> {});
        } catch (Rede.Falha e) {
        }
        assertFalse(b.canais(Banco.TODOS, null, true).isEmpty());
        assertEquals(2, b.canais(Banco.FAVORITOS, null, true).size());
    }

    @Test
    public void m3u() throws Exception {
        List<Canal.Categoria> k = new ArrayList<>();
        List<Canal> l = new ArrayList<>();
        String g =
                Listas.m3u(
                        new BufferedReader(
                                new StringReader(
                                        "\uFEFF#EXTM3U url-tvg=\"https://g/x.xml\"\n"
                                            + "#EXTINF:-1 tvg-id=\"a\" tvg-logo=\"https://i/a.png\""
                                            + " group-title=\"Abertos, SP\",Canal, com vírgula\n"
                                            + "#EXTVLCOPT:x\n"
                                            + "https://s/1.ts\n"
                                            + "#EXTINF:-1,Sem grupo\n"
                                            + "https://s/2.m3u8\n"
                                            + "#EXTINF:-1 group-title=\"Filmes\",F\n"
                                            + "https://s/movie/u/p/3.mp4\n"
                                            + "#EXTINF:-1,Sem grupo\n"
                                            + "https://s/4.ts\n")),
                        k,
                        l);
        assertEquals("https://g/x.xml", g);
        assertEquals(3, l.size());
        assertEquals("Canal, com vírgula", l.get(0).nome);
        assertEquals("a", l.get(0).epg);
        assertEquals(2, k.size());
        assertNotEquals(l.get(1).id, l.get(2).id);
        try {
            Listas.m3u(new BufferedReader(new StringReader("<html>")), k, l);
            fail();
        } catch (Rede.Falha e) {
        }
    }

    @Test
    public void horaDoGuia() {
        assertEquals(
                Instant.parse("2026-12-23T16:00:01Z").toEpochMilli(),
                Listas.hora("20261223130001 -0300", java.time.ZoneOffset.UTC));
        assertEquals(0, Listas.hora("lixo", java.time.ZoneOffset.UTC));
        assertEquals(0, Listas.hora(null, java.time.ZoneOffset.UTC));
    }
}
