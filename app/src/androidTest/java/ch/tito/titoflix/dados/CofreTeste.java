package ch.tito.titoflix.dados;

import static org.junit.Assert.*;

import org.junit.Test;

/** Cifra com o Keystore de verdade e trava do PIN. */
public class CofreTeste extends Cenario {
    @Test
    public void loginVoltaIgualEFicaCifrado() throws Exception {
        Cofre f = new Cofre(c);
        conta().salvar(f);
        Conta k = Conta.carregar(new Cofre(c));
        assertEquals(USUARIO, k.usuario);
        assertEquals(SENHA, k.senha);
        assertTrue(k.semCripto);
        String tudo = f.p.getAll().toString();
        assertFalse(tudo.contains("nha") || tudo.contains(USUARIO));
    }

    @Test
    public void mesmoTextoNuncaCifraIgual() throws Exception {
        Cofre f = new Cofre(c);
        f.guardar("a", "igual");
        f.guardar("b", "igual");
        assertNotEquals(f.p.getString("a", ""), f.p.getString("b", ""));
    }

    @Test
    public void dadoAdulteradoNaoAbreNemDerruba() throws Exception {
        Cofre f = new Cofre(c);
        conta().salvar(f);
        String v = f.p.getString("conta", "");
        f.p.edit().putString("conta", v.substring(0, v.length() - 6) + "AAAA==").commit();
        assertNull(Conta.carregar(f));
        f.p.edit().putString("conta", "lixo").commit();
        assertNull(Conta.carregar(f));
    }

    @Test
    public void pinTravaDepoisDe5Erros() {
        Cofre f = new Cofre(c);
        assertFalse(f.temPin());
        f.definirPin("1234");
        assertTrue(f.temPin());
        long t = 1_000_000_000L;
        assertTrue(f.conferirPin("1234", t));
        for (int i = 0; i < 4; i++) assertFalse(f.conferirPin("0000", t));
        assertTrue("4 erros ainda deixam", f.conferirPin("1234", t));
        for (int i = 0; i < 5; i++) assertFalse(f.conferirPin("0000", t));
        assertFalse("travado mesmo com o PIN certo", f.conferirPin("1234", t + 1000));
        assertFalse("voltar o relogio nao destrava", f.conferirPin("1234", t - 86400000));
        assertEquals(299, f.espera(t + 1000));
        assertTrue(f.conferirPin("1234", t + 301_000));
        assertFalse(f.p.getString("pin", "").contains("1234"));
    }

    @Test
    public void pinTortoNaoConta() {
        Cofre f = new Cofre(c);
        f.definirPin("1234");
        for (String x : new String[] {null, "", "123", "12345", "abcd"})
            assertFalse(f.conferirPin(x, 1));
        assertEquals(0, f.p.getInt("erros", -1));
    }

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
        for (String ruim : new String[] {"", "ftp://x", "file:///sdcard/x"})
            try {
                Conta.criar(ruim, "u", "p");
                fail(ruim);
            } catch (IllegalArgumentException e) {
                assertNotNull(e.getMessage());
            }
    }

    @Test
    public void enderecosDeVideo() {
        Conta k = Conta.criar("https://a.tv", "jo ao", "s/&");
        assertEquals("https://a.tv/live/jo%20ao/s%2F%26/7.ts", k.aoVivo("7", false));
        assertEquals("https://a.tv/movie/jo%20ao/s%2F%26/7.mkv", k.video(1, 7, "mkv"));
        assertEquals(
                "extensao torta nao entra no endereco",
                "https://a.tv/series/jo%20ao/s%2F%26/7.mp4",
                k.video(2, 7, "../x"));
    }
}
