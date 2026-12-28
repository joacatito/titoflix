package ch.tito.titoflix.tela;

import android.app.*;
import android.content.Intent;
import android.os.*;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.*;
import android.widget.*;

import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.ui.*;

import ch.tito.titoflix.App;
import ch.tito.titoflix.dados.Banco;
import ch.tito.titoflix.dados.Cofre;
import ch.tito.titoflix.dados.Conta;
import ch.tito.titoflix.regra.Canal;
import ch.tito.titoflix.regra.Fuso;
import ch.tito.titoflix.regra.Nome;
import ch.tito.titoflix.servico.Catalogo;
import ch.tito.titoflix.servico.GuiaExtra;
import ch.tito.titoflix.servico.Legendas;
import ch.tito.titoflix.servico.Listas;
import ch.tito.titoflix.servico.Local;

import java.util.*;

/** Categorias | canais | video pequeno + guia. OK toca; OK de novo abre em tela cheia. */
@UnstableApi
public class Principal extends Activity {
    static final String BUSCAR = "*buscar", AJUSTES = "*ajustes";
    Cofre cofre;
    Conta conta;
    Banco banco;
    Tocador tocador;
    PlayerView video;
    FrameLayout raiz, faixaInfo;
    LinearLayout navegador;
    ListView listaCat, listaCan;
    TextView mensagem, guiaNome, guiaAtual, guiaDesc, guiaLista, vazio, relogio;
    TextView infoNome, infoAgora, infoDepois;
    ProgressBar infoBarra;
    ImageView infoLogo;
    List<Canal.Categoria> cats = new ArrayList<>();
    List<Canal> canais = new ArrayList<>(), fila = new ArrayList<>();
    String catAtual = Banco.TODOS;
    Canal tocando, movendo;
    List<Canal> antesDeMover;
    boolean engolir;
    int posFila;
    boolean cheia, segurou, baixando;
    String digitos = "";
    int versao;
    final Handler h = new Handler(Looper.getMainLooper());
    final Adaptador aCat = new Adaptador(true), aCan = new Adaptador(false);
    final Runnable esconderInfo = () -> faixaInfo.setVisibility(View.GONE),
            trocarCat = this::carregarCanais,
            mostrarGuia = this::guiaDoFoco,
            irNumero = this::irParaNumero;
    final Runnable minuto =
            new Runnable() {
                public void run() {
                    relogio.setText(DateFormat.format("HH:mm", new Date()));
                    aCan.notifyDataSetChanged();
                    guiaDoFoco();
                    h.postDelayed(this, 60000 - System.currentTimeMillis() % 60000);
                }
            };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        cofre = new Cofre(this);
        conta = Conta.carregar(cofre);
        banco = Banco.de(this);
        if (conta == null) {
            startActivity(new Intent(this, Entrar.class));
            finish();
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        montar();
        carregarCategorias(true);
    }

    int px(float d) {
        return Telas.px(this, d);
    }

    // ================= telas =================
    void montar() {
        raiz = new FrameLayout(this);
        raiz.setBackgroundColor(Telas.FUNDO);
        navegador = new LinearLayout(this);
        navegador.setPadding(px(24), px(20), px(24), px(16));
        LinearLayout col1 = coluna(), col3 = coluna();
        FrameLayout col2 = new FrameLayout(this);
        TextView marca = Telas.texto(this, 20, Telas.DESTAQUE);
        marca.setText("TitoFlix");
        marca.setPadding(px(10), 0, 0, px(8));
        col1.addView(marca);
        listaCat = Telas.lista(this);
        listaCat.setAdapter(aCat);
        col1.addView(listaCat, new LinearLayout.LayoutParams(-1, 0, 1));
        listaCan = Telas.lista(this);
        listaCan.setAdapter(aCan);
        col2.addView(listaCan, new FrameLayout.LayoutParams(-1, -1));
        vazio = Telas.texto(this, 15, Telas.FRACO);
        vazio.setSingleLine(false);
        vazio.setGravity(Gravity.CENTER);
        vazio.setVisibility(View.GONE);
        col2.addView(vazio, new FrameLayout.LayoutParams(-1, -1));
        View espaco = new View(this);
        espaco.setBackgroundColor(0xFF000000);
        col3.addView(espaco, new LinearLayout.LayoutParams(-1, px(194)));
        guiaNome = Telas.texto(this, 18, Telas.TEXTO);
        guiaNome.setPadding(0, px(10), 0, 0);
        col3.addView(guiaNome);
        guiaAtual = Telas.texto(this, 15, Telas.DESTAQUE);
        col3.addView(guiaAtual);
        guiaDesc = Telas.texto(this, 13, Telas.FRACO);
        guiaDesc.setSingleLine(false);
        guiaDesc.setMaxLines(4);
        col3.addView(guiaDesc);
        guiaLista = Telas.texto(this, 14, Telas.TEXTO);
        guiaLista.setSingleLine(false);
        guiaLista.setLineSpacing(px(4), 1);
        guiaLista.setPadding(0, px(8), 0, 0);
        col3.addView(guiaLista, new LinearLayout.LayoutParams(-1, 0, 1));
        relogio = Telas.texto(this, 14, Telas.FRACO);
        relogio.setGravity(Gravity.END);
        col3.addView(relogio, new LinearLayout.LayoutParams(-1, -2));
        navegador.addView(col1, new LinearLayout.LayoutParams(px(212), -1));
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(px(330), -1);
        p2.leftMargin = px(10);
        p2.rightMargin = px(16);
        navegador.addView(col2, p2);
        navegador.addView(col3, new LinearLayout.LayoutParams(px(344), -1));
        raiz.addView(navegador, new FrameLayout.LayoutParams(-1, -1));

        video = new PlayerView(this);
        video.setUseController(false);
        video.setFocusable(false);
        video.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        video.setShutterBackgroundColor(0xFF000000);
        raiz.addView(video);
        mensagem = Telas.texto(this, 15, Telas.TEXTO);
        mensagem.setSingleLine(false);
        mensagem.setGravity(Gravity.CENTER);
        mensagem.setPadding(px(12), px(12), px(12), px(12));
        raiz.addView(mensagem);
        montarInfo();
        posicionar();
        setContentView(raiz);

        listaCat.setOnItemSelectedListener(
                new Selecao() {
                    void em(int i) {
                        aCat.notifyDataSetChanged();
                        String id = cats.get(i).id;
                        if (!id.equals(catAtual) && !id.equals(BUSCAR) && !id.equals(AJUSTES)) {
                            catAtual = id;
                            h.removeCallbacks(trocarCat);
                            h.postDelayed(trocarCat, 250);
                        }
                    }
                });
        listaCan.setOnItemSelectedListener(
                new Selecao() {
                    void em(int i) {
                        aCan.notifyDataSetChanged();
                        h.removeCallbacks(mostrarGuia);
                        h.postDelayed(mostrarGuia, 200);
                    }
                });
        View.OnFocusChangeListener f =
                (v, x) -> {
                    aCat.notifyDataSetChanged();
                    aCan.notifyDataSetChanged();
                };
        listaCat.setOnFocusChangeListener(f);
        listaCan.setOnFocusChangeListener(f);
        listaCat.setOnItemClickListener((a, v, i, id) -> clicarCategoria(cats.get(i)));
        listaCat.setOnItemLongClickListener((a, v, i, id) -> {
            opcoesCategoria(cats.get(i));
            return true;
        });
        listaCan.setOnItemClickListener((a, v, i, id) -> {
            if (tocando != null && tocando.id.equals(canais.get(i).id)) telaCheia(true);
            else {
                fila = canais;
                tocar(i);
            }
        });
        listaCan.setOnItemLongClickListener((a, v, i, id) -> {
            opcoesCanal(canais.get(i));
            return true;
        });
    }

    private LinearLayout coluna() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    abstract static class Selecao implements AdapterView.OnItemSelectedListener {
        abstract void em(int i);

        public void onItemSelected(AdapterView<?> a, View v, int i, long id) {
            em(i);
        }

        public void onNothingSelected(AdapterView<?> a) {}
    }

    void montarInfo() {
        faixaInfo = new FrameLayout(this);
        faixaInfo.setPadding(px(32), px(12), px(32), px(24));
        faixaInfo.setBackground(
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                        new int[] {0xF2000000, 0xCC000000, 0}));
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        infoLogo = new ImageView(this);
        l.addView(infoLogo, new LinearLayout.LayoutParams(px(96), px(60)));
        LinearLayout t = coluna();
        t.setPadding(px(20), px(16), 0, 0);
        infoNome = Telas.texto(this, 24, Telas.TEXTO);
        infoAgora = Telas.texto(this, 17, Telas.DESTAQUE);
        infoDepois = Telas.texto(this, 15, Telas.FRACO);
        infoBarra = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        infoBarra.setMax(1000);
        t.addView(infoNome);
        t.addView(infoAgora);
        t.addView(infoBarra, new LinearLayout.LayoutParams(px(420), px(12)));
        t.addView(infoDepois);
        l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        faixaInfo.addView(l);
        faixaInfo.setVisibility(View.GONE);
        raiz.addView(faixaInfo, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    }

    void posicionar() {
        FrameLayout.LayoutParams v =
                cheia
                        ? new FrameLayout.LayoutParams(-1, -1)
                        : new FrameLayout.LayoutParams(px(344), px(194));
        if (!cheia) {
            v.leftMargin = px(24 + 212 + 10 + 330 + 16);
            v.topMargin = px(20);
        }
        video.setLayoutParams(v);
        mensagem.setLayoutParams(new FrameLayout.LayoutParams(v));
        mensagem.setTextSize(cheia ? 22 : 14);
    }

    void telaCheia(boolean sim) {
        cheia = sim;
        navegador.setVisibility(sim ? View.INVISIBLE : View.VISIBLE);
        posicionar();
        if (sim) {
            raiz.setFocusableInTouchMode(true);
            raiz.requestFocus();
            info();
        } else {
            esconderInfo.run();
            raiz.setFocusableInTouchMode(false);
            raiz.setFocusable(false);
            listaCan.requestFocus();
            for (int i = 0; i < canais.size(); i++)
                if (tocando != null && canais.get(i).id.equals(tocando.id)) {
                    listaCan.setSelection(i);
                    break;
                }
        }
    }

    // ================= dados =================
    void carregarCategorias(boolean inicio) {
        App.banco.execute(() -> {
            List<Canal.Categoria> l = new ArrayList<>();
            l.add(cat(BUSCAR, "Buscar canal"));
            l.add(cat(Banco.FAVORITOS, "Favoritos"));
            l.add(cat(Banco.TODOS, "Todos os canais"));
            l.addAll(banco.categorias());
            l.add(cat(AJUSTES, "Configurações"));
            boolean temFav = !banco.canais(Banco.FAVORITOS, null, false).isEmpty();
            h.post(() -> {
                if (isDestroyed()) return;
                cats = l;
                aCat.notifyDataSetChanged();
                if (inicio) {
                    catAtual = temFav ? Banco.FAVORITOS : Banco.TODOS;
                    listaCat.requestFocus();
                }
                int i = 0;
                for (int n = 0; n < l.size(); n++) if (l.get(n).id.equals(catAtual)) i = n;
                listaCat.setSelection(i);
                carregarCanais();
                if (inicio && getIntent().getBooleanExtra("ajustes", false)) {
                    getIntent().removeExtra("ajustes");
                    ajustes();
                }
            });
        });
    }

    private static Canal.Categoria cat(String id, String nome) {
        Canal.Categoria k = new Canal.Categoria();
        k.id = id;
        k.nome = nome;
        return k;
    }

    void carregarCanais() {
        carregarCanais(null);
    }

    void carregarCanais(String busca) {
        final String c = catAtual;
        final boolean lib = App.liberado;
        final int v = ++versao;
        App.banco.execute(() -> {
            boolean presa = !lib && banco.bloqueada(c);
            List<Canal> l = presa ? new ArrayList<>() : banco.canais(c, busca, lib);
            h.post(() -> {
                if (v != versao || isDestroyed() || movendo != null) return;
                boolean mudou = l.size() != canais.size() || busca != null;
                canais = l;
                aCan.notifyDataSetChanged();
                if (mudou) listaCan.setSelection(0);
                vazio.setVisibility(l.isEmpty() ? View.VISIBLE : View.GONE);
                vazio.setText(
                        presa
                                ? "Categoria bloqueada.\nAperte OK para digitar o PIN."
                                : busca != null
                                        ? "Nenhum canal com \"" + busca + "\"."
                                        : c.equals(Banco.FAVORITOS)
                                                ? "Você ainda não tem favoritos.\n"
                                                        + "Segure OK em um canal para adicionar."
                                                : "Nenhum canal aqui.");
                if (busca != null && !l.isEmpty()) listaCan.requestFocus();
                guiaDoFoco();
            });
        });
    }

    void atualizar(boolean manual) {
        if (baixando) return;
        baixando = true;
        if (manual) Telas.avisar(this, "Atualizando canais e guia…");
        final long agora = System.currentTimeMillis();
        final boolean
                listas =
                        manual
                                || !cofre.p.contains("guia_conferidos")
                                || agora - cofre.p.getLong("listas_em", 0) > 86400000L,
                guia = manual || listas || agora - cofre.p.getLong("guia_em", 0) > 6 * 3600000L;
        final Conta c = conta;
        final boolean vencido = listas || agora - cofre.p.getLong("extra_em", 0) > 86400000L;
        App.rede.execute(() -> {
            String erro = null;
            try {
                if (listas) Listas.entrarEAtualizar(this, c, m -> {});
                if (guia) Listas.atualizarGuia(this, c);
            } catch (java.io.IOException e) {
                erro = e.getMessage();
            }
            final boolean extra = vencido || banco.extraVazio(agora);
            if (extra)
                try {
                    GuiaExtra.atualizar(this);
                } catch (java.io.IOException e) {
                    if (manual && erro == null) erro = e.getMessage();
                }
            final String f = erro;
            h.post(() -> {
                baixando = false;
                if (isDestroyed() || conta != c) return;
                if (f != null) Telas.avisar(this, f);
                else if (manual) {
                    Telas.avisar(
                            this, "Canais e guia atualizados. Filmes e séries continuam baixando.");
                    Catalogo.atualizar(this, conta, true);
                }
                if (extra) carregarCategorias(false);
                else {
                    aCan.notifyDataSetChanged();
                    guiaDoFoco();
                }
                avisarVencimento();
            });
        });
    }

    void avisarVencimento() {
        long v = cofre.p.getLong("vence", 0), falta = v - System.currentTimeMillis();
        if (v > 0 && falta < 3 * 86400000L)
            Telas.avisar(
                    this,
                    falta < 0
                            ? "Sua assinatura venceu."
                            : "Sua assinatura vence em "
                                    + DateFormat.format("dd/MM 'às' HH:mm", v)
                                    + ".");
    }

    // ================= guia =================
    static String horario(long t) {
        return DateFormat.format("HH:mm", t).toString();
    }

    void guiaDoFoco() {
        if (movendo != null) {
            guiaNome.setText(movendo.nome);
            guiaAtual.setText("Movendo este canal");
            guiaDesc.setVisibility(View.VISIBLE);
            guiaDesc.setText("▲ ▼  muda a posição\nOK  solta aqui\nVoltar  cancela");
            guiaLista.setText("");
            return;
        }
        int i = listaCan.getSelectedItemPosition();
        Canal c = i >= 0 && i < canais.size() ? canais.get(i) : null;
        if (c == null) {
            guiaNome.setText("");
            guiaAtual.setText("");
            guiaDesc.setText("");
            guiaLista.setText("");
            return;
        }
        long agora = System.currentTimeMillis();
        List<Canal.Programa> l = banco.programas(c.epg, agora, 8);
        guiaNome.setText(c.nome);
        StringBuilder s = new StringBuilder();
        guiaAtual.setText(
                c.oculto
                        ? "Guia oculto: não é confiável neste canal"
                        : l.isEmpty() ? "Sem guia para este canal" : "");
        guiaDesc.setText("");
        for (Canal.Programa p : l)
            if (p.inicio <= agora) {
                guiaAtual.setText(horario(p.inicio) + "–" + horario(p.fim) + "  " + p.titulo);
                guiaDesc.setText(p.descricao);
            } else s.append(horario(p.inicio)).append("  ").append(p.titulo).append('\n');
        guiaDesc.setVisibility(guiaDesc.length() == 0 ? View.GONE : View.VISIBLE);
        guiaLista.setText(s);
    }

    void info() {
        if (tocando == null) return;
        long agora = System.currentTimeMillis();
        Canal.Programa a = null, d = null;
        for (Canal.Programa p : banco.programas(tocando.epg, agora, 4))
            if (p.inicio <= agora) a = p;
            else if (d == null) d = p;
        infoNome.setText(tocando.num + "  " + tocando.nome + (tocando.favorito ? "  ★" : ""));
        Imagens.por(infoLogo, tocando.icone, px(96));
        infoAgora.setText(
                a == null
                        ? "Sem informação do programa"
                        : horario(a.inicio) + "–" + horario(a.fim) + "  " + a.titulo);
        infoBarra.setVisibility(a == null ? View.GONE : View.VISIBLE);
        if (a != null)
            infoBarra.setProgress((int) (1000 * (agora - a.inicio) / (a.fim - a.inicio)));
        infoDepois.setText(d == null ? "" : "A seguir, " + horario(d.inicio) + "  " + d.titulo);
        faixaInfo.setVisibility(View.VISIBLE);
        h.removeCallbacks(esconderInfo);
        h.postDelayed(esconderInfo, 5000);
    }

    // ================= acoes =================
    void tocar(int i) {
        if (fila.isEmpty()) return;
        posFila = (i % fila.size() + fila.size()) % fila.size();
        tocando = fila.get(posFila);
        if (tocador != null) tocador.tocar(tocando, conta, cofre.p.getBoolean("hls", false));
        aCan.notifyDataSetChanged();
        if (cheia) info();
    }

    void clicarCategoria(Canal.Categoria k) {
        if (k.id.equals(BUSCAR)) {
            Telas.digitar(
                    this,
                    "Buscar canal",
                    InputType.TYPE_CLASS_TEXT,
                    0,
                    s -> {
                        if (s.trim().isEmpty()) return;
                        catAtual = Banco.TODOS;
                        carregarCanais(s.trim());
                    });
            return;
        }
        if (k.id.equals(AJUSTES)) {
            ajustes();
            return;
        }
        if (k.bloqueada && !App.liberado) {
            Telas.pedirPin(
                    this,
                    cofre,
                    () -> {
                        App.liberado = true;
                        catAtual = k.id;
                        carregarCanais();
                        listaCan.requestFocus();
                    });
            return;
        }
        if (!k.id.equals(catAtual)) {
            catAtual = k.id;
            carregarCanais();
        }
        if (!canais.isEmpty()) listaCan.requestFocus();
    }

    void opcoesCategoria(Canal.Categoria k) {
        if (k.id.startsWith("*")) return;
        new AlertDialog.Builder(this)
                .setTitle(k.nome)
                .setItems(
                        new String[] {k.bloqueada ? "Desbloquear categoria" : "Bloquear com PIN"},
                        (d, w) ->
                                Telas.pedirPin(
                                        this,
                                        cofre,
                                        () -> {
                                            boolean b = !k.bloqueada;
                                            if (b) App.liberado = false;
                                            if (b
                                                    && tocando != null
                                                    && k.id.equals(tocando.categoria)) parar();
                                            App.banco.execute(() -> {
                                                banco.bloquear(k.id, b);
                                                h.post(() -> {
                                                    fila = new ArrayList<>();
                                                    carregarCategorias(false);
                                                });
                                            });
                                        }))
                .show();
    }

    void parar() {
        if (tocador != null) tocador.parar();
        tocando = null;
        mensagem.setText("");
    }

    void favoritar(Canal c) {
        c.favorito = !c.favorito;
        final boolean f = c.favorito;
        aCan.notifyDataSetChanged();
        Telas.avisar(
                this,
                f ? c.nome + " adicionado aos favoritos." : c.nome + " removido dos favoritos.");
        App.banco.execute(() -> {
            banco.favoritar(c.id, f);
            h.post(() -> {
                if (catAtual.equals(Banco.FAVORITOS)) carregarCanais();
            });
        });
        if (cheia) info();
    }

    void opcoesCanal(Canal c) {
        if (catAtual.equals(Banco.FAVORITOS)) {
            opcoesFavorito(c);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(c.nome)
                .setItems(
                        new String[] {
                            c.favorito ? "Remover dos favoritos" : "Adicionar aos favoritos",
                            "Ajustar horário do guia",
                            c.oculto ? "Mostrar o guia deste canal" : "Ocultar o guia deste canal"
                        },
                        (d, w) -> {
                            if (w == 0) favoritar(c);
                            else if (w == 1) escolherAjuste(c.nome, c.epg);
                            else ocultarGuia(c);
                        })
                .show();
    }

    // ---- ordem dos favoritos ----
    void mover(Canal c) {
        antesDeMover = canais;
        canais = new ArrayList<>(canais);
        movendo = c;
        listaCan.requestFocus();
        aCan.notifyDataSetChanged();
        guiaDoFoco();
    }

    void deslocar(int passo) {
        int i = canais.indexOf(movendo), n = i + passo;
        if (i < 0 || n < 0 || n >= canais.size()) return;
        Collections.swap(canais, i, n);
        aCan.notifyDataSetChanged();
        listaCan.setSelection(n);
    }

    void soltarCanal(boolean vale) {
        Canal c = movendo;
        List<Canal> antes = antesDeMover;
        movendo = null;
        antesDeMover = null;
        if (vale) ordenar(canais, antes);
        else {
            canais = antes;
            aCan.notifyDataSetChanged();
        }
        listaCan.setSelection(Math.max(0, canais.indexOf(c)));
        guiaDoFoco();
    }

    void ordenar(List<Canal> nova, List<Canal> antes) {
        if (fila == antes) { // NOPMD: e a mesma lista, nao uma igual
            fila = nova;
            int p = 0;
            for (int i = 0; i < nova.size(); i++)
                if (tocando != null && nova.get(i).id.equals(tocando.id)) p = i;
            posFila = p;
        }
        canais = nova;
        aCan.notifyDataSetChanged();
        List<String> ids = new ArrayList<>();
        for (Canal c : nova) ids.add(c.id);
        App.banco.execute(() -> {
            banco.ordenarFavoritos(ids);
            h.post(this::carregarCanais);
        });
    }

    void ordenarTudo() {
        new AlertDialog.Builder(this)
                .setTitle("Ordenar todos os favoritos")
                .setItems(
                        new String[] {"Por nome (A a Z)", "Pelo número do canal"},
                        (d, w) -> {
                            List<Canal> n = new ArrayList<>(canais);
                            n.sort(
                                    w == 0
                                            ? Comparator.comparing(
                                                    (Canal c) -> Nome.simples(c.nome))
                                            : Comparator.comparingInt((Canal c) -> c.num));
                            ordenar(n, canais);
                            listaCan.setSelection(0);
                        })
                .show();
    }

    void opcoesFavorito(Canal c) {
        new AlertDialog.Builder(this)
                .setTitle(c.nome)
                .setItems(
                        new String[] {
                            "Mover na lista",
                            "Mover para o topo",
                            "Ordenar todos…",
                            "Remover dos favoritos",
                            "Guia…"
                        },
                        (d, w) -> {
                            if (w == 0) mover(c);
                            else if (w == 1) {
                                List<Canal> n = new ArrayList<>(canais);
                                if (n.remove(c)) n.add(0, c);
                                ordenar(n, canais);
                                listaCan.setSelection(0);
                            } else if (w == 2) ordenarTudo();
                            else if (w == 3) favoritar(c);
                            else opcoesGuia(c);
                        })
                .show();
    }

    void opcoesGuia(Canal c) {
        new AlertDialog.Builder(this)
                .setTitle(c.nome)
                .setItems(
                        new String[] {
                            "Ajustar horário do guia",
                            c.oculto ? "Mostrar o guia deste canal" : "Ocultar o guia deste canal"
                        },
                        (d, w) -> {
                            if (w == 0) escolherAjuste(c.nome, c.epg);
                            else ocultarGuia(c);
                        })
                .show();
    }

    void ocultarGuia(Canal c) {
        final boolean sim = !c.oculto;
        App.banco.execute(() -> {
            int n = banco.ocultarGuia(c.nome, sim);
            h.post(() -> {
                Telas.avisar(
                        this,
                        (sim ? "Guia oculto" : "Guia de volta")
                                + (n > 1
                                        ? " nas " + n + " versões deste canal."
                                        : " neste canal."));
                carregarCanais();
            });
        });
    }

    void telaLocal() {
        Local s = Local.de(cofre);
        if (s == null) {
            Conectar.abrir(
                    this,
                    () ->
                            new AlertDialog.Builder(this)
                                    .setTitle("TitoFlix Local")
                                    .setMessage(
                                            "Conectado. Seus filmes e séries aparecem na tela"
                                                    + " inicial, em TitoFlix Local.")
                                    .setPositiveButton("OK", null)
                                    .show());
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("TitoFlix Local")
                .setMessage(
                        "Servidor: "
                                + s.base.replaceFirst("https?://", "")
                                + "\nUsuário: "
                                + s.nome
                                + (s.base.startsWith("https") ? "" : "\nConexão sem criptografia")
                                + (Local.erro != null ? "\n\n" + Local.erro : ""))
                .setPositiveButton("OK", null)
                .setNeutralButton("Atualizar", (d, w) -> Local.atualizar(this, true))
                .setNegativeButton(
                        "Desconectar",
                        (d, w) -> {
                            if (cofre.temPin())
                                Telas.pedirPin(this, cofre, () -> Local.desconectar(this));
                            else Local.desconectar(this);
                        })
                .show();
    }

    void chaveLegendas() {
        String k = Legendas.chave(cofre);
        if (k == null) {
            digitarChave();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Chave de legendas")
                .setMessage("Uma chave do OpenSubtitles está salva nesta TV.")
                .setPositiveButton("Testar", (d, w) -> testarChave(k, false))
                .setNeutralButton("Trocar", (d, w) -> digitarChave())
                .setNegativeButton(
                        "Remover",
                        (d, w) -> {
                            cofre.p.edit().remove("legendas").apply();
                            Telas.avisar(this, "Chave removida.");
                        })
                .show();
    }

    void digitarChave() {
        Telas.digitar(
                this,
                "Chave do OpenSubtitles.com\n(para colar pelo Mac: chave_tv.sh)",
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                100,
                x -> {
                    String k = x.trim();
                    if (!k.matches("[A-Za-z0-9_-]{16,100}")) {
                        Telas.avisar(this, "Isso não parece uma chave. Nada foi salvo.");
                        return;
                    }
                    testarChave(k, true);
                });
    }

    void testarChave(String k, boolean salvar) {
        Telas.avisar(this, "Testando a chave…");
        App.consulta.execute(() -> {
            String m = salvar ? "Chave aceita e salva." : "Chave funcionando.";
            boolean ok = true;
            try {
                Legendas.testar(k);
            } catch (Legendas.Recusada e) {
                ok = false;
                m = "O OpenSubtitles recusou essa chave." + (salvar ? " Nada foi salvo." : "");
            } catch (java.io.IOException e) {
                m = e.getMessage() + (salvar ? " A chave foi salva sem teste." : "");
            }
            if (ok && salvar)
                try {
                    cofre.guardar("legendas", k);
                } catch (Exception e) {
                    m = "Não consegui guardar a chave com segurança nesta TV.";
                }
            final String f = m;
            h.post(() -> {
                if (!isDestroyed() && !isFinishing())
                    new AlertDialog.Builder(this)
                            .setTitle("Chave de legendas")
                            .setMessage(f)
                            .setPositiveButton("OK", null)
                            .show();
            });
        });
    }

    void opcoesVideo() {
        if (tocando == null || tocador == null) return;
        new AlertDialog.Builder(this)
                .setTitle(tocando.nome)
                .setItems(
                        new String[] {
                            tocando.favorito ? "Remover dos favoritos" : "Adicionar aos favoritos",
                            "Áudio",
                            "Legenda",
                            "Tamanho da imagem"
                        },
                        (d, w) -> {
                            if (w == 0) favoritar(tocando);
                            else if (w == 1) faixas(C.TRACK_TYPE_AUDIO, "Áudio");
                            else if (w == 2) faixas(C.TRACK_TYPE_TEXT, "Legenda");
                            else
                                new AlertDialog.Builder(this)
                                        .setTitle("Tamanho da imagem")
                                        .setItems(
                                                new String[] {
                                                    "Original",
                                                    "Esticar",
                                                    "Ampliar (corta as bordas)"
                                                },
                                                (x, m) ->
                                                        video.setResizeMode(
                                                                m == 0
                                                                        ? AspectRatioFrameLayout
                                                                                .RESIZE_MODE_FIT
                                                                        : m == 1
                                                                                ? AspectRatioFrameLayout
                                                                                        .RESIZE_MODE_FILL
                                                                                : AspectRatioFrameLayout
                                                                                        .RESIZE_MODE_ZOOM))
                                        .show();
                        })
                .show();
    }

    void faixas(int tipo, String titulo) {
        if (tocador == null) return;
        List<Tocador.Faixa> l = tocador.faixas(tipo);
        boolean leg = tipo == C.TRACK_TYPE_TEXT;
        if (l.isEmpty()) {
            Telas.avisar(
                    this,
                    leg
                            ? "Este canal não tem legenda."
                            : "Este canal não informa faixas de áudio.");
            return;
        }
        List<String> n = new ArrayList<>();
        int marcada = leg ? 0 : -1;
        if (leg) n.add("Desligada");
        for (Tocador.Faixa f : l) {
            if (f.ativa) marcada = n.size();
            n.add(f.nome);
        }
        new AlertDialog.Builder(this)
                .setTitle(titulo)
                .setSingleChoiceItems(
                        n.toArray(new String[0]),
                        marcada,
                        (d, i) -> {
                            d.dismiss();
                            if (tocador != null)
                                tocador.escolher(
                                        tipo, leg ? (i == 0 ? null : l.get(i - 1)) : l.get(i));
                        })
                .show();
    }

    void ajustes() {
        boolean hls = cofre.p.getBoolean("hls", false);
        new AlertDialog.Builder(this)
                .setTitle("Configurações")
                .setItems(
                        new String[] {
                            "Atualizar tudo",
                            "Categorias bloqueadas",
                            cofre.temPin() ? "Trocar o PIN" : "Criar PIN",
                            "Formato dos canais: " + (hls ? "HLS" : "TS (troca mais rápida)"),
                            "Horário do guia",
                            "Chave de legendas: "
                                    + (cofre.p.contains("legendas") ? "salva" : "falta"),
                            "TitoFlix Local: " + (Local.ligado(cofre) ? "conectado" : "conectar"),
                            "Minha conta",
                            "Sair da conta"
                        },
                        (d, w) -> {
                            switch (w) {
                                case 0:
                                    atualizar(true);
                                    break;
                                case 1:
                                    Telas.pedirPin(this, cofre, this::escolherBloqueadas);
                                    break;
                                case 2:
                                    if (cofre.temPin())
                                        Telas.pedirPin(
                                                this,
                                                cofre,
                                                () ->
                                                        Telas.criarPin(
                                                                this,
                                                                cofre,
                                                                () ->
                                                                        Telas.avisar(
                                                                                this,
                                                                                "PIN trocado.")));
                                    else
                                        Telas.criarPin(
                                                this,
                                                cofre,
                                                () -> Telas.avisar(this, "PIN criado."));
                                    break;
                                case 3:
                                    cofre.p.edit().putBoolean("hls", !hls).apply();
                                    Telas.avisar(this, "Vale a partir do próximo canal.");
                                    break;
                                case 4:
                                    horarioDoGuia();
                                    break;
                                case 5:
                                    chaveLegendas();
                                    break;
                                case 6:
                                    telaLocal();
                                    break;
                                case 7:
                                    long v = cofre.p.getLong("vence", 0);
                                    new AlertDialog.Builder(this)
                                            .setTitle("Minha conta")
                                            .setMessage(
                                                    conta.ehM3u()
                                                            ? "Lista M3U"
                                                            : "Vencimento: "
                                                                    + (v == 0
                                                                            ? "não informado"
                                                                            : DateFormat.format(
                                                                                    "dd/MM/yyyy"
                                                                                        + " HH:mm",
                                                                                    v))
                                                                    + "\nTelas ao mesmo tempo: "
                                                                    + cofre.p.getString(
                                                                            "telas", "?")
                                                                    + "\nLogin e listas: "
                                                                    + (conta.usaHttp()
                                                                            ? "SEM criptografia"
                                                                            : "criptografados"
                                                                                    + " (https)"))
                                            .setPositiveButton("OK", null)
                                            .show();
                                    break;
                                default:
                                    if (cofre.temPin())
                                        Telas.pedirPin(this, cofre, this::confirmarSaida);
                                    else confirmarSaida();
                            }
                        })
                .show();
    }

    void horarioDoGuia() {
        long auto = cofre.p.getLong("guia_auto", 0),
                geral = banco.ajuste("*"),
                rel = cofre.p.getLong("relogio", 0);
        int n = cofre.p.getInt("guia_conferidos", 0), ok = cofre.p.getInt("guia_concordam", 0);
        String s =
                !cofre.p.getBoolean("guia_ok", false)
                        ? "Não consegui conferir o horário sozinho. Se os programas não baterem,"
                                + " ajuste abaixo."
                        : "Conferi "
                                + n
                                + " canais e "
                                + ok
                                + " concordam. "
                                + (auto == 0
                                        ? "O horário do guia está certo."
                                        : "Corrigi o guia em " + Fuso.horas(auto) + ".");
        if (Math.abs(rel) > 15 * 60000L)
            s +=
                    "\n\nAtenção: o relógio da TV está "
                            + Math.abs(rel) / 60000
                            + " min diferente do servidor. Acerte a hora da TV.";
        s += "\n\nAjuste manual para todos os canais: " + Fuso.horas(geral);
        new AlertDialog.Builder(this)
                .setTitle("Horário do guia")
                .setMessage(s)
                .setPositiveButton("OK", null)
                .setNeutralButton("Ajustar", (d, w) -> escolherAjuste("Todos os canais", "*"))
                .show();
    }

    void escolherAjuste(String nome, String epg) {
        if (epg == null || epg.isEmpty()) {
            Telas.avisar(this, "Este canal não tem guia.");
            return;
        }
        final long atual = banco.ajuste(epg);
        String[] n = new String[49];
        int marcado = 24;
        for (int i = 0; i < 49; i++) {
            long ms = (i - 24) * 1800000L;
            n[i] =
                    ms == 0
                            ? "Sem ajuste"
                            : Fuso.horas(ms) + (ms > 0 ? " (mais tarde)" : " (mais cedo)");
            if (ms == atual) marcado = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Horário do guia: " + nome)
                .setSingleChoiceItems(
                        n,
                        marcado,
                        (d, i) -> {
                            d.dismiss();
                            App.banco.execute(() -> {
                                banco.ajustar(epg, (i - 24) * 1800000L);
                                h.post(() -> {
                                    aCan.notifyDataSetChanged();
                                    guiaDoFoco();
                                    if (cheia) info();
                                });
                            });
                        })
                .show();
    }

    void escolherBloqueadas() {
        List<Canal.Categoria> l = new ArrayList<>();
        for (Canal.Categoria k : cats) if (!k.id.startsWith("*")) l.add(k);
        String[] n = new String[l.size()];
        boolean[] m = new boolean[l.size()];
        for (int i = 0; i < n.length; i++) {
            n[i] = l.get(i).nome;
            m[i] = l.get(i).bloqueada;
        }
        new AlertDialog.Builder(this)
                .setTitle("Categorias bloqueadas")
                .setMultiChoiceItems(n, m, (d, i, x) -> m[i] = x)
                .setPositiveButton(
                        "Salvar",
                        (d, w) -> {
                            App.liberado = false;
                            if (tocando != null)
                                for (int i = 0; i < m.length; i++)
                                    if (m[i] && l.get(i).id.equals(tocando.categoria)) {
                                        parar();
                                        break;
                                    }
                            App.banco.execute(() -> {
                                for (int i = 0; i < m.length; i++)
                                    banco.bloquear(l.get(i).id, m[i]);
                                h.post(() -> {
                                    fila = new ArrayList<>();
                                    carregarCategorias(false);
                                });
                            });
                        })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    void confirmarSaida() {
        new AlertDialog.Builder(this)
                .setTitle("Sair da conta?")
                .setMessage("Apaga o login, as listas e os favoritos desta TV. O PIN continua.")
                .setPositiveButton(
                        "Sair",
                        (d, w) -> {
                            parar();
                            if (Local.ligado(cofre)) Local.desconectar(this);
                            cofre.p
                                    .edit()
                                    .remove("conta")
                                    .remove("listas_em")
                                    .remove("guia_em")
                                    .remove("vence")
                                    .remove("acervo_em")
                                    .remove("guia_conferidos")
                                    .remove("extra_em")
                                    .apply();
                            App.rede.execute(() -> {
                                banco.apagarTudo();
                                h.post(() -> {
                                    startActivity(new Intent(this, Menu.class));
                                    finish();
                                });
                            });
                        })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    void irParaNumero() {
        String n = digitos;
        digitos = "";
        mensagem.setText("");
        for (int i = 0; i < fila.size(); i++)
            if (String.valueOf(fila.get(i).num).equals(n)) {
                tocar(i);
                return;
            }
        Telas.avisar(this, "Não há canal " + n + " nesta lista.");
    }

    // ================= controle remoto =================
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean desce = e.getAction() == KeyEvent.ACTION_DOWN,
                primeira = desce && e.getRepeatCount() == 0;
        if (navegador == null) return super.dispatchKeyEvent(e);
        if (movendo != null || engolir) { // modo mover: nada mais funciona ate soltar
            if (movendo == null) {
                if (!desce) engolir = false;
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (desce) deslocar(k == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                return true;
            }
            boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER;
            if (primeira && (ok || k == KeyEvent.KEYCODE_BACK)) {
                engolir = true;
                soltarCanal(ok);
                return true;
            }
            if (k != KeyEvent.KEYCODE_VOLUME_UP
                    && k != KeyEvent.KEYCODE_VOLUME_DOWN
                    && k != KeyEvent.KEYCODE_VOLUME_MUTE) return true;
        }
        if (k == KeyEvent.KEYCODE_PROG_GREEN) {
            if (primeira) {
                int i = listaCan.getSelectedItemPosition();
                Canal c =
                        cheia
                                ? tocando
                                : listaCan.hasFocus() && i >= 0 && i < canais.size()
                                        ? canais.get(i)
                                        : null;
                if (c != null) favoritar(c);
            }
            return true;
        }
        if (!cheia) {
            if (desce && k == KeyEvent.KEYCODE_DPAD_RIGHT && listaCat.hasFocus()) {
                if (!canais.isEmpty()) listaCan.requestFocus();
                return true;
            }
            if (desce && k == KeyEvent.KEYCODE_DPAD_RIGHT && listaCan.hasFocus()) {
                if (primeira && tocando != null) telaCheia(true);
                return true;
            }
            if (desce && k == KeyEvent.KEYCODE_DPAD_LEFT && listaCan.hasFocus()) {
                listaCat.requestFocus();
                return true;
            }
            if (k == KeyEvent.KEYCODE_BACK && listaCan.hasFocus()) {
                if (!desce) listaCat.requestFocus();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }
        switch (k) {
            case KeyEvent.KEYCODE_BACK:
                if (!desce) telaCheia(false);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                if (desce) tocar(posFila + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                if (desce) tocar(posFila - 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (primeira) segurou = false;
                else if (desce && !segurou) {
                    segurou = true;
                    opcoesVideo();
                } else if (!desce && !segurou) info();
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (primeira) opcoesVideo();
                return true;
            case KeyEvent.KEYCODE_INFO:
                if (primeira) info();
                return true;
            case KeyEvent.KEYCODE_MEDIA_STOP:
                if (primeira) {
                    parar();
                    telaCheia(false);
                }
                return true;
        }
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) {
            if (primeira && digitos.length() < 5) {
                digitos += (char) ('0' + k - KeyEvent.KEYCODE_0);
                mensagem.setText(digitos);
                h.removeCallbacks(irNumero);
                h.postDelayed(irNumero, 1500);
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ================= ciclo de vida =================
    @Override
    protected void onStart() {
        super.onStart();
        if (raiz == null) return;
        Estilo.ler(cofre).por(video, false);
        tocador = new Tocador(this, video, m -> mensagem.setText(m == null ? "" : m));
        if (tocando != null) tocador.tocar(tocando, conta, cofre.p.getBoolean("hls", false));
        minuto.run();
        atualizar(false);
    }

    @Override
    protected void onStop() {
        boolean era = App.liberado;
        super.onStop();
        if (raiz == null) return;
        if (movendo != null) soltarCanal(false);
        engolir = false;
        h.removeCallbacks(minuto);
        // ao sair do app, fecha o canal e volta a pedir o PIN
        if (era && !App.liberado) {
            if (tocando != null && banco.bloqueada(tocando.categoria)) {
                tocando = null;
                if (cheia) telaCheia(false);
            }
            fila = new ArrayList<>();
            carregarCanais();
        }
        if (tocador != null) {
            tocador.soltar();
            tocador = null;
            video.setPlayer(null);
        }
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ================= linhas =================
    final class Adaptador extends BaseAdapter {
        final boolean cat;

        Adaptador(boolean c) {
            cat = c;
        }

        public int getCount() {
            return cat ? cats.size() : canais.size();
        }

        public Object getItem(int i) {
            return i;
        }

        public long getItemId(int i) {
            return i;
        }

        public View getView(int i, View v, ViewGroup pai) {
            ListView l = (ListView) pai;
            boolean sel = l.getSelectedItemPosition() == i;
            LinearLayout r = (LinearLayout) v;
            if (r == null) r = cat ? linhaCat() : linhaCan();
            if (cat) {
                Canal.Categoria k = cats.get(i);
                boolean at = k.id.equals(catAtual);
                ((TextView) r.getChildAt(0))
                        .setText(
                                (k.bloqueada ? "🔒 " : k.id.equals(Banco.FAVORITOS) ? "★ " : "")
                                        + k.nome);
                ((TextView) r.getChildAt(1)).setText(k.total > 0 ? "" + k.total : "");
                Telas.pintar(r, sel && l.hasFocus(), at);
            } else {
                Canal c = canais.get(i);
                boolean at = tocando != null && tocando.id.equals(c.id);
                ((TextView) r.getChildAt(0)).setText("" + c.num);
                Imagens.por((ImageView) r.getChildAt(1), c.icone, px(48));
                LinearLayout t = (LinearLayout) r.getChildAt(2);
                TextView n = (TextView) t.getChildAt(0), g = (TextView) t.getChildAt(1);
                n.setText((c == movendo ? "↕  " : "") + c.nome);
                n.setTextColor(at ? Telas.DESTAQUE : Telas.TEXTO);
                long agora = System.currentTimeMillis();
                String s = "";
                for (Canal.Programa p : banco.programas(c.epg, agora, 1))
                    if (p.inicio <= agora) s = p.titulo;
                g.setText(s);
                g.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
                r.getChildAt(3).setVisibility(c.favorito ? View.VISIBLE : View.INVISIBLE);
                Telas.pintar(r, sel && l.hasFocus(), at);
            }
            return r;
        }

        LinearLayout base(int alt) {
            LinearLayout l = new LinearLayout(Principal.this);
            l.setGravity(Gravity.CENTER_VERTICAL);
            l.setPadding(px(10), 0, px(10), 0);
            l.setLayoutParams(new AbsListView.LayoutParams(-1, px(alt)));
            return l;
        }

        LinearLayout linhaCat() {
            LinearLayout l = base(38);
            l.addView(
                    Telas.texto(Principal.this, 15, Telas.TEXTO),
                    new LinearLayout.LayoutParams(0, -2, 1));
            l.addView(Telas.texto(Principal.this, 12, Telas.FRACO));
            return l;
        }

        LinearLayout linhaCan() {
            LinearLayout l = base(50);
            TextView n = Telas.texto(Principal.this, 12, Telas.FRACO);
            l.addView(n, new LinearLayout.LayoutParams(px(34), -2));
            ImageView im = new ImageView(Principal.this);
            l.addView(im, new LinearLayout.LayoutParams(px(46), px(34)));
            LinearLayout t = coluna();
            t.setPadding(px(10), 0, 0, 0);
            t.addView(Telas.texto(Principal.this, 16, Telas.TEXTO));
            t.addView(Telas.texto(Principal.this, 12, Telas.FRACO));
            l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            TextView e = Telas.texto(Principal.this, 15, Telas.DESTAQUE);
            e.setText("★");
            l.addView(e);
            return l;
        }
    }
}
