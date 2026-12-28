package ch.tito.titoflix.tela;

import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;

import ch.tito.titoflix.App;
import ch.tito.titoflix.dados.Banco;
import ch.tito.titoflix.dados.Cofre;
import ch.tito.titoflix.dados.Conta;
import ch.tito.titoflix.regra.Titulo;
import ch.tito.titoflix.servico.Catalogo;
import ch.tito.titoflix.servico.Local;
import ch.tito.titoflix.servico.Rede;

import java.util.*;

/** Ficha do filme, ou temporadas e episodios da serie. */
public class Detalhe extends Activity {
    boolean local;
    int tipo;
    long id;
    Titulo t;
    Banco banco;
    Conta conta;
    Titulo.Retomada ret;
    TextView nome, dados, sinopse, elenco, estado;
    LinearLayout botoes;
    ListView temps, eps;
    Capa capa;
    List<Titulo.Episodio> todos = new ArrayList<>(), daTemp = new ArrayList<>();
    List<Integer> numeros = new ArrayList<>();
    int temp = -1;
    Map<Long, long[]> vistos = new HashMap<>();
    long duracao;
    boolean mirar, lido;
    final Handler h = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        tipo = getIntent().getIntExtra("tipo", 1);
        local = Titulo.ehLocal(tipo);
        id = getIntent().getLongExtra("id", 0);
        banco = Banco.de(this);
        conta = Conta.carregar(new Cofre(this));
        t = banco.titulo(tipo, id);
        if (t == null || conta == null) {
            finish();
            return;
        }
        boolean serie = Titulo.ehSerie(tipo);
        LinearLayout r = new LinearLayout(this);
        r.setPadding(px(32), px(26), px(32), px(20));
        capa = new Capa(this, px(serie ? 150 : 230));
        capa.por(t, null, 0, 0);
        capa.nome.setVisibility(View.GONE);
        r.addView(capa, new LinearLayout.LayoutParams(px(serie ? 150 : 230), -2));
        LinearLayout d = new LinearLayout(this);
        d.setOrientation(LinearLayout.VERTICAL);
        nome = Telas.texto(this, 26, Telas.TEXTO);
        nome.setSingleLine(false);
        nome.setMaxLines(2);
        d.addView(nome);
        dados = Telas.texto(this, 15, Telas.DESTAQUE);
        d.addView(dados);
        botoes = new LinearLayout(this);
        botoes.setPadding(0, px(10), 0, px(8));
        d.addView(botoes);
        sinopse = Telas.texto(this, 15, Telas.TEXTO);
        sinopse.setSingleLine(false);
        sinopse.setMaxLines(serie ? 3 : 9);
        d.addView(sinopse);
        elenco = Telas.texto(this, 13, Telas.FRACO);
        elenco.setSingleLine(false);
        elenco.setMaxLines(serie ? 1 : 3);
        elenco.setPadding(0, px(6), 0, px(6));
        d.addView(elenco);
        if (serie) {
            LinearLayout l = new LinearLayout(this);
            temps = Telas.lista(this);
            temps.setAdapter(aTemp);
            l.addView(temps, new LinearLayout.LayoutParams(px(140), -1));
            FrameLayout f = new FrameLayout(this);
            eps = Telas.lista(this);
            eps.setAdapter(aEp);
            f.addView(eps, new FrameLayout.LayoutParams(-1, -1));
            estado = Telas.texto(this, 15, Telas.FRACO);
            estado.setSingleLine(false);
            estado.setGravity(Gravity.CENTER);
            estado.setText("Carregando episódios…");
            f.addView(estado, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout.LayoutParams pe = new LinearLayout.LayoutParams(0, -1, 1);
            pe.leftMargin = px(12);
            l.addView(f, pe);
            d.addView(l, new LinearLayout.LayoutParams(-1, 0, 1));
            View.OnFocusChangeListener fo =
                    (v, x) -> {
                        aTemp.notifyDataSetChanged();
                        aEp.notifyDataSetChanged();
                    };
            temps.setOnFocusChangeListener(fo);
            eps.setOnFocusChangeListener(fo);
            temps.setOnItemSelectedListener(
                    new Principal.Selecao() {
                        void em(int i) {
                            if (temps.hasFocus() && numeros.get(i) != temp)
                                abrirTemporada(numeros.get(i), -1);
                            aTemp.notifyDataSetChanged();
                        }
                    });
            temps.setOnItemClickListener((a, v, i, x) -> {
                abrirTemporada(numeros.get(i), -1);
                eps.requestFocus();
            });
            eps.setOnItemSelectedListener(
                    new Principal.Selecao() {
                        void em(int i) {
                            aEp.notifyDataSetChanged();
                        }
                    });
            eps.setOnItemClickListener((a, v, i, x) -> escolher(daTemp.get(i)));
            eps.setOnItemLongClickListener((a, v, i, x) -> {
                opcoesEp(daTemp.get(i));
                return true;
            });
        }
        LinearLayout.LayoutParams pd = new LinearLayout.LayoutParams(0, -1, 1);
        pd.leftMargin = px(28);
        r.addView(d, pd);
        setContentView(r);
        buscar();
    }

    int px(float d) {
        return Telas.px(this, d);
    }

    void textos() {
        nome.setText(t.nome);
        String s = Acervo.resumo(t);
        if (duracao > 0) s += "  ·  " + duracao / 60000 + " min";
        dados.setText(s);
        sinopse.setText(t.sinopse == null || t.sinopse.isEmpty() ? "Sem sinopse." : t.sinopse);
        elenco.setText(t.elenco == null || t.elenco.isEmpty() ? "" : "Elenco: " + t.elenco);
    }

    private void falhou(String mensagem) {
        h.post(() -> {
            if (isDestroyed()) return;
            if (estado != null) estado.setText(mensagem);
            else if (local)
                new AlertDialog.Builder(this)
                        .setTitle("TitoFlix Local")
                        .setMessage(mensagem)
                        .setPositiveButton("OK", null)
                        .show();
        });
    }

    void buscar() {
        App.consulta.execute(() -> {
            try {
                Local s = local ? Local.de(new Cofre(this)) : null;
                if (local && s == null) throw new Local.Recusada();
                if (!Titulo.ehSerie(tipo)) {
                    Catalogo.Ficha f = local ? s.ficha(banco, id) : Catalogo.filme(conta, id);
                    h.post(() -> {
                        duracao = f.duracao;
                        if (t.sinopse == null) t.sinopse = f.sinopse;
                        if (t.elenco == null) t.elenco = f.elenco;
                        if (t.genero == null) t.genero = f.genero;
                        textos();
                    });
                } else {
                    List<Titulo.Episodio> l =
                            local ? s.episodios(banco, id) : Catalogo.episodios(conta, id);
                    final Map<Long, long[]> vs = banco.vistos(tipo, id);
                    h.post(() -> {
                        todos = l;
                        if (local) vistos = vs;
                        TreeSet<Integer> n =
                                new TreeSet<>(Comparator.comparingInt(x -> x == 0 ? 9999 : x));
                        for (Titulo.Episodio e : l) n.add(e.temporada);
                        numeros = new ArrayList<>(n);
                        estado.setText(
                                l.isEmpty() ? "O servidor não enviou episódios desta série." : "");
                        aTemp.notifyDataSetChanged();
                        if (!l.isEmpty()) {
                            montarBotoes();
                            mirar();
                        }
                    });
                }
            } catch (Rede.Falha e) {
                falhou(e.getMessage());
            } catch (java.io.IOException e) {
                falhou("Falha ao buscar os episódios.");
            }
        });
    }

    /**
     * Ao entrar e ao voltar do video, deixa selecionado o episodio em andamento (ou o proximo).
     * Espera ter a lista e o andamento.
     */
    void mirar() {
        if (!mirar || !lido || todos.isEmpty()) return;
        mirar = false;
        boolean tem = ret != null && numeros.contains(ret.temporada);
        abrirTemporada(tem ? ret.temporada : numeros.get(0), tem ? ret.episodio : -1);
        temps.setSelection(numeros.indexOf(temp));
        eps.requestFocus();
    }

    /** Episodio pela metade: pergunta se continua ou recomeca. */
    void escolher(Titulo.Episodio e) {
        long[] v = vistos.get(e.id);
        if (v == null || v[0] <= 0 || Banco.terminou(v[0], v[1])) {
            tocar(e, false);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(e.numero + ". " + e.nome)
                .setItems(
                        new String[] {"Continuar de " + Titulo.tempo(v[0]), "Assistir do início"},
                        (d, w) -> tocar(e, w == 0))
                .show();
    }

    void abrirTemporada(int n, long episodio) {
        temp = n;
        daTemp = new ArrayList<>();
        int p = 0;
        for (Titulo.Episodio e : todos)
            if (e.temporada == n) {
                if (e.id == episodio) p = daTemp.size();
                daTemp.add(e);
            }
        aEp.notifyDataSetChanged();
        eps.setSelection(p);
    }

    private Button botao(String s, Runnable r) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setText(s);
        b.setTextColor(Telas.TEXTO);
        b.setPadding(px(18), 0, px(18), 0);
        b.setBackground(Telas.caixa(this, Telas.ATIVO, 6));
        b.setOnFocusChangeListener((v, f) -> {
            v.setBackground(Telas.caixa(this, f ? Telas.DESTAQUE : Telas.ATIVO, 6));
            b.setTextColor(f ? 0xFF000000 : Telas.TEXTO);
        });
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, px(42));
        p.rightMargin = px(10);
        botoes.addView(b, p);
        return b;
    }

    void montarBotoes() {
        boolean tinha = botoes.hasFocus() || botoes.getChildCount() == 0;
        botoes.removeAllViews();
        if (!Titulo.ehSerie(tipo)) {
            if (ret != null && ret.pos > 0) {
                botao("Continuar de " + Titulo.tempo(ret.pos), () -> tocarFilme(false));
                botao("Do começo", () -> tocarFilme(true));
            } else botao("Assistir", () -> tocarFilme(true));
        } else if (ret != null)
            botao(
                    (ret.pos > 0 ? "Continuar" : "Assistir")
                            + " T"
                            + ret.temporada
                            + " E"
                            + ret.numero,
                    () -> {
                        ret.titulo = t;
                        Exibir.abrir(this, ret);
                    });
        else if (!todos.isEmpty())
            botao(
                    "Assistir T" + todos.get(0).temporada + " E" + todos.get(0).numero,
                    () -> tocar(todos.get(0), true));
        botao(
                t.favorito ? "★ Remover dos favoritos" : "☆ Favoritar",
                () -> {
                    t.favorito = !t.favorito;
                    boolean f = t.favorito;
                    App.banco.execute(() -> banco.favoritar(tipo, id, f));
                    if (local) Local.favoritar(this, id, f);
                    Button x = (Button) botoes.getChildAt(botoes.getChildCount() - 1);
                    x.setText(f ? "★ Remover dos favoritos" : "☆ Favoritar");
                });
        if (tinha) botoes.getChildAt(0).requestFocus();
    }

    void tocarFilme(boolean zero) {
        Titulo.Retomada r = new Titulo.Retomada();
        r.tipo = tipo;
        r.item = r.episodio = id;
        r.ext = t.ext;
        r.titulo = t;
        if (!zero) {
            r.pos = ret.pos;
            r.dur = ret.dur;
        }
        Exibir.abrir(this, r);
    }

    void tocar(Titulo.Episodio e, boolean retomar) {
        Titulo.Retomada r = new Titulo.Retomada();
        r.tipo = tipo;
        r.item = id;
        r.episodio = e.id;
        r.temporada = e.temporada;
        r.numero = e.numero;
        r.nomeEp = e.nome;
        r.ext = e.ext;
        r.titulo = t;
        long[] v = vistos.get(e.id);
        if (retomar && v != null && !Banco.terminou(v[0], v[1])) {
            r.pos = v[0];
            r.dur = v[1];
        }
        Exibir.abrir(this, r);
    }

    void opcoesEp(Titulo.Episodio e) {
        long[] v = vistos.get(e.id);
        boolean fim = v != null && Banco.terminou(v[0], v[1]);
        new AlertDialog.Builder(this)
                .setTitle(e.numero + ". " + e.nome)
                .setItems(
                        new String[] {
                            "Assistir do começo",
                            fim ? "Marcar como não visto" : "Marcar como visto"
                        },
                        (d, w) -> {
                            if (w == 0) {
                                tocar(e, false);
                                return;
                            }
                            if (local) Local.marcar(this, e.id, !fim);
                            App.banco.execute(() -> {
                                banco.marcarVisto(tipo, e.id, id, !fim);
                                Map<Long, long[]> m = banco.vistos(tipo, id);
                                h.post(() -> {
                                    vistos = m;
                                    aEp.notifyDataSetChanged();
                                });
                            });
                        })
                .show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (t == null) return;
        mirar = Titulo.ehSerie(tipo);
        lido = false;
        if (!App.liberado && banco.tituloBloqueado(tipo, id)) {
            finish();
            return;
        }
        textos();
        App.banco.execute(() -> { // mesma fila que grava o andamento: le depois da gravacao
            Titulo.Retomada x = banco.retomada(tipo, id);
            Map<Long, long[]> m = Titulo.ehSerie(tipo) ? banco.vistos(tipo, id) : vistos;
            h.post(() -> {
                if (isDestroyed()) return;
                ret = x;
                vistos = m;
                lido = true;
                if (Titulo.ehSerie(tipo)) aEp.notifyDataSetChanged();
                montarBotoes();
                mirar();
            });
        });
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean d = e.getAction() == KeyEvent.ACTION_DOWN;
        if (d && eps != null) {
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT && temps.hasFocus()) {
                if (!daTemp.isEmpty()) eps.requestFocus();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT && eps.hasFocus()) {
                temps.requestFocus();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN && botoes.hasFocus()) {
                if (!daTemp.isEmpty()) eps.requestFocus();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP
                    && (eps.hasFocus() && eps.getSelectedItemPosition() <= 0
                            || temps.hasFocus() && temps.getSelectedItemPosition() <= 0)) {
                if (botoes.getChildCount() > 0) botoes.getChildAt(0).requestFocus();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    private LinearLayout linha(int alt) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(px(10), 0, px(10), 0);
        l.setLayoutParams(new AbsListView.LayoutParams(-1, px(alt)));
        l.addView(Telas.texto(this, 15, Telas.TEXTO), new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(Telas.texto(this, 12, Telas.FRACO));
        return l;
    }

    final BaseAdapter aTemp =
            new BaseAdapter() {
                public int getCount() {
                    return numeros.size();
                }

                public Object getItem(int i) {
                    return i;
                }

                public long getItemId(int i) {
                    return i;
                }

                public View getView(int i, View v, ViewGroup g) {
                    LinearLayout l = v == null ? linha(38) : (LinearLayout) v;
                    ((TextView) l.getChildAt(0))
                            .setText(
                                    numeros.get(i) == 0
                                            ? "Especiais"
                                            : "Temporada " + numeros.get(i));
                    Telas.pintar(
                            l,
                            temps.hasFocus() && temps.getSelectedItemPosition() == i,
                            numeros.get(i) == temp);
                    return l;
                }
            };
    final BaseAdapter aEp =
            new BaseAdapter() {
                public int getCount() {
                    return daTemp.size();
                }

                public Object getItem(int i) {
                    return i;
                }

                public long getItemId(int i) {
                    return i;
                }

                public View getView(int i, View v, ViewGroup g) {
                    LinearLayout l = v == null ? linha(38) : (LinearLayout) v;
                    Titulo.Episodio e = daTemp.get(i);
                    long[] x = vistos.get(e.id);
                    TextView a = (TextView) l.getChildAt(0), b = (TextView) l.getChildAt(1);
                    boolean fim = x != null && Banco.terminou(x[0], x[1]);
                    a.setText(e.numero + ". " + e.nome);
                    a.setTextColor(fim ? Telas.FRACO : Telas.TEXTO);
                    b.setText(
                            fim
                                    ? "✓ visto"
                                    : x != null && x[1] > 0
                                            ? "faltam " + (x[1] - x[0]) / 60000 + " min"
                                            : e.duracao > 0 ? e.duracao / 60000 + " min" : "");
                    Telas.pintar(l, eps.hasFocus() && eps.getSelectedItemPosition() == i, false);
                    return l;
                }
            };
}
