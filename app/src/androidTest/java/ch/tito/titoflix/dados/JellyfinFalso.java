package ch.tito.titoflix.dados;

import static org.junit.Assert.*;

import android.content.Context;

import ch.tito.titoflix.servico.Local;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Jellyfin de mentira: um filme e uma serie de dois episodios, com pareamento e video. */
public final class JellyfinFalso {
    public static final String FILME = "aaaaaaaaaaaaaaaa0000000000000001",
            SERIE = "bbbbbbbbbbbbbbbb0000000000000001",
            EP1 = "cccccccccccccccc0000000000000001",
            EP2 = "dddddddddddddddd0000000000000001",
            TOKEN = "token-de-teste";
    public final Servidor j;
    public volatile boolean aprovado, foraDoAr, expulso, quickConnectDesligado;

    /** Fechada, segura a resposta sobre o episodio 2: imita um servidor lento. */
    public volatile CountDownLatch porta = new CountDownLatch(0);

    public JellyfinFalso() throws Exception {
        j = new Servidor(this::responder);
    }

    public void fechar() {
        porta.countDown();
        j.fechar();
    }

    /** Pareia e espera a primeira leitura do acervo. */
    public void parear(Context c) throws Exception {
        AtomicReference<String> fim = new AtomicReference<>();
        Local.parear(c, j.base(), pareamento(fim, new AtomicReference<>()));
        aprovado = true;
        Cenario.ate("parear", () -> fim.get() != null);
        assertEquals("pronto", fim.get());
        Cenario.esperarFilas();
    }

    public static Local.Pareamento pareamento(
            AtomicReference<String> fim, AtomicReference<String> codigo) {
        return new Local.Pareamento() {
            public boolean cancelado() {
                return false;
            }

            public void codigo(String x) {
                codigo.set(x);
            }

            public void pronto() {
                fim.set("pronto");
            }

            public void falhou(String m) {
                fim.set(m);
            }
        };
    }

    private Servidor.Resposta responder(Servidor.Pedido p) throws Exception {
        String u = p.caminho;
        if (foraDoAr) return new Servidor.Resposta(502, "");
        if (u.startsWith("/QuickConnect/Initiate"))
            return quickConnectDesligado
                    ? new Servidor.Resposta(401, "")
                    : ok("{'Secret':'seg redo','Code':'123456'}");
        if (u.startsWith("/QuickConnect/Connect")) return ok("{'Authenticated':" + aprovado + "}");
        if (u.startsWith("/Users/AuthenticateWithQuickConnect"))
            return p.corpo.contains("seg redo")
                    ? ok("{'AccessToken':'" + TOKEN + "','User':{'Id':'u1','Name':'Tito'}}")
                    : new Servidor.Resposta(401, "");
        if (expulso
                || !p.cabecalhos
                        .getOrDefault("authorization", "")
                        .contains("Token=\"" + TOKEN + "\"")) return new Servidor.Resposta(401, "");
        if (!p.metodo.equals("GET")) return new Servidor.Resposta(204, "");
        if (u.startsWith("/UserViews"))
            return ok(
                    "{'Items':[{'Id':'v1','Name':'Tudo','CollectionType':'movies'},{'Id':'v2','Name':'Música','CollectionType':'music'}]}");
        if (u.startsWith("/Items?"))
            return ok(
                    "{'Items':[{'Id':'"
                            + FILME
                            + "','Type':'Movie','Name':'Farol"
                            + " Antigo','ProductionYear':1999,'CommunityRating':7.4,'Genres':['Drama'],'ProviderIds':{'Tmdb':'42'},'UserData':{'IsFavorite':true}},"
                            + "{'Id':'"
                            + SERIE
                            + "','Type':'Series','Name':'Vila Clara','Overview':null}]}");
        if (u.startsWith("/UserItems/Resume"))
            return ok(
                    "{'Items':[{'Id':'"
                            + EP1
                            + "','Type':'Episode','SeriesId':'"
                            + SERIE
                            + "','ParentIndexNumber':1,'IndexNumber':1,'Name':'Um','RunTimeTicks':12000000000,'UserData':{'PlaybackPositionTicks':3000000000,'LastPlayedDate':'2026-12-01T10:00:00Z'}}]}");
        if (u.startsWith("/Shows/NextUp")) return ok("{'Items':[]}");
        if (u.startsWith("/Shows/" + SERIE))
            return ok(
                    "{'Items':[{'Id':'"
                            + EP2
                            + "','Name':'Dois','ParentIndexNumber':1,'IndexNumber':2,'UserData':{'Played':true}},{'Id':'"
                            + EP1
                            + "','Name':'Um','ParentIndexNumber':1,'IndexNumber':1,'RunTimeTicks':12000000000,'UserData':{'PlaybackPositionTicks':3000000000}}]}");
        if (u.startsWith("/Items/" + FILME + "/PlaybackInfo"))
            return ok(
                    "{'PlaySessionId':'ps1','MediaSources':[{'Id':'m1','RunTimeTicks':12000000000,'MediaStreams':[{'Type':'Video','Codec':'h264'},{'Type':'Audio','Codec':'dts'},{'Type':'Subtitle','IsTextSubtitleStream':true,'Index':3,'Language':'por','IsExternal':true},{'Type':'Subtitle','IsTextSubtitleStream':false,'Index':4}]}]}");
        if (u.endsWith("/PlaybackInfo") || u.contains("/PlaybackInfo?")) {
            if (u.contains(EP2)) porta.await(60, TimeUnit.SECONDS);
            return ok(
                    "{'PlaySessionId':'ps2','MediaSources':[{'Id':'m2','RunTimeTicks':600000000,'MediaStreams':[{'Type':'Video','Codec':'h264'},{'Type':'Audio','Codec':'aac'}]}]}");
        }
        if (u.startsWith("/Videos/"))
            return new Servidor.Resposta(200, Cenario.arquivo("video.mp4"));
        return new Servidor.Resposta(404, "");
    }

    private static Servidor.Resposta ok(String s) {
        return new Servidor.Resposta(200, s.replace('\'', '"'));
    }
}
