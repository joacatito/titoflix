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
