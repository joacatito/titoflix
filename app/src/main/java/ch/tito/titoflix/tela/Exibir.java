package ch.tito.titoflix.tela;

import android.app.*;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;

import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.ui.*;

import ch.tito.titoflix.App;
import ch.tito.titoflix.dados.Banco;
import ch.tito.titoflix.dados.Cofre;
import ch.tito.titoflix.dados.Conta;
import ch.tito.titoflix.regra.Srt;
import ch.tito.titoflix.regra.Titulo;
import ch.tito.titoflix.servico.Catalogo;
import ch.tito.titoflix.servico.Legendas;
import ch.tito.titoflix.servico.Local;
import ch.tito.titoflix.servico.Rede;

import java.util.*;

/** Filme ou episodio em tela cheia. OK pausa, esquerda/direita avanca, baixo abre opcoes. */
@UnstableApi
public class Exibir extends Activity implements Player.Listener {
    static void abrir(Activity a, Titulo.Retomada r) {
        a.startActivity(
                new Intent(a, Exibir.class)
                        .putExtra("tipo", r.tipo)
                        .putExtra("item", r.item)
                        .putExtra("ep", r.episodio)
                        .putExtra("t", r.temporada)
                        .putExtra("n", r.numero)
                        .putExtra("nome", r.nomeEp)
                        .putExtra("ext", r.ext)
                        .putExtra("pos", r.pos)
                        .putExtra("titulo", r.titulo == null ? "" : r.titulo.nome));
    }

    Titulo.Retomada r = new Titulo.Retomada();
    String titulo;
    Conta conta;
    Banco banco;
    ExoPlayer p;
    PlayerView video;
    FrameLayout raiz, osd;
    TextView nome, sub, tempo, simbolo, mensagem, dica, fala;
    Srt srt;
    long atraso;
    boolean sincronizando;
    Estilo estilo;
    Cofre cofre;
    ProgressBar barra;
    List<Titulo.Episodio> eps = new ArrayList<>();
    Local servidor;
    Local.Fonte fonte;
    boolean convertendo, comecou;
    boolean segurou, pausado, contando, apresentado;
    int falhas, passo, faltam;
    long alvo = -1;
    final Handler h = new Handler(Looper.getMainLooper());
    final Runnable legendar =
            new Runnable() {
                public void run() {
                    if (srt == null || p == null) {
                        fala.setVisibility(View.GONE);
                        return;
                    }
                    String t = srt.em((alvo >= 0 ? alvo : p.getCurrentPosition()) - atraso);
                    if (!t.contentEquals(fala.getText())) fala.setText(t);
                    fala.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
                    h.postDelayed(this, 100);
                }
            };
    final Runnable
            esconder =
                    () -> {
                        osd.setVisibility(View.GONE);
                        posFala();
                    },
            pular = this::pularAgora,
            repetir = this::carregar,
            contagem = this::contar;
    final Runnable relogio =
            new Runnable() {
                int n;

                public void run() {
                    if (osd.getVisibility() == View.VISIBLE) desenhar();
                    if (++n % 20 == 0 && p != null && p.isPlaying()) guardar();
                    h.postDelayed(this, 500);
                }
            };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Intent i = getIntent();
        banco = Banco.de(this);
        cofre = new Cofre(this);
        estilo = Estilo.ler(cofre);
        conta = Conta.carregar(cofre);
        if (conta == null) {
            finish();
            return;
        }
        r.tipo = i.getIntExtra("tipo", 1);
        r.item = i.getLongExtra("item", 0);
        r.episodio = i.getLongExtra("ep", 0);
        r.temporada = i.getIntExtra("t", 0);
        r.numero = i.getIntExtra("n", 0);
        r.nomeEp = i.getStringExtra("nome");
        r.ext = i.getStringExtra("ext");
        r.pos = i.getLongExtra("pos", 0);
        titulo = i.getStringExtra("titulo");
        if (b != null) {
            r.episodio = b.getLong("ep");
            r.temporada = b.getInt("t");
            r.numero = b.getInt("n");
            r.nomeEp = b.getString("nome");
            r.ext = b.getString("ext");
            r.pos = b.getLong("pos");
        }
        raiz = new FrameLayout(this);
        raiz.setBackgroundColor(0xFF000000);
        video = new PlayerView(this);
        video.setUseController(false);
        video.setFocusable(false);
        video.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        raiz.addView(video, new FrameLayout.LayoutParams(-1, -1));
        estilo.por(video, false);
        fala = new TextView(this);
        fala.setVisibility(View.GONE);
        raiz.addView(fala);
        osd = new FrameLayout(this);
        osd.setBackground(
                new GradientDrawable(
                        GradientDrawable.Orientation.BOTTOM_TOP,
                        new int[] {0xF2000000, 0xB3000000, 0}));
        osd.setPadding(px(40), px(50), px(40), px(26));
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        nome = Telas.texto(this, 24, Telas.TEXTO);
        l.addView(nome);
        sub = Telas.texto(this, 16, Telas.FRACO);
        l.addView(sub);
        LinearLayout f = new LinearLayout(this);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(0, px(8), 0, px(4));
        simbolo = Telas.texto(this, 20, Telas.DESTAQUE);
        f.addView(simbolo, new LinearLayout.LayoutParams(px(38), -2));
        barra = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        barra.setMax(1000);
        f.addView(barra, new LinearLayout.LayoutParams(0, px(14), 1));
        tempo = Telas.texto(this, 16, Telas.TEXTO);
        tempo.setPadding(px(14), 0, 0, 0);
        f.addView(tempo);
        l.addView(f);
        dica = Telas.texto(this, 12, Telas.FRACO);
        dica.setText("OK pausa   ◀ ▶ avança   ▼ áudio, legenda e imagem");
        l.addView(dica);
        osd.addView(l);
        osd.setVisibility(View.GONE);
        raiz.addView(osd, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        mensagem = Telas.texto(this, 20, Telas.TEXTO);
        mensagem.setSingleLine(false);
        mensagem.setGravity(Gravity.CENTER);
        mensagem.setPadding(px(24), px(14), px(24), px(14));
        raiz.addView(mensagem, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        setContentView(raiz);
        raiz.setFocusable(true);
        raiz.setFocusableInTouchMode(true);
        raiz.requestFocus();
        if (local()) {
            servidor = Local.de(cofre);
            if (servidor == null) {
                finish();
                return;
            }
            Local.devolver(this, r.item);
        }
        if (serie())
            App.consulta.execute(() -> {
                try {
                    List<Titulo.Episodio> x =
                            local()
                                    ? servidor.episodios(banco, r.item)
                                    : Catalogo.episodios(conta, r.item);
                    h.post(() -> eps = x);
                } catch (java.io.IOException e) { // sem a lista, so nao ha proximo episodio
                }
            });
    }

    boolean serie() {
        return Titulo.ehSerie(r.tipo);
    }

    boolean local() {
        return Titulo.ehLocal(r.tipo);
    }

    int px(float d) {
        return Telas.px(this, d);
    }

    void posFala() {
        int a =
                raiz.getHeight() > 0
                        ? raiz.getHeight()
                        : getResources().getDisplayMetrics().heightPixels;
        boolean subir = osd.getVisibility() == View.VISIBLE;
        estilo.por(fala, a, subir);
        estilo.por(video, subir);
    }

    void abrirLegenda() { // a que foi escolhida antes para este video, se houver
        srt = null;
        atraso = 0;
        final long id = r.episodio;
        App.banco.execute(() -> {
            Object[] o = banco.legenda(r.tipo, id);
            Srt s = o == null ? null : Srt.ler((String) o[2]);
            h.post(() -> {
                if (r.episodio != id || p == null || s == null) return;
                usar(s, (Long) o[1]);
            });
        });
    }

    void usar(Srt s, long a) {
        srt = s;
        atraso = a;
        Tocador.escolher(p, C.TRACK_TYPE_TEXT, null);
        posFala();
        h.removeCallbacks(legendar);
        legendar.run();
    }

    void menuLegenda() {
        if (p == null) return;
        List<Tocador.Faixa> l = Tocador.faixas(p, C.TRACK_TYPE_TEXT);
        List<String> n = new ArrayList<>();
        List<Runnable> f = new ArrayList<>();
        boolean dentro = false;
        for (Tocador.Faixa x : l) dentro |= x.ativa;
        n.add((srt == null && !dentro ? "● " : "○ ") + "Desligada");
        f.add(() -> {
            tirar();
            Tocador.escolher(p, C.TRACK_TYPE_TEXT, null);
        });
        for (Tocador.Faixa x : l) {
            n.add((srt == null && x.ativa ? "● " : "○ ") + "Do vídeo: " + x.nome);
            f.add(() -> {
                tirar();
                Tocador.escolher(p, C.TRACK_TYPE_TEXT, x);
                String i = x.grupo.getFormat(x.indice).language;
                if (i != null)
                    p.setTrackSelectionParameters(
                            p.getTrackSelectionParameters()
                                    .buildUpon()
                                    .setPreferredTextLanguage(i)
                                    .build());
            });
        }
        if (srt != null) {
            n.add("● Baixada da internet");
            f.add(() -> {});
            n.add("Sincronizar");
            f.add(() -> {
                sincronizando = true;
                dizerSinc();
            });
        }
        n.add("Buscar na internet…");
        f.add(this::buscarLegenda);
        n.add("Aparência…");
        f.add(this::aparencia);
        new AlertDialog.Builder(this)
                .setTitle("Legenda")
                .setItems(
                        n.toArray(new String[0]),
                        (d, i) -> {
                            if (p != null) f.get(i).run();
                        })
                .show();
    }

    void tirar() {
        srt = null;
        fala.setVisibility(View.GONE);
        final int t = r.tipo;
        final long id = r.episodio;
        App.banco.execute(() -> banco.tirarLegenda(t, id));
    }

    void dizerSinc() {
        dizer(
                "Legenda: "
                        + (atraso == 0
                                ? "sem ajuste"
                                : String.format(new Locale("pt", "BR"), "%+.2f s", atraso / 1000.0))
                        + "\n◀ mais cedo   ·   mais tarde ▶\nOK termina");
        mensagem.setLayoutParams(
                new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    }

    void fimSinc() {
        sincronizando = false;
        dizer("");
        mensagem.setLayoutParams(new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        final int t = r.tipo;
        final long id = r.episodio, a = atraso;
        App.banco.execute(() -> banco.atrasoLegenda(t, id, a));
    }

    void aparencia() {
        new AlertDialog.Builder(this)
                .setTitle("Aparência da legenda")
                .setItems(
                        new String[] {
                            "Tamanho: " + Estilo.TAMANHOS[estilo.tamanho - 1],
                            "Cor: " + estilo.cor,
                            "Fundo: " + estilo.fundo,
                            "Altura: " + ALTURAS[estilo.posicao]
                        },
                        (d, i) -> {
                            if (i == 0)
                                escolher(
                                        "Tamanho",
                                        Estilo.TAMANHOS,
                                        estilo.tamanho - 1,
                                        n -> estilo.tamanho = n + 1);
                            else if (i == 1)
                                escolher(
                                        "Cor",
                                        Estilo.CORES,
                                        Arrays.asList(Estilo.CORES).indexOf(estilo.cor),
                                        n -> estilo.cor = Estilo.CORES[n]);
                            else if (i == 2)
                                escolher(
                                        "Fundo",
                                        Estilo.FUNDOS,
                                        Arrays.asList(Estilo.FUNDOS).indexOf(estilo.fundo),
                                        n -> estilo.fundo = Estilo.FUNDOS[n]);
                            else
                                escolher(
                                        "Altura", ALTURAS, estilo.posicao, n -> estilo.posicao = n);
                        })
                .show();
    }

    static final String[] ALTURAS = {
        "Bem embaixo", "Normal", "Um pouco acima", "Mais acima", "Alta"
    };

    void escolher(String titulo, String[] op, int atual, java.util.function.IntConsumer f) {
        new AlertDialog.Builder(this)
                .setTitle(titulo)
                .setSingleChoiceItems(
                        op,
                        atual,
                        (d, n) -> {
                            d.dismiss();
                            f.accept(n);
                            mudouEstilo();
                        })
                .show();
    }

    void mudouEstilo() {
        cofre.p.edit().putString("estilo", estilo.json()).apply();
        posFala();
    }

    void buscarLegenda() {
        final String k = Legendas.chave(cofre);
        if (k == null) {
            aviso("Falta a chave de legendas. Cadastre em Configurações > Chave de legendas.");
            return;
        }
        dizer("Buscando legendas…");
        final int tipo = r.tipo, te = r.temporada, ep = r.numero;
        final long item = r.item, id = r.episodio;
        App.consulta.execute(() -> {
            try {
                Titulo t = banco.titulo(tipo, item);
                long tmdb = 0;
                if (Titulo.ehLocal(tipo)) tmdb = banco.tmdbLocal(item);
                else if (tipo == 1)
                    try {
                        tmdb = Catalogo.filme(conta, item).tmdb;
                    } catch (java.io.IOException e) { // sem o codigo, busca a legenda pelo nome
                    }
                else {
                    Long x = Catalogo.tmdbSerie.get(item);
                    if (x != null) tmdb = x;
                }
                List<Legendas.Leg> l =
                        Legendas.procurar(
                                k,
                                tipo,
                                t == null ? titulo : t.nome,
                                t == null ? null : t.ano,
                                te,
                                ep,
                                tmdb);
                h.post(() -> {
                    if (p == null || r.episodio != id) return;
                    dizer("");
                    if (l.isEmpty()) {
                        aviso("Não achei legenda para este vídeo.");
                        return;
                    }
                    String[] n = new String[l.size()];
                    for (int i = 0; i < n.length; i++) n[i] = l.get(i).rotulo;
                    new AlertDialog.Builder(this)
                            .setTitle("Escolha a legenda")
                            .setItems(n, (d, i) -> baixarLegenda(k, l.get(i), tipo, id))
                            .show();
                });
            } catch (java.io.IOException e) {
                h.post(() -> {
                    dizer("");
                    aviso(e.getMessage());
                });
            }
        });
    }

    void baixarLegenda(String k, Legendas.Leg g, int tipo, long id) {
        dizer("Baixando legenda…");
        final long serie = r.item;
        App.consulta.execute(() -> {
            try {
                String s = Legendas.baixar(k, g.id);
                Srt x = Srt.ler(s);
                if (x.falas() == 0) throw new Rede.Falha("Essa legenda está vazia. Escolha outra.");
                final long a = Titulo.ehSerie(tipo) ? banco.atrasoDaSerie(tipo, serie, id) : 0;
                App.banco.execute(() -> banco.guardarLegenda(tipo, id, g.rotulo, a, s));
                h.post(() -> {
                    dizer("");
                    if (p != null && r.episodio == id) {
                        usar(x, a);
                        aviso(
                                a == 0
                                        ? "Legenda ligada. Se estiver fora de hora, use Legenda >"
                                                + " Sincronizar."
                                        : "Legenda ligada com o mesmo ajuste do outro episódio: "
                                                + String.format(
                                                        new Locale("pt", "BR"),
                                                        "%+.2f s",
                                                        a / 1000.0));
                    }
                });
            } catch (java.io.IOException e) {
                h.post(() -> {
                    dizer("");
                    aviso(e.getMessage());
                });
            }
        });
    }

    void aviso(String s) {
        final String t = s == null || s.isEmpty() ? "Não deu certo. Tente de novo." : s;
        dizer(t);
        h.postDelayed(
                () -> {
                    if (t.contentEquals(mensagem.getText())) dizer("");
                },
                5000);
    }

    void dizer(String s) {
        mensagem.setText(s);
        mensagem.setBackground(s.isEmpty() ? null : Telas.caixa(this, 0xCC000000, 10));
    }

    void carregar() {
        if (p == null) return;
        h.removeCallbacks(repetir);
        dizer("Abrindo…");
        nome.setText(titulo);
        sub.setText(
                serie()
                        ? "T"
                                + r.temporada
                                + " E"
                                + r.numero
                                + (r.nomeEp == null || r.nomeEp.equals("Episódio " + r.numero)
                                        ? ""
                                        : "  ·  " + r.nomeEp)
                        : "");
        sub.setVisibility(serie() ? View.VISIBLE : View.GONE);
        abrirLegenda();
        if (local()) {
            carregarLocal();
            return;
        }
        p.setMediaItem(
                MediaItem.fromUri(conta.video(r.tipo, r.episodio, r.ext)), Math.max(0, r.pos));
        p.prepare();
        p.setPlayWhenReady(!pausado);
    }

    // ---- Jellyfin de casa ----
    void carregarLocal() {
        final long id = r.episodio;
        App.consulta.execute(() -> {
            try {
                Local.Fonte f = fonte != null && convertendo ? fonte : servidor.fonte(banco, id);
                h.post(() -> {
                    if (p != null && r.episodio == id) {
                        fonte = f;
                        tocarLocal();
                    }
                });
            } catch (java.io.IOException e) {
                h.post(() -> {
                    if (p != null && r.episodio == id)
                        dizer(e.getMessage() + "\nAperte Voltar para sair.");
                });
            }
        });
    }

    void tocarLocal() {
        List<MediaItem.SubtitleConfiguration> l = new ArrayList<>();
        for (Local.Legenda x : fonte.legendas)
            if (x.fora || convertendo)
                l.add(
                        new MediaItem.SubtitleConfiguration.Builder(
                                        android.net.Uri.parse(servidor.urlLegenda(fonte, x)))
                                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                                .setLanguage(x.idioma)
                                .setLabel(x.nome != null ? x.nome : x.fora ? "Arquivo" : null)
                                .build());
        MediaItem.Builder b =
                new MediaItem.Builder()
                        .setUri(convertendo ? servidor.soAudio(fonte) : servidor.direto(fonte))
                        .setSubtitleConfigurations(l);
        if (convertendo) b.setMimeType(MimeTypes.APPLICATION_M3U8);
        p.setMediaItem(b.build(), Math.max(0, r.pos));
        p.prepare();
        p.setPlayWhenReady(!pausado);
    }

    /**
     * O video toca mas a TV nao entende nenhum audio (DTS, por exemplo): pede ao servidor para
     * converter so o audio.
     */
    @Override
    public void onTracksChanged(Tracks t) {
        if (!local() || convertendo || fonte == null || p == null) return;
        boolean tem = false, toca = false;
        for (Tracks.Group g : t.getGroups())
            if (g.getType() == C.TRACK_TYPE_AUDIO) {
                tem = true;
                toca |= g.isSupported();
            }
        if (!tem || toca) return;
        if (!Local.copiavel(fonte)) {
            aviso(
                    "A TV não toca o áudio deste arquivo"
                            + (fonte.audio == null
                                    ? "."
                                    : " (" + fonte.audio.toUpperCase(Locale.ROOT) + ")."));
            return;
        }
        convertendo = true;
        if (p.getCurrentPosition() > 0) r.pos = p.getCurrentPosition();
        h.post(() -> {
            if (p == null) return;
            p.stop();
            tocarLocal();
        });
    }

    void parou() {
        if (local() && comecou) {
            comecou = false;
            Local.relatar(this, fonte, "/Stopped", r.pos, false, convertendo);
        }
    }

    void guardar() { // chamado na tela; grava fora dela
        if (p == null
                || p.getPlaybackState() == Player.STATE_IDLE
                || p.getDuration() == C.TIME_UNSET) return;
        r.dur = p.getDuration();
        r.pos = Math.min(alvo >= 0 ? alvo : p.getCurrentPosition(), r.dur);
        gravar(r.pos >= r.dur - 1000 ? r.dur : r.pos);
    }

    private void gravar(long pos) {
        Titulo.Retomada c = new Titulo.Retomada();
        c.tipo = r.tipo;
        c.item = r.item;
        c.episodio = r.episodio;
        c.temporada = r.temporada;
        c.numero = r.numero;
        c.nomeEp = r.nomeEp;
        c.ext = r.ext;
        c.pos = pos;
        c.dur = r.dur;
        Titulo.Episodio n = proximo();
        App.banco.execute(() -> banco.andamento(c, n));
        if (local() && comecou)
            Local.relatar(this, fonte, "/Progress", pos, !p.getPlayWhenReady(), convertendo);
    }

    Titulo.Episodio proximo() {
        for (int i = 0; i < eps.size() - 1; i++)
            if (eps.get(i).id == r.episodio) return eps.get(i + 1);
        return null;
    }

    @Override
    public void onPlaybackStateChanged(int s) {
        if (s == Player.STATE_READY) {
            falhas = 0;
            if (!contando && !sincronizando) dizer("");
            if (!apresentado) {
                apresentado = true;
                mostrar(3500);
            }
            r.dur = Math.max(0, p.getDuration());
            if (local() && !comecou && !contando) {
                comecou = true;
                Local.relatar(this, fonte, "", p.getCurrentPosition(), false, convertendo);
            }
        } else if (s == Player.STATE_BUFFERING) {
            if (!contando && !sincronizando) dizer("Carregando…");
        } else if (s == Player.STATE_ENDED) terminar();
    }

    @Override
    public void onPlayerError(PlaybackException e) {
        if (alvo < 0 && p.getCurrentPosition() > 0) r.pos = p.getCurrentPosition();
        int c = Tocador.codigo(e);
        falhas++;
        if (falhas > (c >= 400 && c < 500 ? 1 : 4)
                || e.errorCode >= 4000 && e.errorCode < 5000
                || e.errorCode >= 3000 && e.errorCode < 4000) {
            dizer(
                    Tocador.explicar(e)
                                    .replace("Este canal está", "Este vídeo está")
                                    .replace(
                                            "este canal. Tente outro ou tente",
                                            "este vídeo. Volte e tente")
                                    .replace("este canal", "este vídeo")
                                    .replace("o canal", "o vídeo")
                            + "\nAperte Voltar para sair.");
            return;
        }
        dizer("Reconectando…");
        h.postDelayed(repetir, 1000L << falhas);
    }

    void terminar() {
        r.dur = Math.max(r.dur, p.getDuration());
        Titulo.Episodio n = proximo();
        gravar(r.dur);
        r.pos = r.dur;
        parou();
        if (n == null) {
            finish();
            return;
        }
        contando = true;
        faltam = 10;
        esconder.run();
        srt = null;
        if (sincronizando) fimSinc();
        contar();
    }

    void contar() {
        Titulo.Episodio n = proximo();
        if (n == null) {
            finish();
            return;
        }
        if (faltam <= 0) {
            avancar(n);
            return;
        }
        dizer(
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
        h.postDelayed(contagem, 1000);
    }

    void avancar(Titulo.Episodio n) {
        parou();
        fonte = null;
        convertendo = false;
        contando = false;
        h.removeCallbacks(contagem);
        r.episodio = n.id;
        r.temporada = n.temporada;
        r.numero = n.numero;
        r.nomeEp = n.nome;
        r.ext = n.ext;
        r.pos = 0;
        r.dur = 0;
        alvo = -1;
        falhas = 0;
        pausado = apresentado = false;
        carregar();
    }

    // ---- tela ----
    void mostrar(long ms) {
        osd.setVisibility(View.VISIBLE);
        posFala();
        desenhar();
        h.removeCallbacks(esconder);
        if (ms > 0) h.postDelayed(esconder, ms);
    }

    void desenhar() {
        if (p == null) return;
        long d = Math.max(0, p.getDuration()), q = alvo >= 0 ? alvo : p.getCurrentPosition();
        simbolo.setText(alvo >= 0 ? "◆" : p.getPlayWhenReady() ? "▶" : "❚❚");
        barra.setProgress(d > 0 ? (int) (1000 * q / d) : 0);
        barra.setSecondaryProgress(d > 0 ? (int) (1000 * p.getBufferedPosition() / d) : 0);
        tempo.setText(Titulo.tempo(q) + " / " + Titulo.tempo(d));
    }

    /** Segurar acelera. So busca no servidor quando solta, para nao fazer dezenas de pedidos. */
    void mover(int lado, int repete) {
        if (p == null || p.getDuration() == C.TIME_UNSET) return;
        long s = repete < 5 ? 10000 : repete < 20 ? 30000 : 120000;
        if (alvo < 0) alvo = p.getCurrentPosition();
        alvo = Math.max(0, Math.min(p.getDuration() - 5000, alvo + lado * s));
        mostrar(4000);
        h.removeCallbacks(pular);
        h.postDelayed(pular, 600);
    }

    void pularAgora() {
        if (p != null && alvo >= 0) {
            p.seekTo(alvo);
            r.pos = alvo;
        }
        alvo = -1;
    }

    void pausar() {
        if (p == null) return;
        pausado = p.getPlayWhenReady();
        p.setPlayWhenReady(!pausado);
        mostrar(pausado ? 0 : 2500);
        if (pausado) guardar();
    }

    void opcoes() {
        List<String> n =
                new ArrayList<>(
                        Arrays.asList("Áudio", "Legenda", "Tamanho da imagem", "Voltar ao começo"));
        if (proximo() != null) n.add("Próximo episódio");
        new AlertDialog.Builder(this)
                .setTitle(titulo)
                .setItems(
                        n.toArray(new String[0]),
                        (d, w) -> {
                            if (w == 0) faixas(C.TRACK_TYPE_AUDIO, "Áudio");
                            else if (w == 1) menuLegenda();
                            else if (w == 3) {
                                alvo = 0;
                                pularAgora();
                            } else if (w == 4) {
                                guardar();
                                Titulo.Episodio x = proximo();
                                if (x != null) avancar(x);
                            } else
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

    void faixas(int tipo, String nomeTipo) {
        if (p == null) return;
        List<Tocador.Faixa> l = Tocador.faixas(p, tipo);
        boolean leg = tipo == C.TRACK_TYPE_TEXT;
        if (l.isEmpty()) {
            aviso(
                    leg
                            ? "Este vídeo não traz legenda embutida."
                            : "Este vídeo não informa faixas de áudio.");
            return;
        }
        List<String> n = new ArrayList<>();
        int m = leg ? 0 : -1;
        if (leg) n.add("Desligada");
        for (Tocador.Faixa f : l) {
            if (f.ativa) m = n.size();
            n.add(f.nome);
        }
        new AlertDialog.Builder(this)
                .setTitle(nomeTipo)
                .setSingleChoiceItems(
                        n.toArray(new String[0]),
                        m,
                        (d, i) -> {
                            d.dismiss();
                            if (p == null) return;
                            Tocador.Faixa f = leg ? (i == 0 ? null : l.get(i - 1)) : l.get(i);
                            Tocador.escolher(p, tipo, f);
                            String idioma = f == null ? null : f.grupo.getFormat(f.indice).language;
                            if (idioma != null) {
                                TrackSelectionParameters.Builder b =
                                        p.getTrackSelectionParameters().buildUpon();
                                if (leg) b.setPreferredTextLanguage(idioma);
                                else b.setPreferredAudioLanguage(idioma);
                                p.setTrackSelectionParameters(b.build());
                            }
                        })
                .show(); // vale para o proximo episodio
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean d = e.getAction() == KeyEvent.ACTION_DOWN, um = d && e.getRepeatCount() == 0;
        if (osd == null) return super.dispatchKeyEvent(e);
        if (sincronizando) {
            if (d && k == KeyEvent.KEYCODE_DPAD_LEFT) {
                atraso -= 250;
                dizerSinc();
            } else if (d && k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                atraso += 250;
                dizerSinc();
            } else if (!d
                    && (k == KeyEvent.KEYCODE_BACK
                            || k == KeyEvent.KEYCODE_DPAD_CENTER
                            || k == KeyEvent.KEYCODE_ENTER)) fimSinc();
            else if (k != KeyEvent.KEYCODE_BACK
                    && k != KeyEvent.KEYCODE_DPAD_CENTER
                    && k != KeyEvent.KEYCODE_ENTER
                    && k != KeyEvent.KEYCODE_DPAD_LEFT
                    && k != KeyEvent.KEYCODE_DPAD_RIGHT) return super.dispatchKeyEvent(e);
            return true;
        }
        if (contando) {
            if (k == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e);
            if (um
                    && (k == KeyEvent.KEYCODE_DPAD_CENTER
                            || k == KeyEvent.KEYCODE_ENTER
                            || k == KeyEvent.KEYCODE_MEDIA_NEXT)) {
                segurou = true;
                Titulo.Episodio n = proximo();
                if (n != null) avancar(n);
            }
            return true;
        }
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                if (d) mover(-1, e.getRepeatCount());
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (d) mover(1, e.getRepeatCount());
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_INFO:
                if (um) mostrar(5000);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MENU:
                if (um) opcoes();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (um) segurou = false;
                else if (d && !segurou) {
                    segurou = true;
                    opcoes();
                } else if (!d && !segurou) pausar();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (um) pausar();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (um && p != null && !p.getPlayWhenReady()) pausar();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (um && p != null && p.getPlayWhenReady()) pausar();
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                if (um) {
                    Titulo.Episodio n = proximo();
                    if (n != null) {
                        guardar();
                        avancar(n);
                    }
                }
                return true;
            case KeyEvent.KEYCODE_MEDIA_STOP:
                if (um) finish();
                return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (osd == null) return;
        if (!App.liberado && banco.tituloBloqueado(r.tipo, r.item)) {
            finish();
            return;
        }
        p = Tocador.criar(this, true, local() ? servidor.autorizacao() : null);
        p.setSeekParameters(SeekParameters.CLOSEST_SYNC);
        p.addListener(this);
        video.setPlayer(p);
        falhas = 0;
        carregar();
        relogio.run();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!contando) guardar();
        parou();
    } // antes de a tela anterior voltar

    @Override
    protected void onStop() {
        super.onStop();
        if (p != null) {
            h.removeCallbacksAndMessages(null);
            video.setPlayer(null);
            p.release();
            p = null;
        }
        if (contando) finish();
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putLong("ep", r.episodio);
        b.putInt("t", r.temporada);
        b.putInt("n", r.numero);
        b.putString("nome", r.nomeEp);
        b.putString("ext", r.ext);
        b.putLong("pos", r.pos);
    }
}
