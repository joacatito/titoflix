package ch.tito.titoflix.servico;

import static org.junit.Assert.*;

import ch.tito.titoflix.dados.*;
import ch.tito.titoflix.regra.*;

import org.junit.Test;

import java.util.*;
import java.util.stream.*;

/** Do provedor ate o banco: login, canais, guia, filmes e series. */
public class ProvedorTeste extends Cenario {
    static String erro(Tarefa t) throws Exception {
        try {
            t.fazer();
        } catch (Rede.Falha e) {
            return e.getMessage();
        }
        throw new AssertionError("devia ter falhado");
    }

    interface Tarefa {
        void fazer() throws Exception;
    }

    void entrar() throws Exception {
        Listas.entrarEAtualizar(c, conta(), m -> {});
    }

    @Test
    public void semPermissaoNadaVaiPorHttp() throws Exception {
        Conta k = conta();
        k.semCripto = false;
        assertTrue(erro(() -> Listas.entrarEAtualizar(c, k, m -> {})).contains("sem criptografia"));
        assertEquals("nada pode ter sido enviado", 0, s.pedidos.size());
    }

    @Test
    public void senhaErradaNaoVazaNaMensagem() throws Exception {
        Conta k = Conta.criar(s.base(), USUARIO, "segredo");
        k.semCripto = true;
        assertEquals(
                "Usuário ou senha incorretos.", erro(() -> Listas.entrarEAtualizar(c, k, m -> {})));
        s.fechar();
        String m = erro(() -> Listas.entrarEAtualizar(c, k, x -> {}));
        assertFalse(m, m.contains("segredo") || m.contains(USUARIO) || m.contains("127.0.0.1"));
    }

    @Test
    public void canaisEBusca() throws Exception {
        entrar();
        assertEquals(4, b.categorias().size());
        assertTrue(b.bloqueada("9"));
        assertEquals(40, b.canais(Banco.TODOS, null, false).size());
        assertEquals(41, b.canais(Banco.TODOS, null, true).size());
        assertEquals(4, b.canais(Banco.TODOS, "NOTICIA", false).size());
        assertEquals("America/Sao_Paulo", new Cofre(c).p.getString("fuso", null));
    }

    @Test
    public void servidorQuebradoMantemOQueHavia() throws Exception {
        entrar();
        b.favoritar("105", true);
        quebrado = true;
        erro(this::entrar);
        assertEquals(41, b.canais(Banco.TODOS, null, true).size());
        assertEquals(1, b.canais(Banco.FAVORITOS, null, true).size());
    }

    @Test
    public void guiaCertoFicaComoEsta() throws Exception {
        entrar();
        Listas.atualizarGuia(c, conta());
        long t = System.currentTimeMillis();
        List<Canal.Programa> p = b.programas("c3", t, 3);
        assertEquals(3, p.size());
        assertEquals("e o & chega inteiro", programa(3, 0), p.get(0).titulo);
        assertTrue(p.get(0).inicio <= t && p.get(0).fim > t);
        assertEquals(0, new Cofre(c).p.getLong("guia_auto", -1));
        assertTrue(new Cofre(c).p.getBoolean("guia_ok", false));
    }

    @Test
    public void guiaDeslocadoSeCorrigeSozinho() throws Exception {
        desvioDoGuia = -3;
        entrar();
        Listas.atualizarGuia(c, conta());
        assertEquals(3 * 3600000L, new Cofre(c).p.getLong("guia_auto", 0));
        assertEquals(
                programa(3, 0), b.programas("c3", System.currentTimeMillis(), 1).get(0).titulo);
    }

    @Test
    public void guiaExtraCasaPeloNome() throws Exception {
        long t = System.currentTimeMillis();
        String h = "yyyyMMddHHmmss";
        java.time.format.DateTimeFormatter f =
                java.time.format.DateTimeFormatter.ofPattern(h).withZone(java.time.ZoneOffset.UTC);
        String de = f.format(java.time.Instant.ofEpochMilli(t - 600000)),
                ate = f.format(java.time.Instant.ofEpochMilli(t + 600000));
        String x =
                "<tv><channel id=\"1\"><display-name>Música+ 4 HD</display-name></channel><channel"
                        + " id=\"2\"><display-name>Outro</display-name></channel><programme"
                        + " channel=\"1\" start=\""
                        + de
                        + " +0000\" stop=\""
                        + ate
                        + " +0000\"><title>Show</title><sub-title>Ao vivo</sub-title></programme>"
                        + "<programme channel=\"1\" start=\""
                        + de
                        + " +0000\" stop=\""
                        + ate
                        + " +0000\"><title>Repetido</title></programme>"
                        + "<programme channel=\"2\" start=\""
                        + de
                        + " +0000\" stop=\""
                        + ate
                        + " +0000\"><title>Nao pedi</title></programme></tv>";
        entrar();
        Listas.atualizarGuia(c, conta());
        Map<String, List<String>> faltam = b.semGuia(t);
        List<Canal.ItemGuia> l = new ArrayList<>();
        Map<String, String> r =
                GuiaExtra.ler(
                        new java.io.ByteArrayInputStream(x.getBytes("UTF-8")),
                        "f",
                        faltam.keySet(),
                        t,
                        l);
        assertEquals(Collections.singletonMap(Nome.chave("Música+ 4"), "extra:f:1"), r);
        assertEquals(1, l.size());
        assertEquals("Show: Ao vivo", l.get(0).titulo);
    }

    // ---- filmes e series ----
    long[] filmes(String categoria, boolean liberado) {
        return b.ids(1, categoria, null, liberado, 0);
    }

    @Test
    public void catalogoDeFilmes() throws Exception {
        Catalogo.baixar(b, conta(), Titulo.FILME);
        assertArrayEquals(
                "mais novo primeiro, sem o bloqueado",
                new long[] {3, 2, 1},
                filmes(Banco.TODOS, false));
        assertArrayEquals(new long[] {4, 3, 2, 1}, filmes(Banco.TODOS, true));
        assertArrayEquals("categoria extra tambem vale", new long[] {3, 2}, filmes("11", false));
        assertArrayEquals(new long[] {3}, b.ids(1, Banco.TODOS, "coracao aco", false, 0));
        assertArrayEquals("por nota", new long[] {3, 1, 2}, b.ids(1, Banco.TODOS, null, false, 2));
        assertEquals(7.4, b.titulo(1, 1).nota, 0.001);
    }

    @Test
    public void catalogoAcompanhaOServidor() throws Exception {
        Catalogo.baixar(b, conta(), Titulo.FILME);
        b.favoritar(1, 1, true);
        nomeFilme1 = "Mar Fechado";
        semFilme3 = true;
        Catalogo.baixar(b, conta(), Titulo.FILME);
        assertEquals("Mar Fechado", b.titulo(1, 1).nome);
        assertTrue(b.titulo(1, 1).favorito);
        assertNull("saiu do servidor", b.titulo(1, 3));
        catalogoVazio = true;
        Catalogo.baixar(b, conta(), Titulo.FILME);
        assertEquals("resposta vazia nao apaga nada", 3, filmes(Banco.TODOS, true).length);
    }

    @Test
    public void episodiosEmOrdemNosDoisFormatos() throws Exception {
        List<Titulo.Episodio> l = Catalogo.episodios(conta(), 50);
        assertEquals(
                "511,512,521", l.stream().map(e -> "" + e.id).collect(Collectors.joining(",")));
        assertEquals("Episódio 1", l.get(0).nome);
        assertEquals(60000, l.get(1).duracao);
        assertEquals("A Volta", l.get(2).nome);
        assertEquals(Long.valueOf(777), Catalogo.tmdbSerie.get(50L));
        l = Catalogo.episodios(conta(), 51);
        assertEquals(
                "1x1,1x2,2x1",
                l.stream().map(e -> e.temporada + "x" + e.numero).collect(Collectors.joining(",")));
    }

    @Test
    public void fichaDoFilme() throws Exception {
        Catalogo.Ficha f = Catalogo.filme(conta(), 1);
        assertEquals(60000, f.duracao);
        assertEquals(123, f.tmdb);
        assertEquals("Ana Prado", f.elenco);
    }

    // ---- legendas da internet ----
    static String leg(long id, String idioma, int usos, boolean maquina, int arquivos) {
        StringBuilder f = new StringBuilder();
        for (int i = 0; i < arquivos; i++)
            f.append(i > 0 ? "," : "").append("{\"file_id\":").append(id + i).append("}");
        return "{\"attributes\":{\"language\":\""
                + idioma
                + "\",\"download_count\":"
                + usos
                + ",\"ai_translated\":"
                + maquina
                + ",\"release\":\"r"
                + id
                + "\",\"files\":["
                + f
                + "]}}";
    }

    @Test
    public void legendasEmPortuguesPrimeiro() throws Exception {
        List<Legendas.Leg> l =
                Legendas.interpretar(
                        "{\"data\":["
                                + String.join(
                                        ",",
                                        leg(1, "en", 900, false, 1),
                                        leg(2, "pt-BR", 5, true, 1),
                                        leg(3, "pt-BR", 10, false, 1),
                                        leg(4, "pt-BR", 90, false, 1),
                                        leg(5, "pt-PT", 99, false, 1),
                                        leg(6, "fr", 1, false, 1),
                                        leg(7, "pt-BR", 999, false, 2))
                                + "]}");
        assertEquals("4,3,2,5,1", l.stream().map(x -> "" + x.id).collect(Collectors.joining(",")));
        assertTrue(l.get(2).rotulo.contains("tradução automática"));
        assertEquals(0, Legendas.interpretar("{}").size());
        assertTrue(erro(() -> Legendas.interpretar("<html>")).contains("OpenSubtitles"));
    }
}
