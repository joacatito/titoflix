package ch.tito.titoflix.tela;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;

import ch.tito.titoflix.dados.Conta;
import ch.tito.titoflix.regra.Canal;
import ch.tito.titoflix.servico.Rede;

import java.util.*;

/**
 * Um unico video por vez: fecha o anterior antes de abrir o proximo, porque a conta permite uma
 * tela.
 */
@UnstableApi
final class Tocador implements Player.Listener {
    interface Ouvinte {
        void estado(String mensagem);
    }

    static final int TENTATIVAS = 6;
    final ExoPlayer p;
    final Ouvinte o;
    final Handler h = new Handler(Looper.getMainLooper());
    private String ts, hls;
    private boolean usandoHls, tocou;
    private int falhas;
    private final Runnable abrir = this::abrirAgora,
            travado =
                    () -> {
                        falhas++;
                        tentar(null);
                    };
    private final Runnable estavel = () -> falhas = 0;

    Tocador(Context c, PlayerView v, Ouvinte o) {
        this.o = o;
        p = criar(c, false);
        p.addListener(this);
        p.setPlayWhenReady(true);
        v.setPlayer(p);
    }

    static ExoPlayer criar(Context c, boolean filme) {
        return criar(c, filme, null);
    }

    /** autorizacao: so para o Jellyfin de casa; nesse caso nao segue para outro endereco. */
    static ExoPlayer criar(Context c, boolean filme, String autorizacao) {
        DefaultHttpDataSource.Factory http =
                new DefaultHttpDataSource.Factory()
                        .setUserAgent(Rede.AGENTE)
                        .setAllowCrossProtocolRedirects(true)
                        .setConnectTimeoutMs(10000)
                        .setReadTimeoutMs(autorizacao == null ? 12000 : 30000);
        if (autorizacao != null)
            http.setAllowCrossProtocolRedirects(false)
                    .setDefaultRequestProperties(
                            Collections.singletonMap("Authorization", autorizacao));
        ExoPlayer p =
                new ExoPlayer.Builder(
                                c, new DefaultRenderersFactory(c).setEnableDecoderFallback(true))
                        .setMediaSourceFactory(
                                new DefaultMediaSourceFactory(
                                                http) // so http(s): uma lista maliciosa nao abre
                                        // file:// nem content://
                                        // as tentativas sao nossas: sem isto cada falha viraria
                                        // varios pedidos ao provedor
                                        .setLoadErrorHandlingPolicy(
                                                new androidx.media3.exoplayer.upstream
                                                        .DefaultLoadErrorHandlingPolicy(1)))
                        .setLoadControl(
                                new DefaultLoadControl.Builder()
                                        .setBufferDurationsMs(
                                                filme ? 25000 : 12000,
                                                filme ? 50000 : 30000,
                                                1200,
                                                2500)
                                        .setTargetBufferBytes(24 << 20)
                                        .setPrioritizeTimeOverSizeThresholds(false)
                                        .build())
                        .setAudioAttributes(
                                new AudioAttributes.Builder()
                                        .setUsage(C.USAGE_MEDIA)
                                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                                        .build(),
                                true)
                        .build();
        p.setTrackSelectionParameters(
                p.getTrackSelectionParameters()
                        .buildUpon()
                        .setPreferredAudioLanguages("pt", "por")
                        .build());
        return p;
    }

    void tocar(Canal c, Conta conta, boolean preferirHls) {
        h.removeCallbacksAndMessages(null);
        p.stop();
        p.clearMediaItems();
        falhas = 0;
        if (c.url != null && !c.url.isEmpty()) {
            ts = hls = c.url;
        } else {
            ts = conta.aoVivo(c.id, false);
            hls = conta.aoVivo(c.id, true);
        }
        usandoHls = preferirHls;
        o.estado("Abrindo…");
        h.postDelayed(abrir, 250); // zapear rapido nao abre canais no caminho
    }

    private void abrirAgora() {
        String u = usandoHls ? hls : ts;
        MediaItem.Builder b = new MediaItem.Builder().setUri(u);
        if (usandoHls || u.contains(".m3u8")) b.setMimeType(MimeTypes.APPLICATION_M3U8);
        tocou = false;
        p.setMediaItem(b.build());
        p.prepare();
        p.play();
    }

    private void tentar(PlaybackException e) {
        h.removeCallbacksAndMessages(null);
        p.stop();
        if (falhas > (codigo(e) >= 400 && codigo(e) < 500 ? 2 : TENTATIVAS)) {
            o.estado(explicar(e));
            return;
        }
        if (!tocou && !ts.equals(hls)) usandoHls = !usandoHls; // nem abriu: tenta o outro formato
        o.estado("Reconectando… (" + falhas + "/" + TENTATIVAS + ")");
        h.postDelayed(abrir, Math.min(8000, 700L << Math.min(falhas, 4)));
    }

    static int codigo(Throwable t) {
        for (; t != null; t = t.getCause())
            if (t instanceof HttpDataSource.InvalidResponseCodeException)
                return ((HttpDataSource.InvalidResponseCodeException) t).responseCode;
        return 0;
    }

    static String explicar(PlaybackException e) {
        int r = codigo(e);
        if (r == 401 || r == 403 || r == 456 || r == 458)
            return "O servidor recusou o canal. A conta pode ter vencido ou estar aberta em outra"
                    + " tela.";
        if (r > 0) return "Este canal está fora do ar (erro " + r + ").";
        if (e != null && e.errorCode >= 4000 && e.errorCode < 5000)
            return "A TV não consegue decodificar este canal.";
        return "Não consegui abrir este canal. Tente outro ou tente de novo.";
    }

    void parar() {
        h.removeCallbacksAndMessages(null);
        p.stop();
        p.clearMediaItems();
    }

    void soltar() {
        parar();
        p.removeListener(this);
        p.release();
    }

    @Override
    public void onPlayerError(PlaybackException e) {
        falhas++;
        tentar(e);
    }

    @Override
    public void onPlaybackStateChanged(int s) {
        h.removeCallbacks(travado);
        h.removeCallbacks(estavel);
        if (s == Player.STATE_BUFFERING) h.postDelayed(travado, 20000);
        else if (s == Player.STATE_READY) {
            tocou = true;
            o.estado(null);
            h.postDelayed(estavel, 15000);
        } else if (s == Player.STATE_ENDED) {
            falhas++;
            tentar(null);
        } // canal ao vivo nao "termina": o servidor fechou
    }

    // ---- faixas ----
    static final class Faixa {
        String nome;
        boolean ativa;
        TrackGroup grupo;
        int indice;
    }

    List<Faixa> faixas(int tipo) {
        return faixas(p, tipo);
    }

    void escolher(int tipo, Faixa f) {
        escolher(p, tipo, f);
    }

    static List<Faixa> faixas(ExoPlayer p, int tipo) {
        List<Faixa> l = new ArrayList<>();
        for (Tracks.Group g : p.getCurrentTracks().getGroups())
            if (g.getType() == tipo)
                for (int i = 0; i < g.length; i++)
                    if (g.isTrackSupported(i)) {
                        Format f = g.getTrackFormat(i);
                        Faixa x = new Faixa();
                        x.grupo = g.getMediaTrackGroup();
                        x.indice = i;
                        x.ativa = g.isTrackSelected(i);
                        String idioma =
                                f.language == null || f.language.equals("und")
                                        ? "Faixa " + (l.size() + 1)
                                        : Locale.forLanguageTag(f.language)
                                                .getDisplayName(new Locale("pt", "BR"));
                        x.nome =
                                (f.label != null && !f.label.isEmpty() ? f.label + " – " : "")
                                        + idioma
                                        + (f.channelCount > 2
                                                ? " (" + f.channelCount + " canais)"
                                                : "");
                        l.add(x);
                    }
        return l;
    }

    static void escolher(ExoPlayer p, int tipo, Faixa f) {
        TrackSelectionParameters.Builder b =
                p.getTrackSelectionParameters()
                        .buildUpon()
                        .clearOverridesOfType(tipo)
                        .setTrackTypeDisabled(tipo, f == null);
        if (f != null) b.setOverrideForType(new TrackSelectionOverride(f.grupo, f.indice));
        p.setTrackSelectionParameters(b.build());
    }
}
