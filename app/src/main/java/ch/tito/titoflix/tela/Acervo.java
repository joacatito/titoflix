package ch.tito.titoflix.tela;

import android.app.*;
import android.content.Intent;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;

import ch.tito.titoflix.App;
import ch.tito.titoflix.dados.Banco;
import ch.tito.titoflix.dados.Cofre;
import ch.tito.titoflix.dados.Conta;
import ch.tito.titoflix.regra.Canal;
import ch.tito.titoflix.regra.Titulo;
import ch.tito.titoflix.servico.Catalogo;
import ch.tito.titoflix.servico.Local;

import java.util.*;

/** Categorias | capas, para filmes ou series. */
public class Acervo extends Activity {
    static final String BUSCAR = "*buscar";
    static final String[] NOMES = {"Mais recentes", "A–Z", "Melhor nota"};
    boolean local;
    int tipo, ordem, versao, vez;
    Banco banco;
    Cofre cofre;
    Conta conta;
    String catAtual = Banco.TODOS, busca;
    long[] ids = {};
    List<Canal.Categoria> cats = new ArrayList<>();
    ListView lista;
    GridView grade;
    TextView nome, dados, sinopse, vazio;
    final Handler h = new Handler(Looper.getMainLooper());
    final android.util.LruCache<Long, Object[]> lidos = new android.util.LruCache<>(80);
    final Runnable
            trocar =
                    () -> {
                        busca = null;
                        carregar(false);
                    },
            detalhe = this::mostrarDetalhe;
    final Runnable pulso =
            new Runnable() {
                public void run() {
                    if (vez != Catalogo.vez) {
                        vez = Catalogo.vez;
                        carregarCategorias(false);
                    } else if (ids.length == 0 && estado() != null) vazio.setText(estado());
                    h.postDelayed(this, 1000);
                }
            };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        tipo = getIntent().getIntExtra("tipo", 1);
        local = Titulo.ehLocal(tipo);
        banco = Banco.de(this);
        cofre = new Cofre(this);
        conta = Conta.carregar(cofre);
        if (conta == null) {
            finish();
            return;
        }
        ordem = cofre.p.getInt("ordem" + tipo, 0);
        LinearLayout r = new LinearLayout(this);
        r.setPadding(px(24), px(20), px(24), 0);
        LinearLayout e = new LinearLayout(this);
        e.setOrientation(LinearLayout.VERTICAL);
        TextView marca = Telas.texto(this, 20, Telas.DESTAQUE);
        marca.setText(local ? "TitoFlix Local" : tipo == 1 ? "Filmes" : "Séries");
        marca.setPadding(px(10), 0, 0, px(8));
        e.addView(marca);
        lista = Telas.lista(this);
        lista.setAdapter(aCat);
        e.addView(lista, new LinearLayout.LayoutParams(-1, 0, 1));
        r.addView(e, new LinearLayout.LayoutParams(px(212), -1));
        LinearLayout d = new LinearLayout(this);
        d.setOrientation(LinearLayout.VERTICAL);
        nome = Telas.texto(this, 20, Telas.TEXTO);
        d.addView(nome);
        dados = Telas.texto(this, 13, Telas.DESTAQUE);
        d.addView(dados);
        sinopse = Telas.texto(this, 13, Telas.FRACO);
        sinopse.setSingleLine(false);
        sinopse.setLines(2);
        sinopse.setMaxLines(2);
        d.addView(sinopse);
        LinearLayout.LayoutParams ps = new LinearLayout.LayoutParams(-1, -2);
        ps.bottomMargin = px(6);
        sinopse.setLayoutParams(ps);
        FrameLayout f = new FrameLayout(this);
        grade = new GridView(this);
        grade.setNumColumns(5);
        grade.setHorizontalSpacing(px(14));
        grade.setVerticalSpacing(px(12));
        grade.setSelector(new Anel(getResources().getDisplayMetrics().density));
        grade.setDrawSelectorOnTop(true);
        grade.setVerticalScrollBarEnabled(false);
        grade.setClipToPadding(false);
        grade.setPadding(0, px(2), 0, px(20));
        grade.setAdapter(aGrade);
        f.addView(grade, new FrameLayout.LayoutParams(-1, -1));
        vazio = Telas.texto(this, 16, Telas.FRACO);
        vazio.setSingleLine(false);
        vazio.setGravity(Gravity.CENTER);
        f.addView(vazio, new FrameLayout.LayoutParams(-1, -1));
        d.addView(f, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout.LayoutParams pd = new LinearLayout.LayoutParams(0, -1, 1);
        pd.leftMargin = px(16);
        r.addView(d, pd);
        setContentView(r);
        lista.setOnItemSelectedListener(
                new Principal.Selecao() {
                    void em(int i) {
                        aCat.notifyDataSetChanged();
                        String id = cats.get(i).id;
                        if (!id.equals(catAtual) && !id.equals(BUSCAR)) {
                            catAtual = id;
                            h.removeCallbacks(trocar);
                            h.postDelayed(trocar, 300);
                        }
                    }
                });
        lista.setOnFocusChangeListener((v, x) -> aCat.notifyDataSetChanged());
        lista.setOnItemClickListener((a, v, i, id) -> clicar(cats.get(i)));
        lista.setOnItemLongClickListener((a, v, i, id) -> {
            opcoesCategoria(cats.get(i));
            return true;
        });
        grade.setOnItemSelectedListener(
                new Principal.Selecao() {
                    void em(int i) {
                        h.removeCallbacks(detalhe);
                        h.postDelayed(detalhe, 120);
                    }
                });
        grade.setOnItemClickListener((a, v, i, id) -> escolher(ids[i]));
        grade.setOnItemLongClickListener((a, v, i, id) -> {
            opcoes(ids[i]);
            return true;
        });
        vez = Catalogo.vez;
        carregarCategorias(true);
    }

    String estado() {
        return local ? Local.estado : Catalogo.estado;
    }

    int px(float d) {
        return Telas.px(this, d);
    }

    void carregarCategorias(boolean inicio) {
        App.consulta.execute(() -> {
            List<Canal.Categoria> l = new ArrayList<>();
            l.add(cat(BUSCAR, "Buscar"));
            l.add(cat(Banco.CONTINUAR, "Continue assistindo"));
            l.add(cat(Banco.FAVORITOS, "Favoritos"));
            l.add(
                    cat(
                            Banco.TODOS,
                            local ? "Tudo" : tipo == 1 ? "Todos os filmes" : "Todas as séries"));
            for (Canal.Categoria k : banco.categorias(tipo)) {
                k.nome = k.nome.replaceFirst("(?i)^\\s*(filmes?|s[eé]ries?)\\s*[|:-]\\s*", "");
                l.add(k);
            }
            h.post(() -> {
                if (isDestroyed()) return;
                cats = l;
                aCat.notifyDataSetChanged();
                int p = 0;
                for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(catAtual)) p = i;
                if (inicio) lista.requestFocus();
                lista.setSelection(p);
                carregar(!inicio);
            });
        });
    }

    private static Canal.Categoria cat(String id, String n) {
        Canal.Categoria k = new Canal.Categoria();
        k.id = id;
        k.nome = n;
        return k;
    }

    /** manter: volta ao mesmo titulo, para a tela nao pular ao voltar de um filme. */
    void carregar(boolean manter) {
        final String c = catAtual, q = busca;
        final int v = ++versao, o = ordem;
        final boolean lib = App.liberado;
        int s = grade.getSelectedItemPosition();
        final long atual = manter && s >= 0 && s < ids.length ? ids[s] : -1;
        final int pos = s;
        App.consulta.execute(() -> {
            boolean presa = !lib && banco.bloqueada(tipo, c);
            long[] l = presa ? new long[0] : banco.ids(tipo, c, q, lib, o);
            h.post(() -> {
                if (v != versao || isDestroyed()) return;
                boolean foco = grade.hasFocus();
                ids = l;
                lidos.evictAll();
                aGrade.notifyDataSetChanged();
                int p = 0;
                if (manter) {
                    p = Math.max(0, Math.min(pos, l.length - 1));
                    for (int i = 0; i < l.length; i++)
                        if (l[i] == atual) {
                            p = i;
                            break;
                        }
                }
                if (l.length > 0) grade.setSelection(p);
                else if (foco) lista.requestFocus();
                vazio.setVisibility(l.length == 0 ? View.VISIBLE : View.GONE);
                vazio.setText(
                        presa
                                ? "Categoria bloqueada.\nAperte OK para digitar o PIN."
                                : q != null
                                        ? "Nada encontrado para \"" + q + "\"."
                                        : c.equals(Banco.CONTINUAR)
                                                ? "O que você começar a assistir aparece aqui."
                                                : c.equals(Banco.FAVORITOS)
                                                        ? "Sem favoritos ainda.\n"
                                                                + "Segure OK em uma capa para"
                                                                + " adicionar."
                                                        : estado() != null
                                                                ? estado()
                                                                : local && Local.erro != null
                                                                        ? Local.erro
                                                                        : !local
                                                                                        && Catalogo
                                                                                                        .erro
                                                                                                != null
                                                                                ? Catalogo.erro
                                                                                        + "\n"
                                                                                        + "Tente em"
                                                                                        + " Configurações"
                                                                                        + " > Atualizar"
                                                                                        + " tudo."
                                                                                : "Nada aqui.");
                if (q != null && l.length > 0) grade.requestFocus();
                mostrarDetalhe();
            });
        });
    }

    /** { Titulo, Retomada } com cache curto. */
    Object[] ler(long id) {
        Object[] o = lidos.get(id);
        if (o == null) lidos.put(id, o = ambos(banco.tipoDe(tipo, id), id));
        return o;
    }

    private Object[] ambos(int t, long id) {
        return new Object[] {banco.titulo(t, id), banco.retomada(t, id)};
    }

    static String resumo(Titulo t) {
        StringBuilder s = new StringBuilder();
        if (t.ano != null) s.append(t.ano);
        if (t.nota > 0)
            s.append(s.length() > 0 ? "  ·  " : "")
                    .append("★ ")
                    .append(String.format(new Locale("pt", "BR"), "%.1f", t.nota));
        if (t.genero != null) s.append(s.length() > 0 ? "  ·  " : "").append(t.genero);
        return s.toString();
    }

    void mostrarDetalhe() {
        int i = grade.getSelectedItemPosition();
        Titulo t = i >= 0 && i < ids.length ? (Titulo) ler(ids[i])[0] : null;
        nome.setText(t == null ? "" : t.nome + (t.favorito ? "  ★" : ""));
        dados.setText(t == null ? "" : resumo(t));
        sinopse.setText(t == null ? "" : t.sinopse == null ? "Sem sinopse." : t.sinopse);
    }

    void clicar(Canal.Categoria k) {
        if (k.id.equals(BUSCAR)) {
            Telas.digitar(
                    this,
                    local
                            ? "Buscar no TitoFlix Local"
                            : tipo == 1 ? "Buscar filme" : "Buscar série",
                    InputType.TYPE_CLASS_TEXT,
                    0,
                    s -> {
                        if (s.trim().isEmpty()) return;
                        catAtual = Banco.TODOS;
                        busca = s.trim();
                        carregar(false);
                    });
            return;
        }
        if (k.bloqueada && !App.liberado) {
            Telas.pedirPin(
                    this,
                    cofre,
                    () -> {
                        App.liberado = true;
                        catAtual = k.id;
                        busca = null;
                        carregar(false);
                    });
            return;
        }
        if (!k.id.equals(catAtual) || busca != null) {
            catAtual = k.id;
            busca = null;
            carregar(false);
        }
        if (ids.length > 0) grade.requestFocus();
    }

    void opcoesCategoria(Canal.Categoria k) {
        List<String> n = new ArrayList<>();
        for (int i = 0; i < 3; i++) n.add((i == ordem ? "● " : "○ ") + "Ordenar: " + NOMES[i]);
        if (!k.id.startsWith("*"))
            n.add(k.bloqueada ? "Desbloquear categoria" : "Bloquear com PIN");
        new AlertDialog.Builder(this)
                .setTitle(k.nome)
                .setItems(
                        n.toArray(new String[0]),
                        (d, w) -> {
                            if (w < 3) {
                                ordem = w;
                                cofre.p.edit().putInt("ordem" + tipo, w).apply();
                                carregar(false);
                                return;
                            }
                            Telas.pedirPin(
                                    this,
                                    cofre,
                                    () -> {
                                        boolean b = !k.bloqueada;
                                        if (b) App.liberado = false;
                                        App.banco.execute(() -> {
                                            banco.bloquear(tipo, k.id, b);
                                            h.post(() -> carregarCategorias(false));
                                        });
                                    });
                        })
                .show();
    }

    void escolher(long id) {
        Object[] o = ler(id);
        if (o[0] == null) return;
        if (catAtual.equals(Banco.CONTINUAR) && o[1] != null) {
            ((Titulo.Retomada) o[1]).titulo = (Titulo) o[0];
            Exibir.abrir(this, (Titulo.Retomada) o[1]);
            return;
        }
        startActivity(
                new Intent(this, Detalhe.class)
                        .putExtra("tipo", ((Titulo) o[0]).tipo)
                        .putExtra("id", id));
    }

    static void perguntarContinuar(Activity a, Titulo t, Runnable depois) {
        new AlertDialog.Builder(a)
                .setTitle(t.nome)
                .setMessage("Remover de Continue assistindo?")
                .setPositiveButton(
                        "Remover",
                        (d, w) ->
                                App.banco.execute(() -> {
                                    if (Titulo.ehLocal(t.tipo))
                                        Local.tirar(a, Banco.de(a).retomada(t.tipo, t.id));
                                    Banco.de(a).tirarDeContinuar(t.tipo, t.id);
                                    App.tela.post(depois);
                                }))
                .setNegativeButton("Cancelar", null)
                .setNeutralButton(
                        "Ver detalhes",
                        (d, w) ->
                                a.startActivity(
                                        new Intent(a, Detalhe.class)
                                                .putExtra("tipo", t.tipo)
                                                .putExtra("id", t.id)))
                .show();
    }

    void opcoes(long id) {
        Titulo t = (Titulo) ler(id)[0];
        if (t == null) return;
        if (catAtual.equals(Banco.CONTINUAR)) {
            perguntarContinuar(this, t, () -> carregar(true));
            return;
        }
        if (catAtual.equals(Banco.FAVORITOS)) {
            new AlertDialog.Builder(this)
                    .setTitle(t.nome)
                    .setMessage("Remover dos favoritos?")
                    .setPositiveButton("Remover", (d, w) -> favoritar(t))
                    .setNegativeButton("Cancelar", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(t.nome)
                .setItems(
                        new String[] {
                            t.favorito ? "Remover dos favoritos" : "Adicionar aos favoritos"
                        },
                        (d, w) -> favoritar(t))
                .show();
    }

    void favoritar(Titulo t) {
        boolean f = !t.favorito;
        t.favorito = f;
        Telas.avisar(this, f ? "Adicionado aos favoritos." : "Removido dos favoritos.");
        if (local) Local.favoritar(this, t.id, f);
        App.banco.execute(() -> {
            banco.favoritar(t.tipo, t.id, f);
            h.post(() -> {
                if (catAtual.equals(Banco.FAVORITOS)) carregar(true);
                else {
                    mostrarDetalhe();
                    aGrade.notifyDataSetChanged();
                }
            });
        });
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean desce = e.getAction() == KeyEvent.ACTION_DOWN;
        if (grade == null) return super.dispatchKeyEvent(e);
        if (k == KeyEvent.KEYCODE_PROG_GREEN) {
            int i = grade.getSelectedItemPosition();
            if (desce && e.getRepeatCount() == 0 && grade.hasFocus() && i >= 0 && i < ids.length) {
                Titulo t = (Titulo) ler(ids[i])[0];
                if (t != null) favoritar(t);
            }
            return true;
        }
        if (desce && k == KeyEvent.KEYCODE_DPAD_RIGHT && lista.hasFocus()) {
            if (ids.length > 0) grade.requestFocus();
            return true;
        }
        if (desce
                && k == KeyEvent.KEYCODE_DPAD_LEFT
                && grade.hasFocus()
                && grade.getSelectedItemPosition() % 5 == 0) {
            if (e.getRepeatCount() == 0) lista.requestFocus();
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK && grade.hasFocus()) {
            if (!desce) lista.requestFocus();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private boolean voltando;

    @Override
    protected void onStart() {
        super.onStart();
        if (grade == null) return;
        pulso.run();
        if (local) Local.atualizar(this, false);
        else Catalogo.atualizar(this, conta, false);
        if (voltando) App.banco.execute(() -> h.post(() -> carregar(true)));
        voltando = true;
    }

    @Override
    protected void onStop() {
        super.onStop();
        h.removeCallbacks(pulso);
    }

    final BaseAdapter aCat =
            new BaseAdapter() {
                public int getCount() {
                    return cats.size();
                }

                public Object getItem(int i) {
                    return i;
                }

                public long getItemId(int i) {
                    return i;
                }

                public View getView(int i, View v, ViewGroup g) {
                    LinearLayout r = (LinearLayout) v;
                    if (r == null) {
                        r = new LinearLayout(Acervo.this);
                        r.setGravity(Gravity.CENTER_VERTICAL);
                        r.setPadding(px(10), 0, px(10), 0);
                        r.setLayoutParams(new AbsListView.LayoutParams(-1, px(38)));
                        r.addView(
                                Telas.texto(Acervo.this, 15, Telas.TEXTO),
                                new LinearLayout.LayoutParams(0, -2, 1));
                        r.addView(Telas.texto(Acervo.this, 12, Telas.FRACO));
                    }
                    Canal.Categoria k = cats.get(i);
                    ((TextView) r.getChildAt(0))
                            .setText(
                                    (k.bloqueada ? "🔒 " : k.id.equals(Banco.FAVORITOS) ? "★ " : "")
                                            + k.nome);
                    ((TextView) r.getChildAt(1)).setText(k.total > 0 ? "" + k.total : "");
                    Telas.pintar(
                            r,
                            lista.hasFocus() && lista.getSelectedItemPosition() == i,
                            k.id.equals(catAtual));
                    return r;
                }
            };
    final BaseAdapter aGrade =
            new BaseAdapter() {
                public int getCount() {
                    return ids.length;
                }

                public Object getItem(int i) {
                    return i;
                }

                public long getItemId(int i) {
                    return i;
                }

                public View getView(int i, View v, ViewGroup g) {
                    Capa c = v == null ? new Capa(Acervo.this, px(124)) : (Capa) v;
                    Object[] o = ler(ids[i]);
                    Titulo.Retomada r = (Titulo.Retomada) o[1];
                    c.por(
                            (Titulo) o[0],
                            r != null && Titulo.ehSerie(r.tipo)
                                    ? "T" + r.temporada + " E" + r.numero
                                    : null,
                            r == null ? 0 : r.pos,
                            r == null ? 0 : r.dur);
                    return c;
                }
            };
}
