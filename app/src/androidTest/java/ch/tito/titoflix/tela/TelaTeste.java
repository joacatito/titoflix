package ch.tito.titoflix.tela;

import static android.view.KeyEvent.*;

import static org.junit.Assert.*;

import android.app.*;
import android.content.Intent;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.*;

import ch.tito.titoflix.App;
import ch.tito.titoflix.dados.*;
import ch.tito.titoflix.regra.*;
import ch.tito.titoflix.servico.*;

import org.junit.*;

import java.util.*;
import java.util.concurrent.Callable;

/** O app inteiro pelo controle remoto, com video de verdade tocando. */
public class TelaTeste extends Cenario {
    static final Instrumentation I = InstrumentationRegistry.getInstrumentation();

    @Before
    public void acordar() {
        I.getUiAutomation().executeShellCommand("input keyevent KEYCODE_WAKEUP");
        I.setInTouchMode(false);
    }

    JellyfinFalso jellyfin;

    @After
    public void fecharTelas() throws Exception {
        if (jellyfin != null) jellyfin.fechar();
        for (Stage e : new Stage[] {Stage.RESUMED, Stage.PAUSED, Stage.STOPPED})
            na(() -> {
                for (Activity a :
                        ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(e))
                    a.finishAndRemoveTask();
                return null;
            });
        ate("fechar tudo", () -> telaAtual() == null);
        esperarFilas();
    }

    // ---- ferramentas ----
    /** Roda na thread da tela e devolve o resultado. */
    static <T> T na(Callable<T> f) throws Exception {
        Object[] r = new Object[2];
        I.runOnMainSync(() -> {
            try {
                r[0] = f.call();
            } catch (Throwable e) {
                r[1] = e;
            }
        });
        if (r[1] != null) throw new AssertionError(r[1]);
        @SuppressWarnings("unchecked")
        T t = (T) r[0];
        return t;
    }

    static void ver(String oque, Callable<Boolean> q) throws Exception {
        ate(oque, () -> na(q));
    }

    static Activity telaAtual() throws Exception {
        return na(() -> {
            Collection<Activity> l =
                    ActivityLifecycleMonitorRegistry.getInstance()
                            .getActivitiesInStage(Stage.RESUMED);
            return l.isEmpty() ? null : l.iterator().next();
        });
    }

    /** Espera a tela chegar e ganhar o foco. */
    static <T extends Activity> T chegou(Class<T> k) throws Exception {
        ate(
                "abrir " + k.getSimpleName(),
                () ->
                        k.isInstance(telaAtual())
                                && na(() ->
                                        k.cast(
                                                        ActivityLifecycleMonitorRegistry
                                                                .getInstance()
                                                                .getActivitiesInStage(Stage.RESUMED)
                                                                .iterator()
                                                                .next())
                                                .hasWindowFocus()));
        return k.cast(telaAtual());
    }

    <T extends Activity> T abrir(Class<T> k, Object... extras) throws Exception {
        Intent i = new Intent(c, k).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        for (int n = 0; n < extras.length; n += 2)
            if (extras[n + 1] instanceof Long) i.putExtra((String) extras[n], (Long) extras[n + 1]);
            else i.putExtra((String) extras[n], (Integer) extras[n + 1]);
        c.startActivity(i);
        return chegou(k);
    }

    static void tecla(int... ks) {
        for (int k : ks) {
            I.sendKeyDownUpSync(k);
            I.waitForIdleSync();
        }
    }

    /** Janela por cima da tela: a tela perde o foco. */
    static void janela(Activity a) throws Exception {
        ver("abrir a janela", () -> !a.hasWindowFocus());
        I.waitForIdleSync();
    }

    void entrar() throws Exception {
        conta().salvar(new Cofre(c));
        Listas.entrarEAtualizar(c, conta(), m -> {});
        Listas.atualizarGuia(c, conta());
        Catalogo.atualizar(c, conta(), true);
        esperarFilas();
        assertNull(Catalogo.erro);
        Cofre f = new Cofre(c);
        f.definirPin("1234");
        long t = System.currentTimeMillis();
        f.p.edit()
                .putLong("acervo_em", t)
                .putLong("extra_em", t)
                .commit(); // nada de internet no teste
    }

    Principal aoVivo() throws Exception {
        entrar();
        Principal p = abrir(Principal.class);
        ver("mostrar os canais", () -> p.canais.size() == 40 && p.listaCat.hasFocus());
        return p;
    }

    static boolean tocando(Principal p) {
        return p.tocador != null && p.tocador.p.isPlaying() && p.tocador.p.getCurrentPosition() > 0;
    }

    // ---- entrada ----
    @Test
    public void entraPelaTela() throws Exception {
        new Cofre(c).p.edit().putLong("acervo_em", System.currentTimeMillis()).commit();
        c.startActivity(new Intent(c, Menu.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Entrar e = chegou(Entrar.class); // sem conta, o menu manda para ca
        na(() -> {
            e.servidor.setText(s.base());
            e.usuario.setText(USUARIO);
            e.senha.setText("errada");
            e.entrar(false);
            return null;
        });
        janela(e);
        assertEquals("avisa do http antes de mandar a senha", 0, s.pedidos.size());
        tecla(KEYCODE_BACK);
        na(() -> {
            e.entrar(true);
            return null;
        });
        ver(
                "dizer o erro",
                () -> e.recado.getText().toString().equals("Usuário ou senha incorretos."));
        assertNull("login errado nao e guardado", Conta.carregar(new Cofre(c)));
        na(() -> {
            e.senha.setText(SENHA);
            e.entrar(true);
            return null;
        });
        ate("ir para o menu", () -> telaAtual() instanceof Menu);
        assertEquals(SENHA, Conta.carregar(new Cofre(c)).senha);
    }

    // ---- ao vivo ----
    @Test
    public void tocaETrocaDeCanal() throws Exception {
        Principal p = aoVivo();
        tecla(KEYCODE_DPAD_RIGHT);
        assertTrue(p.listaCan.hasFocus());
        tecla(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN);
        ver("mostrar o guia", () -> p.guiaAtual.getText().toString().contains(programa(2, 0)));
        tecla(KEYCODE_DPAD_CENTER);
        ver("tocar", () -> tocando(p));
        assertEquals("102", p.tocando.id);
        assertFalse(p.cheia);
        tecla(KEYCODE_DPAD_CENTER);
        assertTrue(p.cheia);
        tecla(KEYCODE_CHANNEL_UP);
        ver("tocar o seguinte", () -> p.tocando.id.equals("103") && tocando(p));
        tecla(KEYCODE_2, KEYCODE_0);
        ver("ir pelo numero", () -> p.tocando.id.equals("119") && tocando(p));
        tecla(KEYCODE_BACK);
        assertFalse(p.cheia);
        assertTrue(p.listaCan.hasFocus());
        assertEquals(19, p.listaCan.getSelectedItemPosition());
        tecla(KEYCODE_BACK);
        assertTrue(p.listaCat.hasFocus());
    }

    @Test
    public void favoritaEReordenaPeloControle() throws Exception {
        Principal p = aoVivo();
        tecla(KEYCODE_DPAD_RIGHT, KEYCODE_PROG_GREEN, KEYCODE_DPAD_DOWN);
        Thread.sleep(50);
        tecla(KEYCODE_PROG_GREEN);
        ate("favoritar", () -> b.canais(Banco.FAVORITOS, null, false).size() == 2);
        na(() -> {
            p.catAtual = Banco.FAVORITOS;
            p.carregarCanais();
            return null;
        });
        ver("mostrar os favoritos", () -> p.canais.size() == 2 && p.canais.get(0).id.equals("100"));
        na(() -> {
            p.listaCan.requestFocus();
            p.mover(p.canais.get(0));
            return null;
        });
        tecla(KEYCODE_DPAD_DOWN, KEYCODE_BACK);
        assertEquals("Voltar desiste", "100", p.canais.get(0).id);
        na(() -> {
            p.mover(p.canais.get(0));
            return null;
        });
        tecla(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER);
        ate("gravar a ordem", () -> b.canais(Banco.FAVORITOS, null, false).get(0).id.equals("101"));
        assertNull("OK so solta, nao toca", p.tocando);
    }

    @Test
    public void categoriaBloqueadaPedePinETravaAoSair() throws Exception {
        Principal p = aoVivo();
        Canal.Categoria presa = p.cats.stream().filter(k -> k.id.equals("9")).findFirst().get();
        na(() -> {
            p.clicarCategoria(presa);
            return null;
        });
        janela(p);
        I.sendStringSync("0000");
        tecla(KEYCODE_ENTER);
        ate("contar o erro", () -> new Cofre(c).p.getInt("erros", 0) == 1);
        assertFalse(App.liberado);
        ver("fechar a janela", p::hasWindowFocus);
        na(() -> {
            p.clicarCategoria(presa);
            return null;
        });
        janela(p);
        I.sendStringSync("1234");
        tecla(KEYCODE_ENTER);
        ver("abrir a categoria", () -> p.canais.size() == 1 && p.canais.get(0).id.equals("999"));
        ver("fechar a janela", p::hasWindowFocus);
        tecla(KEYCODE_DPAD_CENTER);
        ver("tocar", () -> tocando(p));
        c.startActivity(
                new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        ate("travar ao sair", () -> !App.liberado);
        ver("parar o video", () -> p.tocador == null);
        c.startActivity(
                new Intent(c, Principal.class)
                        .addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK
                                        | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        ate("voltar", () -> telaAtual() instanceof Principal);
        esperarFilas();
        Principal q = (Principal) telaAtual();
        assertTrue(
                "canal bloqueado nao reaparece",
                na(() -> q.canais.stream().noneMatch(n -> n.id.equals("999"))));
    }

    // ---- filmes e series ----
    @Test
    public void filmeTocaAvancaERetoma() throws Exception {
        entrar();
        Detalhe d = abrir(Detalhe.class, "tipo", 1, "id", 1L);
        ver("mostrar a ficha", () -> d.elenco.getText().toString().contains("Ana Prado"));
        ver("botao com foco", () -> d.botoes.getChildAt(0).hasFocus());
        tecla(KEYCODE_DPAD_CENTER);
        Exibir e = chegou(Exibir.class);
        ver("tocar", () -> e.p != null && e.p.isPlaying());
        tecla(KEYCODE_DPAD_CENTER);
        ver("pausar", () -> !e.p.getPlayWhenReady());
        tecla(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT);
        ver("avancar", () -> e.alvo < 0 && e.p.getCurrentPosition() >= 15000);
        tecla(KEYCODE_BACK);
        chegou(Detalhe.class);
        ate("guardar onde parou", () -> b.retomada(1, 1) != null && b.retomada(1, 1).pos >= 15000);
        ver(
                "oferecer continuar",
                () ->
                        ((android.widget.Button) d.botoes.getChildAt(0))
                                .getText()
                                .toString()
                                .startsWith("Continuar de 0:"));
        ver("soltar o video ao sair", () -> e.p == null);
    }

    @Test
    public void serieEmAndamentoAbreNoEpisodioCertoEPergunta() throws Exception {
        entrar();
        Titulo.Retomada r = retomada(2, 50, 512, 20000, 60000);
        r.temporada = 1;
        r.numero = 2;
        r.nomeEp = "Episódio 2";
        b.andamento(r, null);
        Menu m = abrir(Menu.class);
        ver("mostrar em Continue assistindo", () -> m.itens.size() == 1);
        tecla(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER);
        Detalhe d = chegou(Detalhe.class);
        ver("focar o episodio", () -> d.eps.hasFocus() && d.eps.getSelectedItemPosition() == 1);
        tecla(KEYCODE_DPAD_CENTER);
        janela(d);
        tecla(KEYCODE_DPAD_CENTER);
        Exibir e = chegou(Exibir.class);
        ver(
                "continuar de onde parou",
                () -> e.p != null && e.p.isPlaying() && e.p.getCurrentPosition() >= 19000);
        assertEquals(512, e.r.episodio);
        tecla(KEYCODE_MEDIA_NEXT);
        ver("passar ao proximo, da outra temporada", () -> e.r.episodio == 521 && e.p.isPlaying());
        assertEquals(1, s.quantos("GET", "/series/joao/s%26nha/521.mp4"));
    }

    /** Episodio de 60 s: o contador aparece aos 45 s. */
    Exibir episodio(long pos) throws Exception {
        entrar();
        Exibir e =
                abrir(Exibir.class, "tipo", 2, "item", 50L, "ep", 511L, "t", 1, "n", 1, "pos", pos);
        ver("tocar", () -> e.p != null && e.p.isPlaying() && e.proximo() != null);
        return e;
    }

    static boolean visivel(android.view.View v) {
        return v.getVisibility() == android.view.View.VISIBLE;
    }

    @Test
    public void contadorPulaOFinal() throws Exception {
        Exibir e = episodio(40000L);
        assertFalse(
                "cedo demais",
                na(() -> visivel(e.seguinte.solto)) && na(() -> e.p.getCurrentPosition()) < 44000);
        ver(
                "aparecer o contador",
                () ->
                        visivel(e.seguinte.solto)
                                || visivel(e.seguinte.naBarra) && e.seguinte.naHora());
        assertTrue(na(() -> e.p.getCurrentPosition()) >= 44000);
        tecla(KEYCODE_DPAD_CENTER);
        ver("ir ao proximo sem pausar", () -> e.r.episodio == 512 && e.p.isPlaying());
        assertFalse(na(() -> e.seguinte.naHora()));
        ate("o anterior conta como visto", () -> b.vistos(2, 50).containsKey(511L));
        assertEquals("a serie segue do novo", 512, b.retomada(2, 50).episodio);
    }

    @Test
    public void contadorIgnoradoEmendaDireto() throws Exception {
        Exibir e = episodio(50000L);
        boolean[] esperou = {false};
        ver(
                "emendar",
                () -> {
                    esperou[0] |= e.mensagem.getText().toString().startsWith("A seguir");
                    return e.r.episodio == 512 && e.p.isPlaying();
                });
        assertFalse("sem a espera de 10 s", esperou[0]);
        ate("contar como visto", () -> b.vistos(2, 50).containsKey(511L));
    }

    @Test
    public void contadorDispensadoDeixaVerOFinal() throws Exception {
        Exibir e = episodio(46000L);
        ver("contador", () -> e.seguinte.naHora());
        tecla(KEYCODE_BACK);
        assertFalse(
                "Voltar so tira o contador",
                na(() -> e.isFinishing() || visivel(e.seguinte.solto)));
        assertEquals(511, e.r.episodio);
        ver("terminar e esperar", () -> e.seguinte.contando);
        ver("seguir sozinho", () -> e.r.episodio == 512 && e.p.isPlaying());
    }

    @Test
    public void botaoFixoDaBarra() throws Exception {
        Exibir e = episodio(5000L);
        tecla(KEYCODE_DPAD_CENTER);
        ver(
                "pausar com o botao na barra",
                () -> !e.p.getPlayWhenReady() && visivel(e.seguinte.naBarra));
        assertFalse(e.seguinte.escolhido);
        tecla(KEYCODE_DPAD_UP);
        assertTrue("subir da o foco", e.seguinte.escolhido);
        tecla(KEYCODE_BACK);
        assertFalse(e.seguinte.escolhido || na(e::isFinishing));
        tecla(KEYCODE_DPAD_UP, KEYCODE_DPAD_CENTER);
        ver("tocar o proximo", () -> e.r.episodio == 512 && e.p.isPlaying());
        assertFalse(
                "largou no comeco: nao conta como visto",
                b.vistos(2, 50).getOrDefault(511L, new long[] {0, 60000})[0] > 50000);
    }

    /**
     * Defeito ate a 0.12: enquanto o Jellyfin nao respondia, o episodio antigo seguia tocando e a
     * posicao dele era gravada no novo.
     */
    @Test
    public void trocaNoLocalNaoHerdaAPosicao() throws Exception {
        entrar();
        jellyfin = new JellyfinFalso();
        jellyfin.parear(c);
        long serie = b.continuar(10, true).get(0).item;
        List<Titulo.Episodio> l = Local.de(new Cofre(c)).episodios(b, serie);
        long um = l.get(0).id, dois = l.get(1).id;
        Exibir e =
                abrir(
                        Exibir.class,
                        "tipo",
                        4,
                        "item",
                        serie,
                        "ep",
                        um,
                        "t",
                        1,
                        "n",
                        1,
                        "pos",
                        20000L);
        ver(
                "tocar",
                () ->
                        e.p != null
                                && e.p.isPlaying()
                                && e.p.getCurrentPosition() > 20000
                                && e.proximo() != null);
        jellyfin.porta = new java.util.concurrent.CountDownLatch(1);
        tecla(KEYCODE_MEDIA_NEXT);
        ver("trocar", () -> e.r.episodio == dois);
        ate(
                "perguntar pelo novo",
                () ->
                        jellyfin.j.pedidos.stream()
                                .anyMatch(
                                        p -> p.caminho.startsWith("/Items/" + JellyfinFalso.EP2)));
        na(() -> {
            e.guardar(); // o que o relogio faz a cada 10 s
            return null;
        });
        App.banco.submit(() -> {}).get();
        Titulo.Retomada r = b.retomada(4, serie);
        assertEquals("o novo ainda nao comecou", um, r.episodio);
        assertTrue("o antigo fica onde estava", r.pos >= 20000);
        jellyfin.porta.countDown();
        ver(
                "tocar o novo desde o inicio",
                () -> e.p.isPlaying() && e.p.getCurrentPosition() < 15000);
    }

    @Test
    public void ultimoEpisodioEFilmeNaoTemBotao() throws Exception {
        entrar();
        Exibir f = abrir(Exibir.class, "tipo", 1, "item", 1L, "ep", 1L, "pos", 50000L);
        ver("tocar o filme", () -> f.p != null && f.p.isPlaying());
        tecla(KEYCODE_DPAD_UP);
        assertFalse(na(() -> visivel(f.seguinte.naBarra) || visivel(f.seguinte.solto)));
        fecharTelas();
        Exibir e =
                abrir(
                        Exibir.class,
                        "tipo",
                        2,
                        "item",
                        50L,
                        "ep",
                        521L,
                        "t",
                        2,
                        "n",
                        1,
                        "pos",
                        50000L);
        ver("tocar o ultimo", () -> e.p != null && e.p.isPlaying() && !e.eps.isEmpty());
        tecla(KEYCODE_DPAD_UP);
        assertFalse(na(() -> visivel(e.seguinte.naBarra) || visivel(e.seguinte.solto)));
    }

    @Test
    public void legendaGuardadaVoltaComOAjuste() throws Exception {
        entrar();
        b.guardarLegenda(1, 1, "pt", 5000, "1\n00:00:01,000 --> 00:00:50,000\nOlá\n");
        Exibir e = abrir(Exibir.class, "tipo", 1, "item", 1L, "ep", 1L);
        ver("ler a legenda", () -> e.srt != null && e.p != null && e.p.isPlaying());
        assertTrue(
                "atrasada 5 s: ainda nao apareceu",
                na(() -> e.p.getCurrentPosition() >= 6000 || e.fala.getText().length() == 0));
        ver("aparecer na hora", () -> e.fala.getText().toString().equals("Olá"));
        assertTrue(na(() -> e.p.getCurrentPosition()) >= 5900);
    }

    @Test
    public void menuSemBloqueados() throws Exception {
        entrar();
        b.andamento(retomada(1, 4, 4, 60000, 6000000), null);
        b.andamento(retomada(1, 1, 1, 60000, 6000000), null);
        Menu m = abrir(Menu.class);
        ver("carregar", () -> !m.itens.isEmpty());
        assertEquals(1, m.itens.size());
        assertEquals("Mar Aberto", m.itens.get(0).titulo.nome);
        assertEquals("41 canais", m.qtd[0].getText().toString());
    }

    @Test
    public void provedorForaDoArNaoDerrubaATela() throws Exception {
        entrar();
        s.fechar();
        Detalhe d = abrir(Detalhe.class, "tipo", 2, "id", 50L);
        ver(
                "explicar",
                () ->
                        d.estado.getText().length() > 0
                                && !d.estado.getText().toString().startsWith("Carregando"));
        assertFalse(d.estado.getText().toString().contains("127.0.0.1"));
    }
}
