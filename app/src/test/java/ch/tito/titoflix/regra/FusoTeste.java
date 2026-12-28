package ch.tito.titoflix.regra;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class FusoTeste {
    static final long H = 3600000L, BASE = 1_700_000_100_000L / Fuso.QUARTO * Fuso.QUARTO;

    /** Programas "a", "b", "c"... de hora em hora. */
    static List<Fuso.Item> grade(long inicio, String... titulos) {
        List<Fuso.Item> l = new ArrayList<>();
        for (int i = 0; i < titulos.length; i++) l.add(new Fuso.Item(titulos[i], inicio + i * H));
        return l;
    }

    @Test
    public void descobreADiferenca() {
        List<Fuso.Item> certo = grade(BASE, "a", "b", "c", "d");
        assertEquals(Long.valueOf(0), Fuso.canal(certo, certo));
        assertEquals(
                Long.valueOf(3 * H), Fuso.canal(grade(BASE - 3 * H, "a", "b", "c", "d"), certo));
        assertEquals(
                Long.valueOf(-H / 2), Fuso.canal(grade(BASE + H / 2, "A", "B", "C", "D"), certo));
        assertEquals(
                "poucos minutos de atraso nao contam",
                Long.valueOf(0),
                Fuso.canal(grade(BASE + 4 * 60000, "a", "b", "c"), certo));
    }

    @Test
    public void naDuvidaNaoResponde() {
        List<Fuso.Item> certo = grade(BASE, "a", "b", "c");
        assertNull(
                "um titulo so nao prova nada", Fuso.canal(grade(BASE - H, "a", "x", "y"), certo));
        assertNull("nada em comum", Fuso.canal(grade(BASE, "x", "y"), certo));
        assertNull(Fuso.canal(new ArrayList<>(), certo));
        assertNull("longe demais", Fuso.canal(grade(BASE - 20 * H, "a", "b", "c"), certo));
        assertNull(
                "titulo vazio nao casa",
                Fuso.canal(grade(BASE - H, "", "", ""), grade(BASE, "", "", "")));
    }

    @Test
    public void programaRepetidoODiaTodoFicaComoEsta() {
        List<Fuso.Item> igual = grade(BASE, "a", "a", "a", "a");
        Long r = Fuso.canal(igual, igual);
        assertTrue(r == null || r == 0);
    }

    @Test
    public void soCorrigeComMaioriaClara() {
        assertEquals(3 * H, Fuso.decidir(Arrays.asList(3 * H, 3 * H, 3 * H, null)).correcao);
        assertTrue(Fuso.decidir(Arrays.asList(0L, 0L, 0L)).confiavel);
        Fuso.Resultado poucos = Fuso.decidir(Arrays.asList(H, H));
        assertFalse(poucos.confiavel);
        assertEquals(0, poucos.correcao);
        assertEquals("2 de 4 nao basta", 0, Fuso.decidir(Arrays.asList(H, H, 0L, 2 * H)).correcao);
        assertEquals(
                "7 de 10 basta",
                H,
                Fuso.decidir(Arrays.asList(H, H, H, H, H, H, H, 0L, 0L, 0L)).correcao);
        assertFalse(Fuso.decidir(new ArrayList<>()).confiavel);
    }

    @Test
    public void escreveAsHoras() {
        assertEquals("0h", Fuso.horas(0));
        assertEquals("+3h", Fuso.horas(3 * H));
        assertEquals("−1h30", Fuso.horas(-H - H / 2));
        assertEquals("+0h15", Fuso.horas(Fuso.QUARTO));
    }
}
