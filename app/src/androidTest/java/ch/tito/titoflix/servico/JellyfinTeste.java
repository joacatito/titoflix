package ch.tito.titoflix.servico;

import static ch.tito.titoflix.dados.JellyfinFalso.*;

import static org.junit.Assert.*;

import ch.tito.titoflix.dados.*;
import ch.tito.titoflix.regra.*;

import org.json.JSONObject;
import org.junit.*;

import java.util.*;
import java.util.concurrent.atomic.*;

/** TitoFlix Local contra um Jellyfin falso, do pareamento ao aviso de posicao. */
public class JellyfinTeste extends Cenario {
    JellyfinFalso f;
    Servidor j;

    @Before
    public void ligar() throws Exception {
        f = new JellyfinFalso();
        j = f.j;
    }

    @After
    public void desligar() {
        f.fechar();
    }

    /** Pareia e espera a primeira leitura do acervo. */
    void parear() throws Exception {
        f.parear(c);
        assertNull(Local.erro);
    }

    @Test
    public void pareiaSoDepoisDeAprovado() throws Exception {
        AtomicReference<String> fim = new AtomicReference<>(), codigo = new AtomicReference<>();
        Local.parear(c, j.base(), pareamento(fim, codigo));
        ate("perguntar 2 vezes", () -> j.quantos("GET", "/QuickConnect/Connect") >= 2);
        assertEquals("123456", codigo.get());
        assertFalse(Local.ligado(new Cofre(c)));
        this.f.aprovado = true;
        ate("parear", () -> fim.get() != null);
        assertEquals("pronto", fim.get());
        assertFalse("o acesso fica cifrado", new Cofre(c).p.getAll().toString().contains(TOKEN));
        assertEquals("Tito", Local.de(new Cofre(c)).nome);
    }

    @Test
    public void explicaQuandoNaoDaParaParear() throws Exception {
        this.f.quickConnectDesligado = true;
        AtomicReference<String> fim = new AtomicReference<>();
        Local.parear(c, j.base(), pareamento(fim, new AtomicReference<>()));
        ate("falhar", () -> fim.get() != null);
        assertTrue(fim.get(), fim.get().contains("Quick Connect está desligado"));
        fim.set(null);
        Local.parear(c, "http://93.184.216.34", pareamento(fim, new AtomicReference<>()));
        ate("recusar http na internet", () -> fim.get() != null);
        assertTrue(fim.get(), fim.get().contains("https"));
    }

    @Test
    public void acervoEAndamentoVemDoServidor() throws Exception {
        parear();
        assertEquals("musica fica de fora", 1, b.categorias(3).size());
        Titulo f = b.titulo(3, Local.id(FILME));
        assertEquals("Farol Antigo", f.nome);
        assertEquals("1999", f.ano);
        assertTrue(f.favorito);
        assertEquals(42, b.tmdbLocal(f.id));
        assertEquals(Titulo.SERIE_LOCAL, b.tipoDe(3, Local.id(SERIE)));
        Titulo.Retomada r = b.continuar(10, false).get(0);
        assertEquals("Vila Clara", r.titulo.nome);
        assertEquals(300000, r.pos);
        List<Titulo.Episodio> l = Local.de(new Cofre(c)).episodios(b, Local.id(SERIE));
        assertEquals("Um", l.get(0).nome);
        assertArrayEquals(new long[] {1, 1}, b.vistos(4, Local.id(SERIE)).get(Local.id(EP2)));
    }

    @Test
    public void fonteDoVideo() throws Exception {
        parear();
        Local s = Local.de(new Cofre(c));
        Local.Fonte f = s.fonte(b, Local.id(FILME));
        assertTrue(Local.copiavel(f));
        assertEquals("so legenda de texto", 1, f.legendas.size());
        assertTrue(f.legendas.get(0).fora);
        assertTrue(s.direto(f).contains("static=true"));
        assertTrue("o ExoPlayer falha com fMP4", s.soAudio(f).contains("segmentContainer=ts"));
        for (String u :
                new String[] {s.direto(f), s.soAudio(f), s.urlLegenda(f, f.legendas.get(0))})
            assertFalse("o acesso nunca vai no endereco", u.contains(TOKEN));
    }

    @Test
    public void avisaOServidor() throws Exception {
        parear();
        Local.Fonte f = Local.de(new Cofre(c)).fonte(b, Local.id(FILME));
        Local.relatar(c, f, "/Stopped", 90000, false, true);
        Local.favoritar(c, Local.id(FILME), false);
        Local.marcar(c, Local.id(EP1), true);
        esperarFilas();
        Servidor.Pedido p =
                j.pedidos.stream()
                        .filter(x -> x.caminho.equals("/Sessions/Playing/Stopped"))
                        .findFirst()
                        .get();
        assertEquals(900000000L, new JSONObject(p.corpo).getLong("PositionTicks"));
        assertEquals("para a conversao no Pi", 1, j.quantos("DELETE", "/Videos/ActiveEncodings"));
        assertEquals(1, j.quantos("DELETE", "/UserFavoriteItems/" + FILME));
        assertEquals(1, j.quantos("POST", "/UserPlayedItems/" + EP1));
    }

    @Test
    public void tiradoDeContinuarNaoVolta() throws Exception {
        parear();
        Local.tirar(c, b.retomada(4, Local.id(SERIE)));
        Local.atualizar(c, true);
        esperarFilas();
        assertEquals(0, b.continuar(10, true).size());
        Local.devolver(c, Local.id(SERIE));
        Local.atualizar(c, true);
        esperarFilas();
        assertEquals("abriu de novo: volta", 1, b.continuar(10, true).size());
    }

    @Test
    public void servidorForaDoArMantemACopia() throws Exception {
        parear();
        this.f.foraDoAr = true;
        Local.atualizar(c, true);
        esperarFilas();
        assertTrue(Local.erro, Local.erro.contains("fora do ar"));
        assertEquals(2, b.ids(3, Banco.TODOS, null, true, 0).length);
        this.f.foraDoAr = false;
        this.f.expulso = true;
        Local.atualizar(c, true);
        esperarFilas();
        assertTrue(Local.erro, Local.erro.contains("Conecte de novo"));
    }

    @Test
    public void desconectarApagaSoOLocal() throws Exception {
        Listas.entrarEAtualizar(c, conta(), m -> {});
        parear();
        Local.desconectar(c);
        esperarFilas();
        assertFalse(Local.ligado(new Cofre(c)));
        assertEquals(1, j.quantos("POST", "/Sessions/Logout"));
        assertEquals(0, b.contar("titulo", "tipo IN (3,4)"));
        assertEquals(41, b.canais(Banco.TODOS, null, true).size());
    }
}
