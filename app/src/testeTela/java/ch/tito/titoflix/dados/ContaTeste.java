package ch.tito.titoflix.dados;

import static org.junit.Assert.*;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class ContaTeste extends Cenario {
    @Test
    public void contaAceitaFormatosComuns() {
        Conta k = Conta.criar("servidor.tv", "u", "p");
        assertEquals("https://servidor.tv", k.servidor);
        assertFalse(k.usaHttp());
        assertEquals(
                "https://a.tv:8443",
                Conta.criar("https://a.tv:8443/player_api.php", "u", "p").servidor);
        k = Conta.criar("https://a.tv/get.php?username=x&password=y%26z&type=m3u_plus", "", "");
        assertFalse(k.ehM3u());
        assertEquals("y&z", k.senha);
        assertTrue(Conta.criar("https://a.tv/lista.m3u", "", "").ehM3u());
        assertTrue(Conta.criar("http://a.tv", "u", "p").usaHttp());
        for (String ruim : new String[] {"", "ftp://x"})
            try {
                Conta.criar(ruim, "u", "p");
                fail();
            } catch (IllegalArgumentException e) {
            }
    }

    @Test
    public void loginGuardadoCifrado() throws Exception {
        Cofre f = new Cofre(c);
        conta().salvar(f);
        assertFalse(f.p.getAll().toString().contains("nha"));
        assertEquals("s&nha", Conta.carregar(f).senha);
    }

    @Test
    public void pinTravaDepoisDe5Erros() {
        Cofre f = new Cofre(c);
        f.definirPin("1234");
        long t = 1_000_000_000L;
        assertTrue(f.conferirPin("1234", t));
        for (int i = 0; i < 5; i++) assertFalse(f.conferirPin("0000", t));
        assertFalse("travado", f.conferirPin("1234", t + 1000));
        assertTrue(f.conferirPin("1234", t + 301_000));
        assertFalse(f.p.getAll().toString().contains("1234"));
    }
}
