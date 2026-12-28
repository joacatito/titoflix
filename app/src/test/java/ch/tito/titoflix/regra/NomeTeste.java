package ch.tito.titoflix.regra;

import static org.junit.Assert.*;

import org.junit.Test;

public class NomeTeste {
    static void casam(String... nomes) {
        for (String n : nomes) assertEquals(n, Nome.chave(nomes[0]), Nome.chave(n));
    }

    @Test
    public void versoesDoMesmoCanalCasam() {
        casam(
                "Discovery World",
                "DISCOVERY WORLD SD",
                "Discovery World FHD [H265]",
                "Discovery World 4K (Alt)",
                "BR Discovery World HD");
        casam("Notícias 24h", "NOTICIAS 24H HD");
        casam("A&E", "A e E");
        casam("Telecine Ação", "telecine acao fhd hevc", "Telecine Ação [H.265]");
    }

    @Test
    public void canaisDiferentesNaoCasam() {
        assertNotEquals(Nome.chave("HBO"), Nome.chave("HBO+"));
        assertNotEquals(Nome.chave("HBO 2"), Nome.chave("HBO"));
        assertNotEquals(Nome.chave("ESPN"), Nome.chave("ESPN 4"));
        assertNotEquals(Nome.chave("Canal Um"), Nome.chave("Canal Dois"));
    }

    @Test
    public void nuncaFicaVazia() {
        assertEquals("hd", Nome.chave("HD"));
        assertFalse(Nome.chave("[4K]").isEmpty());
        assertEquals("", Nome.chave(""));
    }

    @Test
    public void buscaIgnoraAcentoECaixa() {
        assertEquals("sao paulo", Nome.simples("São Paulo"));
        assertEquals("coracao de aco", Nome.simples("CORAÇÃO de Aço"));
    }
}
