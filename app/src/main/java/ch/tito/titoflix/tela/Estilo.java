package ch.tito.titoflix.tela;

import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.ui.*;

import ch.tito.titoflix.dados.Cofre;

import org.json.*;

/** Aparencia das legendas: a mesma para as baixadas e as que vem no video. */
@UnstableApi
final class Estilo {
    static final String[] TAMANHOS = {
        "Muito pequena", "Pequena", "Média", "Grande", "Muito grande", "Enorme"
    };
    static final String[] CORES = {"branco", "amarelo", "cinza"},
            FUNDOS = {"sombra", "caixa", "nenhum"};
    int tamanho = 3, posicao = 1;
    String cor = "branco", fundo = "sombra";

    static Estilo ler(Cofre f) {
        return de(f.p.getString("estilo", "{}"));
    }

    static Estilo de(String j) {
        Estilo e = new Estilo();
        try {
            JSONObject o = new JSONObject(j);
            e.tamanho = Math.max(1, Math.min(6, o.optInt("tamanho", 3)));
            e.posicao = Math.max(0, Math.min(4, o.optInt("posicao", 1)));
            e.cor = o.optString("cor", "branco");
            e.fundo = o.optString("fundo", "sombra");
        } catch (JSONException x) { // preferencia ilegivel: usa o padrao
        }
        return e;
    }

    String json() {
        try {
            return new JSONObject()
                    .put("tamanho", tamanho)
                    .put("posicao", posicao)
                    .put("cor", cor)
                    .put("fundo", fundo)
                    .toString();
        } catch (JSONException x) {
            return "{}";
        }
    }

    private int cor() {
        return cor.equals("amarelo") ? 0xFFFFE14D : cor.equals("cinza") ? 0xFFCCCCCC : Color.WHITE;
    }

    /** Altura do texto como fracao da tela. */
    float fracao() {
        return 0.034f + 0.010f * tamanho;
    }

    float base() {
        return 0.03f + 0.07f * posicao;
    }

    void por(TextView t, int alturaTela, boolean subir) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, alturaTela * fracao());
        t.setTextColor(cor());
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        if (fundo.equals("sombra")) t.setShadowLayer(alturaTela * 0.007f, 0, 0, 0xFF000000);
        else t.setShadowLayer(0, 0, 0, 0);
        t.setBackground(fundo.equals("caixa") ? Telas.caixa(t.getContext(), 0xC8000000, 4) : null);
        int p = alturaTela / 90;
        t.setPadding(p * 2, p / 2, p * 2, p / 2);
        FrameLayout.LayoutParams l =
                new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        l.bottomMargin = (int) (alturaTela * (subir ? Math.max(0.30f, base()) : base()));
        l.leftMargin = l.rightMargin = alturaTela / 12;
        t.setLayoutParams(l);
    }

    void por(PlayerView v, boolean subir) {
        SubtitleView s = v.getSubtitleView();
        if (s == null) return;
        s.setApplyEmbeddedStyles(false);
        s.setApplyEmbeddedFontSizes(false);
        s.setFractionalTextSize(fracao());
        s.setBottomPaddingFraction(subir ? Math.max(0.30f, base()) : base());
        s.setStyle(
                new CaptionStyleCompat(
                        cor(),
                        fundo.equals("caixa") ? 0xC8000000 : 0,
                        0,
                        fundo.equals("sombra")
                                ? CaptionStyleCompat.EDGE_TYPE_OUTLINE
                                : CaptionStyleCompat.EDGE_TYPE_NONE,
                        0xFF000000,
                        Typeface.DEFAULT_BOLD));
    }
}
