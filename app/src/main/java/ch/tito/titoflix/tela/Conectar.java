package ch.tito.titoflix.tela;

import android.app.*;
import android.text.InputType;
import android.widget.TextView;

import ch.tito.titoflix.App;
import ch.tito.titoflix.R;
import ch.tito.titoflix.servico.Local;

/** Janela do Quick Connect: mostra o codigo e avanca sozinha quando ele e aprovado. */
final class Conectar implements Local.Pareamento {
    private static final String TITULO = "TitoFlix Local";
    private final Activity a;
    private final Runnable depois;
    private final AlertDialog d;
    private volatile boolean fechou;

    static void abrir(Activity a, Runnable depois) {
        String fixo = a.getString(R.string.servidor_local);
        if (!fixo.isEmpty()) {
            Local.parear(a, fixo, new Conectar(a, depois));
            return;
        }
        Telas.digitar(
                a,
                "Endereço do Jellyfin (ex.: https://jellyfin.exemplo)",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                0,
                s -> Local.parear(a, s, new Conectar(a, depois)));
    }

    private Conectar(Activity a, Runnable depois) {
        this.a = a;
        this.depois = depois;
        d =
                new AlertDialog.Builder(a)
                        .setTitle(TITULO)
                        .setMessage("Falando com o Jellyfin…")
                        .setNegativeButton("Cancelar", null)
                        .setOnDismissListener(x -> fechou = true)
                        .show();
    }

    @Override
    public boolean cancelado() {
        return fechou;
    }

    @Override
    public void codigo(String codigo) {
        App.tela.post(() -> {
            if (!d.isShowing()) return;
            d.setMessage(
                    "No celular ou no computador, entre no Jellyfin, toque no seu usuário, abra"
                            + " Conexão Rápida (Quick Connect) e digite:\n\n"
                            + codigo.replaceAll("(...)(...)", "$1 $2")
                            + "\n\nEsta tela avança sozinha.");
            TextView t = d.findViewById(android.R.id.message);
            if (t != null) t.setTextSize(20);
        });
    }

    @Override
    public void pronto() {
        App.tela.post(() -> {
            if (d.isShowing()) d.dismiss();
            if (!a.isDestroyed()) depois.run();
        });
    }

    @Override
    public void falhou(String mensagem) {
        App.tela.post(() -> {
            if (fechou || a.isDestroyed() || a.isFinishing()) return;
            d.dismiss();
            new AlertDialog.Builder(a)
                    .setTitle(TITULO)
                    .setMessage(mensagem)
                    .setPositiveButton("OK", null)
                    .show();
        });
    }
}
