package ch.tito.titoflix.tela;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.*;
import android.os.Looper;
import android.view.*;

import ch.tito.titoflix.App;
import ch.tito.titoflix.dados.*;
import ch.tito.titoflix.servico.Listas;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;

import java.io.*;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
public class TelaTeste extends Cenario {
    void esperar() throws Exception {
        for (int i = 0; i < 25; i++) {
            Thread.sleep(40);
            shadowOf(Looper.getMainLooper()).idleFor(60, TimeUnit.MILLISECONDS);
        }
    }

    void foto(View v, String nome) throws Exception {
        v.measure(
                View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 1280, 720);
        Bitmap b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        new File("/tmp/telas").mkdirs();
        try (FileOutputStream o = new FileOutputStream("/tmp/telas/" + nome + ".png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    void tecla(android.app.Activity a, int k) throws Exception {
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, k));
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, k));
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void navegacaoPeloControle() throws Exception {
        conta().salvar(new Cofre(c));
        Listas.entrarEAtualizar(c, conta(), m -> {});
        Listas.atualizarGuia(c, conta());
        ActivityController<Principal> ac = Robolectric.buildActivity(Principal.class).setup();
        Principal p = ac.get();
        esperar();
        assertEquals("busca+fav+todos+4+ajustes", 8, p.cats.size());
        assertEquals(40, p.canais.size());
        assertTrue(p.listaCat.hasFocus());
        tecla(p, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertTrue(p.listaCan.hasFocus());
        tecla(p, KeyEvent.KEYCODE_DPAD_DOWN);
        tecla(p, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(2, p.listaCan.getSelectedItemPosition());
        tecla(p, KeyEvent.KEYCODE_PROG_GREEN);
        esperar();
        assertEquals(1, Banco.de(c).canais(Banco.FAVORITOS, null, false).size());
        foto(p.raiz, "1_navegador");
        tecla(p, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("102", p.tocando.id);
        assertFalse(p.cheia);
        esperar();
        foto(p.raiz, "2_tocando");
        assertTrue(
                "pediu o canal ao servidor",
                pedidos.stream().anyMatch(u -> u.startsWith("/live/joao/s%26nha/102.")));
        tecla(p, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(p.cheia);
        foto(p.raiz, "3_cheia");
        tecla(p, KeyEvent.KEYCODE_CHANNEL_UP);
        assertEquals("103", p.tocando.id);
        tecla(p, KeyEvent.KEYCODE_2);
        tecla(p, KeyEvent.KEYCODE_0);
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS);
        assertEquals("119", p.tocando.id);
        tecla(p, KeyEvent.KEYCODE_BACK);
        assertFalse(p.cheia);
        assertTrue(p.listaCan.hasFocus());
        assertEquals(19, p.listaCan.getSelectedItemPosition());
        tecla(p, KeyEvent.KEYCODE_BACK);
        assertTrue(p.listaCat.hasFocus());
        // categoria bloqueada nao mostra canais nem depois de sair e voltar
        p.catAtual = "9";
        p.carregarCanais();
        esperar();
        assertEquals(0, p.canais.size());
        foto(p.raiz, "4_bloqueada");
        App.liberado = true;
        p.carregarCanais();
        esperar();
        assertEquals(1, p.canais.size());
        p.fila = p.canais;
        p.tocar(0);
        ac.pause().stop();
        esperar();
        assertNull(p.tocador);
        assertNull(p.tocando);
        assertEquals(0, p.canais.size());
        ac.restart().resume();
        esperar();
        assertEquals(0, p.canais.size());
        ac.pause().stop().destroy();
    }

    @Test
    public void telaDeEntrada() throws Exception {
        Entrar e = Robolectric.buildActivity(Entrar.class).setup().get();
        esperar();
        foto(e.findViewById(android.R.id.content), "0_entrar");
        e.servidor.setText(base);
        e.usuario.setText("joao");
        e.senha.setText("s&nha");
        e.entrar(true);
        esperar();
        assertNotNull(e.recado.getText().toString(), shadowOf(e).getNextStartedActivity());
        assertNotNull(Conta.carregar(new Cofre(c)));
    }
}
