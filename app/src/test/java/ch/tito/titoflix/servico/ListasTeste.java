package ch.tito.titoflix.servico;

import static org.junit.Assert.*;

import ch.tito.titoflix.regra.Canal;

import org.junit.Test;

import java.io.*;
import java.time.*;
import java.util.*;

public class ListasTeste {
    final List<Canal.Categoria> k = new ArrayList<>();
    final List<Canal> l = new ArrayList<>();

    String ler(String... linhas) throws IOException {
        return Listas.m3u(new BufferedReader(new StringReader(String.join("\n", linhas))), k, l);
    }

    @Test
    public void m3uCompleta() throws Exception {
        String guia =
                ler(
                        "\uFEFF#EXTM3U url-tvg=\"https://g/x.xml,https://g/y.xml\"",
                        "#EXTINF:-1 tvg-id=\"a\" tvg-logo=\"https://i/a.png\""
                                + " group-title=\"Abertos, SP\",Canal, com vírgula",
                        "#EXTVLCOPT:x",
                        "https://s/1.ts",
                        "#EXTINF:-1,Sem grupo",
                        "https://s/2.m3u8",
                        "#EXTINF:-1 group-title=\"Filmes\",F",
                        "https://s/movie/u/p/3.mp4",
                        "#EXTINF:-1,Sem grupo",
                        "https://s/4.ts");
        assertEquals("https://g/x.xml", guia);
        assertEquals("filme nao entra em TV ao vivo", 3, l.size());
        assertEquals("Canal, com vírgula", l.get(0).nome);
        assertEquals("a", l.get(0).epg);
        assertEquals("https://i/a.png", l.get(0).icone);
        assertEquals(2, k.size());
        assertNotEquals("nomes repetidos tem ids diferentes", l.get(1).id, l.get(2).id);
    }

    @Test
    public void favoritoSobreviveATrocaDeLink() throws Exception {
        ler("#EXTM3U", "#EXTINF:-1 group-title=\"G\",A", "https://velho/1.ts");
        String antes = l.get(0).id;
        l.clear();
        k.clear();
        ler("#EXTM3U", "#EXTINF:-1 group-title=\"G\",A", "https://novo/999.ts");
        assertEquals(antes, l.get(0).id);
    }

    @Test
    public void grupoPorExtgrp() throws Exception {
        ler("#EXTM3U", "#EXTINF:-1,A", "#EXTGRP:Esportes", "https://s/1.ts");
        assertEquals("Esportes", k.get(0).nome);
    }

    @Test
    public void paginaDeErroNaoELista() throws Exception {
        try {
            ler("<html>", "erro");
            fail();
        } catch (Rede.Falha e) {
            assertTrue(e.getMessage().contains("M3U"));
        }
    }

    @Test
    public void horaDoGuia() {
        ZoneId sp = ZoneId.of("America/Sao_Paulo");
        assertEquals(
                em("2026-12-23T16:00:01Z"), Listas.hora("20261223130001 -0300", ZoneOffset.UTC));
        assertEquals(
                "o fuso escrito vence",
                em("2026-12-23T16:00:01Z"),
                Listas.hora("20261223130001 -03:00", ZoneId.of("Asia/Tokyo")));
        assertEquals(
                "sem fuso, vale o do servidor",
                em("2026-12-23T16:00:00Z"),
                Listas.hora("20261223130000", sp));
        assertEquals(em("2026-12-23T13:00:00Z"), Listas.hora("20261223130000 UTC", sp));
        assertEquals(
                "sem segundos",
                em("2026-12-23T13:05:00Z"),
                Listas.hora("202612231305 +0000", sp) - 0);
        for (String ruim : new String[] {null, "", "lixo", "20261399000000"})
            assertEquals(0, Listas.hora(ruim, ZoneOffset.UTC));
    }

    static long em(String s) {
        return Instant.parse(s).toEpochMilli();
    }

    @Test
    public void fusoDesconhecidoViraUtc() {
        assertEquals(ZoneOffset.UTC, Listas.zona("Marte/Base"));
        assertEquals(ZoneOffset.UTC, Listas.zona(null));
        assertEquals(ZoneId.of("Europe/Zurich"), Listas.zona("Europe/Zurich"));
    }
}
