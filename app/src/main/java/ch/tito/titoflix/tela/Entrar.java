package ch.tito.titoflix.tela;

import android.app.*;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;

import ch.tito.titoflix.App;
import ch.tito.titoflix.dados.Cofre;
import ch.tito.titoflix.dados.Conta;
import ch.tito.titoflix.servico.Listas;
import ch.tito.titoflix.servico.Rede;

public class Entrar extends Activity {
    EditText servidor, usuario, senha;
    Button botao;
    TextView recado;
    boolean fechada;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow()
                .addFlags(
                        WindowManager.LayoutParams
                                .FLAG_SECURE); // a senha nao sai em captura de tela
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Telas.texto(this, 30, Telas.DESTAQUE);
        t.setText("TitoFlix");
        l.addView(t);
        TextView s = Telas.texto(this, 14, Telas.FRACO);
        s.setSingleLine(false);
        s.setText(
                "Entre com os dados do seu provedor. Para uma lista M3U, cole só o link e deixe"
                        + " usuário e senha vazios.");
        l.addView(s, larg(0, 8));
        servidor =
                campo(
                        l,
                        "Servidor (https://…) ou link M3U",
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        usuario =
                campo(
                        l,
                        "Usuário",
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        senha =
                campo(
                        l,
                        "Senha",
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        botao = new Button(this);
        botao.setText("Entrar");
        botao.setAllCaps(false);
        botao.setOnClickListener(v -> entrar(false));
        l.addView(botao, larg(12, 0));
        recado = Telas.texto(this, 15, Telas.TEXTO);
        recado.setSingleLine(false);
        recado.setMinLines(2);
        l.addView(recado, larg(12, 0));
        FrameLayout f = new FrameLayout(this);
        f.addView(
                l,
                new FrameLayout.LayoutParams(Telas.px(this, 520), -1, Gravity.CENTER_HORIZONTAL));
        setContentView(f);
        servidor.requestFocus();
    }

    private LinearLayout.LayoutParams larg(int cima, int baixo) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Telas.px(this, cima);
        p.bottomMargin = Telas.px(this, baixo);
        return p;
    }

    private EditText campo(LinearLayout l, String dica, int tipo) {
        EditText e = new EditText(this);
        e.setHint(dica);
        e.setHintTextColor(Telas.FRACO);
        e.setTextColor(Telas.TEXTO);
        e.setSingleLine(true);
        e.setInputType(tipo | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setTextSize(17);
        l.addView(e, larg(4, 0));
        return e;
    }

    void entrar(boolean aceitaHttp) {
        final Conta c;
        try {
            c =
                    Conta.criar(
                            servidor.getText().toString(),
                            usuario.getText().toString(),
                            senha.getText().toString());
        } catch (IllegalArgumentException e) {
            recado.setText(e.getMessage());
            return;
        }
        if (c.usaHttp() && !aceitaHttp) {
            new AlertDialog.Builder(this)
                    .setTitle("Conexão sem criptografia")
                    .setMessage(
                            "Este endereço usa http. Seu usuário e senha podem ser lidos por outras"
                                    + " pessoas na rede. Se o provedor aceitar, troque por https.")
                    .setPositiveButton("Voltar", null)
                    .setNegativeButton("Entrar assim mesmo", (d, w) -> entrar(true))
                    .show();
            return;
        }
        c.semCripto = aceitaHttp;
        botao.setEnabled(false);
        App.rede.execute(() -> {
            String erro = null;
            try {
                Listas.entrarEAtualizar(this, c, m -> App.tela.post(() -> recado.setText(m)));
                c.salvar(new Cofre(this));
            } catch (Rede.Falha e) {
                erro = e.getMessage();
            } catch (Exception e) {
                erro = "Não consegui guardar o login com segurança nesta TV.";
            }
            final String f = erro;
            App.tela.post(() -> {
                if (fechada) return;
                botao.setEnabled(true);
                if (f != null) {
                    recado.setText(f);
                    return;
                }
                startActivity(new Intent(this, Menu.class));
                finish();
            });
        });
    }

    @Override
    protected void onDestroy() {
        fechada = true;
        super.onDestroy();
    }
}
