package ch.tito.titoflix.servico;

import static org.junit.Assert.*;

import ch.tito.titoflix.regra.*;

import org.junit.Test;

import java.io.*;
import java.util.*;

/** Entradas hostis: nao podem derrubar o app nem escapar para fora da rede. */
public class Seguranca {
    @Test
    public void legendaComNumeroGiganteNaoDerruba() {
        assertEquals(
                0,
                Srt.ler(
                                "1\n"
                                        + "99999999999999999999999:00:01,000 -->"
                                        + " 99999999999999999999999:00:02,000x\n")
                        .falas());
        Srt s = Srt.ler("1\n00:00:01,000 --> 00:00:02,000\nOi\n");
        assertEquals("Oi", s.em(1500));
    }

    @Test
    public void listaSoAceitaHttp() throws Exception {
        List<Canal.Categoria> k = new ArrayList<>();
        List<Canal> c = new ArrayList<>();
        Listas.m3u(
                new BufferedReader(
                        new StringReader(
                                "#EXTM3U\n"
                                        + "#EXTINF:-1,A\n"
                                        + "file:///data/data/x\n"
                                        + "#EXTINF:-1,B\n"
                                        + "content://x/y\n"
                                        + "#EXTINF:-1,C\n"
                                        + "HTTPS://a.b/c.ts\n")),
                k,
                c);
        assertEquals(1, c.size());
        assertEquals("C", c.get(0).nome);
    }

    /** Textos montados para travar expressoes regulares: cada um tem de terminar logo. */
    @Test(timeout = 5000)
    public void textoHostilNaoTrava() throws Exception {
        String muito = String.join("", Collections.nCopies(200000, "-")),
                tag = String.join("", Collections.nCopies(60000, "<b")),
                par = String.join("", Collections.nCopies(60000, "("));
        Listas.m3u(
                new BufferedReader(
                        new StringReader(
                                "#EXTM3U "
                                        + muito
                                        + "\n#EXTINF:-1 "
                                        + muito
                                        + ",A\nhttp://a/b.ts\n")),
                new ArrayList<>(),
                new ArrayList<>());
        Srt.ler("1\n00:00:01,000 --> 00:00:02,000\n" + tag + "\n");
        Nome.chave(par);
    }

    @Test
    public void limpezaContinuaIgual() {
        assertEquals("discoveryworld", Nome.chave("Discovery World FHD [H265]"));
        assertEquals("adultswim", Nome.chave("Adult Swim (Alt) HD"));
        assertEquals(
                "Oi tudo",
                Srt.ler(
                                "1\n"
                                        + "00:00:01,000 --> 00:00:02,000\n"
                                        + "<font color=\"#fff\">Oi</font> {\\an8}<i>tudo</i>\n")
                        .em(1500));
    }
}
