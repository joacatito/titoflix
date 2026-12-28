package ch.tito.titoflix.dados;

import static org.junit.Assert.*;

import org.junit.Test;

/** Decisoes do Banco que nao precisam de Android. */
public class BancoRegrasTeste {
    static final long MIN = 60000;

    @Test
    public void quandoUmVideoTerminou() {
        assertFalse("sem duracao, nunca", Banco.terminou(5 * MIN, 0));
        assertFalse(Banco.terminou(50 * MIN, 100 * MIN));
        assertTrue("95%", Banco.terminou(95 * MIN, 100 * MIN));
        assertTrue("falta menos de 1 min num video longo", Banco.terminou(11 * MIN + 1, 12 * MIN));
        assertFalse("video curto so pelos 95%", Banco.terminou(4 * MIN + 1, 5 * MIN));
        assertTrue("marcado a mao", Banco.terminou(1, 1));
    }

    @Test
    public void reconheceCategoriaAdulta() {
        for (String s :
                new String[] {
                    "ADULTOS | XXX",
                    "Adulto",
                    "+18",
                    "18+",
                    "+ 18",
                    "Canais 18 +",
                    "Pornô",
                    "Erótico",
                    "Sexy",
                    "HOT"
                }) assertTrue(s, Banco.pareceAdulto(s));
    }

    @Test
    public void naoBloqueiaOQueNaoE() {
        for (String s :
                new String[] {
                    "Infantil",
                    "Hotelaria",
                    "Esportes 2018",
                    "Filmes 1980",
                    "Sessão da Tarde",
                    "Notícias"
                }) assertFalse(s, Banco.pareceAdulto(s));
    }
}
