package ch.tito.titoflix.tela;

import android.view.*;
import android.widget.*;

import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;

import ch.tito.titoflix.regra.Titulo;

/**
 * Passagem para o proximo episodio: o botao fixo da barra, o botao com contador nos ultimos
 * segundos e a espera depois do fim. O foco e desenhado aqui: o player recebe todas as teclas.
 */
@UnstableApi
final class Seguinte {
    private final Exibir e;
    final TextView naBarra, solto;
    boolean contando;

    /** Pessoa subiu ate o botao da barra. */
    boolean escolhido;

    /** Voltar tirou o contador deste episodio. */
    boolean dispensado;

    private int faltam, resta;
    private final Runnable contagem = this::contar;

    Seguinte(Exibir e) {
        this.e = e;
        naBarra = botao();
        solto = botao();
    }

    private TextView botao() {
        TextView t = Telas.texto(e, 16, Telas.TEXTO);
        t.setPadding(e.px(16), e.px(8), e.px(16), e.px(8));
        t.setVisibility(View.GONE);
        return t;
    }

    /** Ultimos segundos, com o contador valendo: OK vai para o proximo. */
    boolean naHora() {
        return resta > 0 && !dispensado;
    }

    /** Chamado duas vezes por segundo e a cada mudanca da barra. */
    void atualizar() {
        boolean tem = !contando && e.proximo() != null,
                barra = e.osd.getVisibility() == View.VISIBLE;
        int s = 0;
        if (tem
                && e.p != null
                && e.alvo < 0
                && e.p.getPlayWhenReady()
                && !e.sincronizando
                && e.p.getPlaybackState() != Player.STATE_IDLE
                && e.p.getPlaybackState() != Player.STATE_ENDED)
            s = Titulo.paraOProximo(e.p.getCurrentPosition(), e.p.getDuration());
        resta = s;
        if (!barra) escolhido = false;
        String t = "Próximo episódio" + (naHora() ? "  ·  " + Titulo.tempo(s * 1000L) : "  ▶");
        por(naBarra, tem && barra, t, escolhido || naHora());
        por(solto, !barra && naHora(), t, true);
    }

    private void por(TextView v, boolean ver, String texto, boolean foco) {
        v.setVisibility(ver ? View.VISIBLE : View.GONE);
        if (!ver) return;
        if (!texto.contentEquals(v.getText())) v.setText(texto);
        android.graphics.drawable.GradientDrawable g = Telas.caixa(e, 0xE6242A33, 8);
        if (foco) g.setStroke(e.px(3), Telas.DESTAQUE);
        v.setBackground(g);
    }

    /** Devolve true se a tecla era daqui. */
    boolean tecla(KeyEvent ev) {
        int k = ev.getKeyCode();
        boolean um = ev.getAction() == KeyEvent.ACTION_DOWN && ev.getRepeatCount() == 0;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER;
        if (contando) {
            if (k == KeyEvent.KEYCODE_BACK) return false;
            if (um && (ok || k == KeyEvent.KEYCODE_MEDIA_NEXT)) ir();
            return true;
        }
        if (!um || e.proximo() == null) return false;
        if (k == KeyEvent.KEYCODE_MEDIA_NEXT || ok && (escolhido || naHora())) {
            ir();
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK && (escolhido || naHora())) {
            if (!escolhido) dispensado = true;
            escolhido = false;
            atualizar();
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_UP && e.osd.getVisibility() == View.VISIBLE) {
            escolhido = true;
            e.mostrar(8000);
            return true;
        }
        boolean desceu = escolhido && k == KeyEvent.KEYCODE_DPAD_DOWN;
        escolhido = false;
        atualizar();
        return desceu;
    }

    /** Vai agora. Nos ultimos segundos o episodio conta como visto; antes, guarda onde estava. */
    void ir() {
        Titulo.Episodio n = e.proximo();
        if (n == null) return;
        e.segurou = true; // soltar o OK nao pausa o episodio novo
        if (!contando) {
            if (naHora()) e.concluir();
            else e.guardar();
        }
        e.avancar(n);
    }

    /** O video acabou. Quem ja viu o contador passa direto; senao, espera 10 s. */
    void acabou() {
        boolean visto = naHora();
        contando = true;
        faltam = visto ? 0 : 10;
        contar();
    }

    private void contar() {
        Titulo.Episodio n = e.proximo();
        if (n == null) {
            e.finish();
            return;
        }
        if (faltam <= 0) {
            e.avancar(n);
            return;
        }
        e.dizer(
                "A seguir: T"
                        + n.temporada
                        + " E"
                        + n.numero
                        + "  "
                        + n.nome
                        + "\nComeça em "
                        + faltam
                        + " s\n\nOK assiste agora   ·   Voltar sai");
        faltam--;
        e.h.postDelayed(contagem, 1000);
    }

    /** Episodio novo: tudo do zero. */
    void zerar() {
        e.h.removeCallbacks(contagem);
        contando = escolhido = dispensado = false;
        resta = 0;
    }
}
