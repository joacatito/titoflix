package ch.tito.titoflix.tela;

import android.app.*;
import android.content.Context;
import android.graphics.drawable.*;
import android.text.InputFilter;
import android.text.InputType;
import android.view.*;
import android.widget.*;

import ch.tito.titoflix.dados.Cofre;

/** Pecas de tela feitas em codigo: sem inflar XML, sem bibliotecas. */
final class Telas {
    static final int FUNDO = 0xFF0F1216,
            PAINEL = 0xFF171B21,
            ATIVO = 0xFF2B323C,
            DESTAQUE = 0xFFFFC107,
            TEXTO = 0xFFF2F4F7,
            FRACO = 0xFF9AA3AF;

    interface Pronto {
        void ok();
    }

    interface Texto {
        void ok(String s);
    }

    static int px(Context c, float dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }

    static TextView texto(Context c, float sp, int cor) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(cor);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    static GradientDrawable caixa(Context c, int cor, float raio) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(cor);
        g.setCornerRadius(px(c, raio));
        return g;
    }

    /** Foco: borda amarela, visivel sobre qualquer fundo. Ativo (lista sem foco): fundo cinza. */
    static ListView lista(Context c) {
        ListView l = new ListView(c);
        l.setDivider(null);
        l.setVerticalScrollBarEnabled(false);
        l.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        l.setSelector(new ColorDrawable(0));
        l.setItemsCanFocus(false);
        l.setFocusable(true);
        return l;
    }

    static void pintar(View v, boolean selecionado, boolean ativo) {
        GradientDrawable g = caixa(v.getContext(), selecionado ? 0xFF3A3420 : ativo ? ATIVO : 0, 6);
        if (selecionado) g.setStroke(px(v.getContext(), 2), DESTAQUE);
        v.setBackground(g);
    }

    static void avisar(Activity a, String m) {
        Toast.makeText(a, m, Toast.LENGTH_LONG).show();
    }

    static void digitar(Activity a, String titulo, int tipo, int max, Texto t) {
        EditText e = new EditText(a);
        e.setInputType(tipo);
        e.setSingleLine(true);
        e.setTextColor(TEXTO);
        if (max > 0) e.setFilters(new InputFilter[] {new InputFilter.LengthFilter(max)});
        FrameLayout f = new FrameLayout(a);
        f.setPadding(px(a, 24), px(a, 8), px(a, 24), 0);
        f.addView(e);
        AlertDialog d =
                new AlertDialog.Builder(a)
                        .setTitle(titulo)
                        .setView(f)
                        .setPositiveButton("OK", (x, y) -> t.ok(e.getText().toString()))
                        .setNegativeButton("Cancelar", null)
                        .create();
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        e.setOnEditorActionListener((v, id, k) -> {
            if (k != null && k.getAction() != KeyEvent.ACTION_DOWN) return true;
            d.dismiss();
            t.ok(e.getText().toString());
            return true;
        });
        if (d.getWindow() != null)
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        e.requestFocus();
    }

    static final int NUMEROS =
            InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD;

    static void criarPin(Activity a, Cofre f, Pronto p) {
        digitar(
                a,
                "Crie um PIN de 4 números",
                NUMEROS,
                4,
                um -> {
                    if (!um.matches("\\d{4}")) {
                        avisar(a, "O PIN precisa ter 4 números.");
                        return;
                    }
                    digitar(
                            a,
                            "Digite o PIN de novo",
                            NUMEROS,
                            4,
                            dois -> {
                                if (!um.equals(dois)) {
                                    avisar(a, "Os PINs não são iguais. Nada foi mudado.");
                                    return;
                                }
                                f.definirPin(um);
                                p.ok();
                            });
                });
    }

    static void pedirPin(Activity a, Cofre f, Pronto p) {
        if (!f.temPin()) {
            criarPin(a, f, p);
            return;
        }
        long s = f.espera(System.currentTimeMillis());
        if (s > 0) {
            avisar(a, "Muitas tentativas. Espere " + (s / 60 + 1) + " min.");
            return;
        }
        digitar(
                a,
                "Digite o PIN",
                NUMEROS,
                4,
                x -> {
                    if (f.conferirPin(x, System.currentTimeMillis())) p.ok();
                    else avisar(a, "PIN incorreto.");
                });
    }
}
