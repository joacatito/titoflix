package ch.tito.titoflix.tela;

import android.app.*;
import android.content.Intent;
import android.os.*;
import android.text.format.DateFormat;
import android.view.*;
import android.widget.*;

import ch.tito.titoflix.App;
import ch.tito.titoflix.dados.Banco;
import ch.tito.titoflix.dados.Cofre;
import ch.tito.titoflix.dados.Conta;
import ch.tito.titoflix.regra.Titulo;
import ch.tito.titoflix.servico.Catalogo;
import ch.tito.titoflix.servico.Local;

import java.util.*;

/** Primeira tela: ao vivo, filmes, series, configuracoes e o que ficou pela metade. */
public class Menu extends Activity {
    Cofre cofre;
    Conta conta;
    Banco banco;
    TextView relogio, titulo, aviso;
    TextView[] qtd = new TextView[5];
    LinearLayout botoes;
    GridView fila;
    List<Titulo.Retomada> itens = new ArrayList<>();
    int vez = -1;
    final Handler h = new Handler(Looper.getMainLooper());
    final Runnable pulso =
            new Runnable() {
                public void run() {
                    relogio.setText(DateFormat.format("HH:mm", new Date()));
                    aviso.setText(
                            Catalogo.estado != null
                                    ? Catalogo.estado
                                    : Catalogo.erro != null
                                            ? "Filmes e séries: " + Catalogo.erro
                                            : "");
                    if (vez != Catalogo.vez) {
                        vez = Catalogo.vez;
                        carregar();
                    }
                    h.postDelayed(this, 1000);
                }
            };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        cofre = new Cofre(this);
        if (cofre.p.contains("casa")) cofre.p.edit().remove("casa").remove("casa_em").apply();
        banco = Banco.de(this);
        int m = Telas.px(this, 40);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(m, Telas.px(this, 26), m, 0);
        LinearLayout topo = new LinearLayout(this);
        TextView marca = Telas.texto(this, 28, Telas.DESTAQUE);
        marca.setText("TitoFlix");
        topo.addView(marca, new LinearLayout.LayoutParams(0, -2, 1));
        relogio = Telas.texto(this, 18, Telas.FRACO);
        topo.addView(relogio);
        r.addView(topo);
        botoes = new LinearLayout(this);
        String[] n = {"TV ao vivo", "Filmes", "Séries", "TitoFlix Local", "Configurações"};
        for (int i = 0; i < 5; i++) {
            final int k = i;
            LinearLayout l = new LinearLayout(this);
            l.setOrientation(LinearLayout.VERTICAL);
            l.setGravity(Gravity.CENTER_VERTICAL);
            l.setPadding(Telas.px(this, 14), 0, Telas.px(this, 6), 0);
            l.setFocusable(true);
            l.setClickable(true);
            TextView t = Telas.texto(this, 19, Telas.TEXTO);
            t.setText(n[i]);
            l.addView(t);
            qtd[i] = Telas.texto(this, 13, Telas.FRACO);
            l.addView(qtd[i]);
            l.setBackground(fundo(false));
            l.setOnFocusChangeListener((v, f) -> v.setBackground(fundo(f)));
            l.setOnClickListener(v -> abrir(k));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Telas.px(this, 100), 1);
            if (i > 0) p.leftMargin = Telas.px(this, 12);
            botoes.addView(l, p);
        }
        LinearLayout.LayoutParams pb = new LinearLayout.LayoutParams(-1, -2);
        pb.topMargin = Telas.px(this, 18);
        r.addView(botoes, pb);
        titulo = Telas.texto(this, 17, Telas.TEXTO);
        titulo.setText("Continue assistindo");
        titulo.setPadding(0, Telas.px(this, 22), 0, Telas.px(this, 4));
        r.addView(titulo);
        fila = new GridView(this);
        fila.setNumColumns(6);
        fila.setHorizontalSpacing(Telas.px(this, 14));
        fila.setSelector(new Anel(getResources().getDisplayMetrics().density));
        fila.setDrawSelectorOnTop(true);
        fila.setVerticalScrollBarEnabled(false);
        fila.setClipToPadding(false);
        fila.setAdapter(aFila);
        fila.setOnItemClickListener((a, v, i, id) -> {
            Titulo.Retomada x = itens.get(i);
            if (Titulo.ehSerie(x.tipo))
                startActivity(
                        new Intent(this, Detalhe.class)
                                .putExtra("tipo", x.tipo)
                                .putExtra("id", x.item));
            else Exibir.abrir(this, x);
        }); // serie abre a pagina dela, no episodio em andamento
        fila.setOnItemLongClickListener((a, v, i, id) -> {
            Acervo.perguntarContinuar(this, itens.get(i).titulo, this::carregar);
            return true;
        });
        r.addView(fila, new LinearLayout.LayoutParams(-1, 0, 1));
        aviso = Telas.texto(this, 13, Telas.FRACO);
        aviso.setPadding(0, 0, 0, Telas.px(this, 14));
        r.addView(aviso);
        setContentView(r);
        botoes.getChildAt(0).requestFocus();
    }

    private android.graphics.drawable.GradientDrawable fundo(boolean f) {
        android.graphics.drawable.GradientDrawable g =
                Telas.caixa(this, f ? 0xFF3A3420 : Telas.PAINEL, 10);
        if (f) g.setStroke(Telas.px(this, 3), Telas.DESTAQUE);
        return g;
    }

    void abrir(int i) {
        if (i == 0) startActivity(new Intent(this, Principal.class));
        else if (i == 4) startActivity(new Intent(this, Principal.class).putExtra("ajustes", true));
        else if (i == 3) {
            if (Local.ligado(cofre))
                startActivity(new Intent(this, Acervo.class).putExtra("tipo", Titulo.FILME_LOCAL));
            else
                Conectar.abrir(
                        this,
                        () -> {
                            carregar();
                            abrir(3);
                        });
        } else if (conta.ehM3u())
            Telas.avisar(
                    this, "Filmes e séries funcionam só com login de servidor, não com lista M3U.");
        else startActivity(new Intent(this, Acervo.class).putExtra("tipo", i));
    }

    void carregar() {
        final boolean lib = App.liberado;
        App.consulta.execute(() -> {
            long c = banco.contar("canal", "1"),
                    f = banco.contar("titulo", "tipo=1"),
                    s = banco.contar("titulo", "tipo=2"),
                    lf = banco.contar("titulo", "tipo=3"),
                    ls = banco.contar("titulo", "tipo=4");
            final boolean lig = Local.ligado(cofre);
            boolean presas = banco.contar("bloqueio", "1") > 0;
            List<Titulo.Retomada> l = banco.continuar(6, lib);
            h.post(() -> {
                if (isDestroyed()) return;
                Locale br = new Locale("pt", "BR");
                String[] n = {
                    String.format(br, "%,d canais", c),
                    f == 0 ? "" : String.format(br, "%,d filmes", f),
                    s == 0 ? "" : String.format(br, "%,d séries", s),
                    !lig
                            ? "Conectar"
                            : lf + ls == 0
                                    ? "Jellyfin de casa"
                                    : lf
                                            + (lf == 1 ? " filme, " : " filmes, ")
                                            + ls
                                            + (ls == 1 ? " série" : " séries"),
                    "Conta, PIN e guia"
                };
                for (int i = 0; i < 5; i++) qtd[i].setText(n[i]);
                boolean foco = fila.hasFocus();
                itens = l;
                aFila.notifyDataSetChanged();
                titulo.setVisibility(l.isEmpty() ? View.INVISIBLE : View.VISIBLE);
                if (foco && l.isEmpty()) botoes.getChildAt(0).requestFocus();
                if (presas && !cofre.temPin() && !cofre.p.getBoolean("pin_lembrado", false)) {
                    cofre.p.edit().putBoolean("pin_lembrado", true).apply();
                    new AlertDialog.Builder(this)
                            .setTitle("Controle parental")
                            .setMessage(
                                    "Bloqueei as categorias que parecem ter conteúdo adulto. Crie"
                                            + " um PIN agora, antes que outra pessoa crie.")
                            .setPositiveButton(
                                    "Criar PIN",
                                    (d, w) ->
                                            Telas.criarPin(
                                                    this,
                                                    cofre,
                                                    () -> Telas.avisar(this, "PIN criado.")))
                            .setNegativeButton("Depois", null)
                            .show();
                }
            });
        });
    }

    final BaseAdapter aFila =
            new BaseAdapter() {
                public int getCount() {
                    return itens.size();
                }

                public Object getItem(int i) {
                    return i;
                }

                public long getItemId(int i) {
                    return i;
                }

                public View getView(int i, View v, ViewGroup g) {
                    Capa c = v == null ? new Capa(Menu.this, Telas.px(Menu.this, 128)) : (Capa) v;
                    Titulo.Retomada r = itens.get(i);
                    c.por(
                            r.titulo,
                            (Titulo.ehLocal(r.tipo) ? "Local  ·  " : "")
                                    + (Titulo.ehSerie(r.tipo)
                                            ? "T" + r.temporada + " E" + r.numero
                                            : r.dur > 0
                                                    ? "Faltam " + (r.dur - r.pos) / 60000 + " min"
                                                    : ""),
                            r.pos,
                            r.dur);
                    return c;
                }
            };

    @Override
    protected void onStart() {
        super.onStart();
        conta = Conta.carregar(cofre);
        if (conta == null) {
            startActivity(new Intent(this, Entrar.class));
            finish();
            return;
        }
        vez = Catalogo.vez;
        App.banco.execute(() -> h.post(this::carregar));
        pulso.run();
        Catalogo.atualizar(this, conta, false);
        Local.atualizar(this, false);
    }

    @Override
    protected void onStop() {
        super.onStop();
        h.removeCallbacks(pulso);
    }
}
