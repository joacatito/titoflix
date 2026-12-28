package ch.tito.titoflix.tela;

import android.content.Context;
import android.view.*;
import android.widget.*;

import ch.tito.titoflix.regra.Titulo;

/** Capa 2:3 com nome embaixo e barra de andamento. */
final class Capa extends LinearLayout {
    final ImageView img;
    final TextView semImagem, nome, sub;
    final ProgressBar barra;
    final int alt;

    Capa(Context c, int larg) {
        super(c);
        setOrientation(VERTICAL);
        alt = larg * 3 / 2;
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Telas.caixa(c, Telas.PAINEL, 5));
        f.setClipToOutline(true);
        semImagem = Telas.texto(c, 13, Telas.FRACO);
        semImagem.setSingleLine(false);
        semImagem.setMaxLines(6);
        semImagem.setGravity(Gravity.CENTER);
        int p = Telas.px(c, 8);
        semImagem.setPadding(p, p, p, p);
        f.addView(semImagem, new FrameLayout.LayoutParams(-1, -1));
        img = new ImageView(c);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(img, new FrameLayout.LayoutParams(-1, -1));
        barra = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        barra.setMax(1000);
        f.addView(barra, new FrameLayout.LayoutParams(-1, Telas.px(c, 8), Gravity.BOTTOM));
        addView(f, new LayoutParams(-1, alt));
        nome = Telas.texto(c, 13, Telas.TEXTO);
        nome.setPadding(Telas.px(c, 2), Telas.px(c, 3), 0, 0);
        addView(nome);
        sub = Telas.texto(c, 11, Telas.FRACO);
        sub.setPadding(Telas.px(c, 2), 0, 0, 0);
        addView(sub);
    }

    void por(Titulo t, String legenda, long pos, long dur) {
        String n = t == null ? "" : t.nome;
        nome.setText(n);
        semImagem.setText(n);
        sub.setText(legenda);
        sub.setVisibility(legenda == null ? GONE : VISIBLE);
        barra.setVisibility(dur > 0 && pos > 0 ? VISIBLE : GONE);
        if (dur > 0) barra.setProgress((int) (1000 * pos / dur));
        Imagens.por(img, t == null ? null : Imagens.leve(t.capa), alt);
    }
}
