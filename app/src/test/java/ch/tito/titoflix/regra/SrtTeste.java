package ch.tito.titoflix.regra;

import static org.junit.Assert.*;

import org.junit.Test;

public class SrtTeste {
    static final String DUAS =
            "1\n"
                    + "00:00:01,000 --> 00:00:02,000\n"
                    + "Primeira\n\n"
                    + "2\n"
                    + "00:00:03,500 --> 00:00:05,000\n"
                    + "Segunda\n"
                    + "linha\n";

    @Test
    public void mostraSoNoIntervalo() {
        Srt s = Srt.ler(DUAS);
        assertEquals(2, s.falas());
        assertEquals("", s.em(0));
        assertEquals("", s.em(999));
        assertEquals("Primeira", s.em(1000));
        assertEquals("Primeira", s.em(1999));
        assertEquals("o fim nao entra", "", s.em(2000));
        assertEquals("", s.em(3000));
        assertEquals("Segunda\nlinha", s.em(4000));
        assertEquals("", s.em(5000));
        assertEquals("", s.em(Long.MAX_VALUE));
        assertEquals("", s.em(-5000));
    }

    @Test
    public void aceitaFormatosTortos() {
        assertEquals(
                "BOM e CRLF",
                "Oi",
                Srt.ler("\uFEFF1\r\n00:00:01,000 --> 00:00:02,000\r\nOi\r\n").em(1500));
        assertEquals(
                "ponto no lugar da virgula",
                "Oi",
                Srt.ler("00:00:01.000 --> 00:00:02.000\nOi").em(1500));
        assertEquals("sem hora", "Oi", Srt.ler("00:01,000 --> 00:02,000\nOi").em(1500));
        assertEquals(
                "milesimos curtos: ,5 vale meio segundo",
                "Oi",
                Srt.ler("00:00:01,5 --> 00:00:02,0\nOi").em(1600));
        assertEquals("", Srt.ler("00:00:01,5 --> 00:00:02,0\nOi").em(1400));
        assertEquals(0, Srt.ler("").falas());
        assertEquals(0, Srt.ler("<html>erro</html>").falas());
    }

    @Test
    public void blocosColadosNaoMostramONumero() {
        Srt s =
                Srt.ler(
                        "1\n"
                                + "00:00:01,000 --> 00:00:02,000\n"
                                + "Um\n"
                                + "2\n"
                                + "00:00:03,000 --> 00:00:04,000\n"
                                + "Dois\n");
        assertEquals("Um", s.em(1500));
        assertEquals("Dois", s.em(3500));
    }

    @Test
    public void foraDeOrdemESobrepostas() {
        Srt s =
                Srt.ler(
                        "2\n"
                                + "00:00:03,000 --> 00:00:09,000\n"
                                + "B\n\n"
                                + "1\n"
                                + "00:00:01,000 --> 00:00:05,000\n"
                                + "A\n");
        assertEquals("A", s.em(2000));
        assertEquals("A\nB", s.em(4000));
        assertEquals("B", s.em(6000));
    }

    @Test
    public void falaVaziaOuInvertidaSaiFora() {
        assertEquals(0, Srt.ler("1\n00:00:02,000 --> 00:00:01,000\nInvertida\n").falas());
        assertEquals(0, Srt.ler("1\n00:00:01,000 --> 00:00:02,000\n<i></i>\n").falas());
    }
}
