package ch.tito.titoflix.regra;

import static org.junit.Assert.*;

import org.junit.Test;

public class TituloTeste {
    @Test
    public void tempo() {
        assertEquals("0:00", Titulo.tempo(-1));
        assertEquals("1:05", Titulo.tempo(65_999));
        assertEquals("59:59", Titulo.tempo(3_599_000));
        assertEquals("1:00:00", Titulo.tempo(3_600_000));
    }

    @Test
    public void horaDeOferecerOProximo() {
        long ep = 45 * 60000;
        assertEquals(0, Titulo.paraOProximo(0, ep));
        assertEquals(0, Titulo.paraOProximo(ep - 90001, ep));
        assertEquals(90, Titulo.paraOProximo(ep - 90000, ep));
        assertEquals("5 min: 75 s", 0, Titulo.paraOProximo(300000 - 75001, 300000));
        assertEquals(75, Titulo.paraOProximo(300000 - 75000, 300000));
        assertEquals(1, Titulo.paraOProximo(ep - 1, ep));
        assertEquals("acabou", 0, Titulo.paraOProximo(ep, ep));
        assertEquals("video de 1 min: so os 15 s finais", 0, Titulo.paraOProximo(44000, 60000));
        assertEquals(15, Titulo.paraOProximo(45000, 60000));
        assertEquals("duracao desconhecida", 0, Titulo.paraOProximo(10, Long.MIN_VALUE + 1));
    }

    @Test
    public void tipos() {
        assertFalse(Titulo.ehSerie(Titulo.FILME));
        assertTrue(Titulo.ehSerie(Titulo.SERIE));
        assertTrue(Titulo.ehSerie(Titulo.SERIE_LOCAL));
        assertFalse(Titulo.ehLocal(Titulo.SERIE));
        assertTrue(Titulo.ehLocal(Titulo.FILME_LOCAL));
    }

    @Test
    public void resumoMudaComOQueApareceNaTela() {
        Titulo a = new Titulo(), b = new Titulo();
        a.nome = b.nome = "Filme";
        assertEquals(a.resumo(), b.resumo());
        b.capa = "https://nova.jpg";
        assertNotEquals(a.resumo(), b.resumo());
        b.capa = null;
        b.favorito = true;
        assertEquals("favorito nao vem do servidor", a.resumo(), b.resumo());
    }
}
