package ch.tito.titoflix.servico;

import static org.junit.Assert.*;

import org.junit.Test;

import java.nio.charset.*;

/** Limpeza de nomes e leitura de texto que vem de fora. */
public class TextosTeste {
    @Test
    public void nomeDoEpisodio() {
        assertEquals("O Retorno", Catalogo.limpo("Nome da Serie - S01E05 - O Retorno", 5));
        assertEquals("O Retorno", Catalogo.limpo("Nome S1 E5: O Retorno", 5));
        assertEquals("Episódio 5", Catalogo.limpo("Nome da Serie S01E05", 5));
        assertEquals("Episódio 5", Catalogo.limpo("Episode 5", 5));
        assertEquals("Episódio 5", Catalogo.limpo(null, 5));
        assertEquals("Piloto", Catalogo.limpo("Piloto", 1));
    }

    @Test
    public void numeroLargoOuTorto() {
        assertEquals(12, Catalogo.longo("12"));
        assertEquals(12, Catalogo.longo("12.0"));
        for (String s : new String[] {null, "", "abc"}) assertEquals(0, Catalogo.longo(s));
    }

    @Test
    public void tituloParaBuscarLegenda() {
        assertEquals("Cidade Azul", Legendas.limpar("Cidade Azul (2019) [Dublado] 4K"));
        assertEquals("Cidade Azul", Legendas.limpar("| Cidade Azul - Legendado |"));
        assertEquals("palavra parecida fica", "Dualidade", Legendas.limpar("Dualidade"));
        assertEquals("2019", Legendas.ano(null, "Cidade Azul (2019)"));
        assertEquals("2020", Legendas.ano("2020-05-01", "Cidade Azul (2019)"));
        assertNull(Legendas.ano("", "Cidade 2019"));
    }

    @Test
    public void legendaEmQualquerCodificacao() {
        String s = "Ação, coração";
        assertEquals(s, Legendas.texto(s.getBytes(StandardCharsets.UTF_8)));
        assertEquals(
                "sem o BOM", s, Legendas.texto(("\uFEFF" + s).getBytes(StandardCharsets.UTF_8)));
        assertEquals(s, Legendas.texto(s.getBytes(Charset.forName("windows-1252"))));
        assertEquals(s, Legendas.texto(s.getBytes(StandardCharsets.UTF_16)));
        assertEquals("", Legendas.texto(new byte[0]));
    }

    @Test
    public void idDoJellyfin() {
        long a = Local.id("ffffffffffffffff0000000000000001");
        assertTrue("nunca negativo", a > 0);
        assertEquals(
                "com ou sem hifens",
                Local.id("0123456789abcdef0123456789abcdef"),
                Local.id("01234567-89ab-cdef-0123-456789abcdef"));
    }

    @Test
    public void leituraTemLimite() throws Exception {
        assertEquals(100, Rede.ler(new java.io.ByteArrayInputStream(new byte[100]), 100).length);
        try {
            Rede.ler(new java.io.ByteArrayInputStream(new byte[101]), 100);
            fail();
        } catch (Rede.Falha e) {
            assertTrue(e.getMessage().contains("grande"));
        }
    }
}
