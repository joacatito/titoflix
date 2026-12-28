package ch.tito.titoflix.servico;

import android.content.Context;
import android.os.*;

import ch.tito.titoflix.App;
import ch.tito.titoflix.dados.Banco;
import ch.tito.titoflix.dados.Cofre;
import ch.tito.titoflix.regra.Canal;
import ch.tito.titoflix.regra.Titulo;

import org.json.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * TitoFlix Local: filmes e series do Jellyfin de casa. O servidor e o dono do andamento, dos
 * favoritos e dos vistos; aqui fica uma copia para a tela abrir na hora.
 */
public final class Local {
    static final int VERSAO_MS = 10 * 60000;
    public static volatile String estado, erro;
    private static volatile long andamentoEm;

    public static final class Recusada extends Rede.Falha {
        public Recusada() {
            super(
                    "O Jellyfin não reconhece mais esta TV. Conecte de novo em Configurações >"
                            + " TitoFlix Local.");
        }
    }

    public final String base, token, usuario, nome, aparelho;

    private Local(String b, String t, String u, String n, String a) {
        base = b;
        token = t;
        usuario = u;
        nome = n;
        aparelho = a;
    }

    public static Local de(Cofre f) {
        String s = f.abrir("local");
        if (s == null) return null;
        String[] v = s.split("\n", -1);
        return v.length == 4 ? new Local(v[0], v[1], v[2], v[3], aparelho(f)) : null;
    }

    public static boolean ligado(Cofre f) {
        return f.p.contains("local");
    }

    private static String aparelho(Cofre f) {
        String a = f.p.getString("aparelho", null);
        if (a == null) {
            a = UUID.randomUUID().toString();
            f.p.edit().putString("aparelho", a).apply();
        }
        return a;
    }

    // ================= rede =================
    public String autorizacao() {
        return "MediaBrowser Client=\"TitoFlix\", Device=\""
                + Build.MODEL.replaceAll("[^A-Za-z0-9 ._-]", "")
                + "\", DeviceId=\""
                + aparelho
                + "\", Version=\"0.11\""
                + (token == null ? "" : ", Token=\"" + token + "\"");
    }

    private static String conferir(String s) throws IOException {
        s = s.trim().replaceFirst("/+$", "");
        if (!s.matches("(?i)https?://.*")) s = "https://" + s;
        URL u;
        try {
            u = new URL(s);
        } catch (MalformedURLException e) {
            throw new Rede.Falha("Endereço inválido.");
        }
        if (u.getHost().isEmpty() || u.getUserInfo() != null)
            throw new Rede.Falha("Endereço inválido.");
        if (u.getProtocol().equals("http")) {
            InetAddress a;
            try {
                a = InetAddress.getByName(u.getHost());
            } catch (UnknownHostException e) {
                throw new Rede.Falha("Não encontrei o Jellyfin na rede.");
            }
            if (!a.isSiteLocalAddress() && !a.isLoopbackAddress())
                throw new Rede.Falha("Fora da rede de casa, use só endereço https.");
        }
        return s;
    }

    String pedir(String metodo, String caminho, String corpo) throws IOException {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(base + caminho).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(5000);
            c.setReadTimeout(30000);
            c.setRequestMethod(metodo);
            c.setRequestProperty("Authorization", autorizacao());
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", Rede.AGENTE);
            try {
                if (metodo.equals("POST")) {
                    byte[] b = (corpo == null ? "" : corpo).getBytes(StandardCharsets.UTF_8);
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json");
                    c.setFixedLengthStreamingMode(b.length);
                    try (OutputStream o = c.getOutputStream()) {
                        o.write(b);
                    }
                }
                int r = c.getResponseCode();
                if (r == 401) throw new Recusada();
                if (r >= 300)
                    throw new Rede.Falha(
                            r >= 502 && r <= 504
                                    ? "O servidor de casa respondeu, mas o Jellyfin está fora do ar"
                                            + " (erro "
                                            + r
                                            + "). Espere um minuto ou reinicie o Jellyfin."
                                    : r == 403
                                            ? "Seu usuário do Jellyfin não tem permissão para isso."
                                            : r == 404
                                                    ? "O Jellyfin não encontrou este item. Atualize"
                                                            + " o TitoFlix Local."
                                                    : "O Jellyfin respondeu com erro " + r + ".");
                try (InputStream in =
                        r == 204 ? new ByteArrayInputStream(new byte[0]) : c.getInputStream()) {
                    return new String(Rede.ler(in, 24 << 20), StandardCharsets.UTF_8);
                }
            } finally {
                c.disconnect();
            }
        } catch (Rede.Falha e) {
            throw e;
        } catch (javax.net.ssl.SSLException e) {
            for (Throwable t = e; t != null; t = t.getCause())
                if (t instanceof java.security.cert.CertificateException)
                    throw new Rede.Falha(
                            "Não confiei no certificado do Jellyfin. A raiz do Caddy pode ter"
                                    + " mudado.");
            throw new Rede.Falha("O Jellyfin não respondeu. Confira se o servidor está ligado.");
        } catch (UnknownHostException e) {
            throw new Rede.Falha("Não encontrei o Jellyfin na rede.");
        } catch (IOException e) {
            throw new Rede.Falha("O Jellyfin não respondeu. Confira se o servidor está ligado.");
        }
    }

    private JSONArray itens(String caminho) throws IOException, JSONException {
        JSONArray a =
                new JSONObject(
                                pedir(
                                        "GET",
                                        caminho
                                                + (caminho.contains("?") ? "&" : "?")
                                                + "userId="
                                                + usuario,
                                        null))
                        .optJSONArray("Items");
        return a == null ? new JSONArray() : a;
    }

    // ================= conectar (Quick Connect) =================
    /** Quem pediu a conexao. Chamado fora da thread da tela. */
    public interface Pareamento {
        boolean cancelado();

        void codigo(String codigo);

        void pronto();

        void falhou(String mensagem);
    }

    /**
     * Pede um codigo ao servidor e espera quem ja esta logado no Jellyfin aprovar. Nenhuma senha
     * passa por aqui.
     */
    public static void parear(Context c, String endereco, Pareamento o) {
        final Context a = c.getApplicationContext();
        final Cofre f = new Cofre(a);
        App.local.execute(() -> {
            try {
                Local s = new Local(conferir(endereco), null, "", "", aparelho(f));
                JSONObject q = s.iniciarPareamento();
                String segredo = q.getString("Secret");
                o.codigo(q.getString("Code"));
                long ate = SystemClock.elapsedRealtime() + 5 * 60000;
                while (!o.cancelado()) {
                    if (SystemClock.elapsedRealtime() > ate)
                        throw new Rede.Falha("O código venceu. Tente de novo.");
                    if (s.aprovado(segredo)) {
                        s.concluir(f, segredo);
                        erro = null;
                        o.pronto();
                        atualizar(a, true);
                        return;
                    }
                    Thread.sleep(2500);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException e) {
                o.falhou(e.getMessage());
            } catch (Exception e) {
                o.falhou("Não entendi a resposta do Jellyfin.");
            }
        });
    }

    private JSONObject iniciarPareamento() throws IOException, JSONException {
        try {
            return new JSONObject(pedir("POST", "/QuickConnect/Initiate", null));
        } catch (Recusada e) {
            throw new Rede.Falha(
                    "O Quick Connect está desligado no Jellyfin. Ligue em Painel > Geral e tente de"
                            + " novo.");
        }
    }

    private boolean aprovado(String segredo) throws IOException, JSONException {
        String r =
                pedir(
                        "GET",
                        "/QuickConnect/Connect?secret=" + URLEncoder.encode(segredo, "UTF-8"),
                        null);
        return new JSONObject(r).optBoolean("Authenticated");
    }

    /**
     * O aprovado() so diz quando chamar: quem decide e o servidor, que confere o segredo de novo
     * aqui.
     */
    private void concluir(Cofre f, String segredo) throws Exception {
        String corpo = new JSONObject().put("Secret", segredo).toString();
        JSONObject r = new JSONObject(pedir("POST", "/Users/AuthenticateWithQuickConnect", corpo));
        JSONObject u = r.getJSONObject("User");
        f.guardar(
                "local",
                String.join(
                        "\n",
                        base,
                        r.getString("AccessToken"),
                        u.getString("Id"),
                        u.optString("Name").replace("\n", " ")));
    }

    public static void desconectar(Context c) {
        Cofre f = new Cofre(c);
        Local s = de(f);
        f.p.edit().remove("local").remove("local_em").remove("local_fora").apply();
        erro = null;
        App.local.execute(() -> {
            if (s != null)
                try {
                    s.pedir("POST", "/Sessions/Logout", null);
                } catch (IOException e) { // servidor desligado: basta esquecer o login aqui
                }
            Banco.de(c).apagarLocal();
            Catalogo.vez++;
        });
    }

    // ================= sincronizar =================
    static long id(String guid) {
        return Long.parseUnsignedLong(guid.replace("-", "").substring(0, 16), 16) & Long.MAX_VALUE;
    }

    private static long ms(JSONObject o, String k) {
        return o == null ? 0 : o.optLong(k) / 10000;
    }

    private static long data(String s) {
        try {
            return java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static String txt(JSONObject o, String k) {
        return o.isNull(k) ? null : o.optString(k, null);
    }

    public static void atualizar(Context ctx, boolean forcar) {
        final Context a = ctx.getApplicationContext();
        final Cofre f = new Cofre(a);
        if (!ligado(f)) return;
        App.local.execute(() -> {
            Local s = de(f);
            if (s == null) return;
            long agora = System.currentTimeMillis(), idade = agora - f.p.getLong("local_em", 0);
            boolean tudo = forcar || idade < 0 || idade > VERSAO_MS;
            if (!tudo && Math.abs(agora - andamentoEm) < 3000) return;
            try {
                if (tudo) {
                    estado = "Lendo o Jellyfin…";
                    s.catalogo(Banco.de(a));
                    f.p.edit().putLong("local_em", agora).apply();
                }
                s.andamento(Banco.de(a), f);
                andamentoEm = System.currentTimeMillis();
                erro = null;
            } catch (IOException e) {
                erro = e.getMessage();
            } catch (JSONException | RuntimeException e) {
                erro = "Não entendi a resposta do Jellyfin.";
            } finally {
                estado = null;
                Catalogo.vez++;
            }
        });
    }

    private void catalogo(Banco b) throws IOException, JSONException {
        List<Canal.Categoria> cats = new ArrayList<>();
        List<Titulo> l = new ArrayList<>();
        Map<Long, Object[]> ids = new HashMap<>();
        JSONArray v = itens("/UserViews");
        for (int i = 0; i < v.length(); i++) {
            JSONObject o = v.getJSONObject(i);
            String tipo = txt(o, "CollectionType");
            if (tipo != null && !Arrays.asList("movies", "tvshows", "homevideos").contains(tipo))
                continue;
            Canal.Categoria k = new Canal.Categoria();
            k.id = o.getString("Id");
            k.nome = o.optString("Name");
            int antes = l.size();
            for (int de = 0; ; de += 500) {
                JSONArray p =
                        itens(
                                "/Items?parentId="
                                        + k.id
                                        + "&recursive=true&includeItemTypes=Movie,Series"
                                        + ("homevideos".equals(tipo) ? ",Video" : "")
                                        + "&fields=Overview,Genres,ProviderIds,DateCreated&enableImageTypes=Primary&sortBy=SortName&startIndex="
                                        + de
                                        + "&limit=500");
                for (int j = 0; j < p.length(); j++) {
                    JSONObject x = p.getJSONObject(j);
                    String g = x.getString("Id");
                    long id = id(g);
                    if (ids.containsKey(id)) continue;
                    Titulo t = new Titulo();
                    t.id = id;
                    t.tipo =
                            "Series".equals(x.optString("Type"))
                                    ? Titulo.SERIE_LOCAL
                                    : Titulo.FILME_LOCAL;
                    t.nome = x.optString("Name");
                    t.categoria = k.id;
                    if (t.nome.isEmpty()) continue;
                    t.ano = x.has("ProductionYear") ? x.optString("ProductionYear") : null;
                    t.nota = x.optDouble("CommunityRating", 0);
                    t.sinopse = txt(x, "Overview");
                    t.adicionado = data(x.optString("DateCreated")) / 1000;
                    JSONArray ge = x.optJSONArray("Genres");
                    if (ge != null && ge.length() > 0) {
                        StringBuilder sb = new StringBuilder();
                        for (int q = 0; q < Math.min(3, ge.length()); q++)
                            sb.append(q > 0 ? ", " : "").append(ge.optString(q));
                        t.genero = sb.toString();
                    }
                    JSONObject im = x.optJSONObject("ImageTags");
                    if (im != null && im.has("Primary"))
                        t.capa =
                                base
                                        + "/Items/"
                                        + g
                                        + "/Images/Primary?fillWidth=300&quality=85&tag="
                                        + im.getString("Primary");
                    JSONObject u = x.optJSONObject("UserData"), pr = x.optJSONObject("ProviderIds");
                    t.favorito = u != null && u.optBoolean("IsFavorite");
                    ids.put(
                            id,
                            new Object[] {
                                g, pr == null ? 0L : Catalogo.longo(pr.optString("Tmdb"))
                            });
                    l.add(t);
                }
                if (p.length() < 500) break;
            }
            if (l.size() > antes) cats.add(k);
        }
        b.guardarLocal(cats, l, ids);
    }

    /** O que esta pela metade e o proximo episodio de cada serie, como o Jellyfin ve. */
    private void andamento(Banco b, Cofre f) throws IOException, JSONException {
        List<Titulo.Retomada> l = new ArrayList<>();
        List<Long> quando = new ArrayList<>();
        Map<Long, String> ids = new HashMap<>();
        Set<String> fora = f.p.getStringSet("local_fora", new HashSet<>());
        for (int vez = 0; vez < 2; vez++) {
            JSONArray a =
                    itens(
                            vez == 0
                                    ? "/UserItems/Resume?mediaTypes=Video&includeItemTypes=Movie,Episode,Video&limit=30"
                                    : "/Shows/NextUp?enableResumable=false&limit=30");
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i), u = x.optJSONObject("UserData");
                boolean ep = "Episode".equals(x.optString("Type"));
                String g = x.getString("Id"), s = ep ? txt(x, "SeriesId") : g;
                if (s == null) continue;
                Titulo.Retomada r = new Titulo.Retomada();
                r.tipo = ep ? Titulo.SERIE_LOCAL : Titulo.FILME_LOCAL;
                r.item = id(s);
                r.episodio = id(g);
                r.temporada = x.optInt("ParentIndexNumber");
                r.numero = x.optInt("IndexNumber");
                if (ep) r.nomeEp = x.optString("Name");
                r.pos = ms(u, "PlaybackPositionTicks");
                r.dur = ms(x, "RunTimeTicks");
                if (fora.contains(r.item + ":" + r.episodio)) continue;
                ids.put(r.episodio, g);
                l.add(r);
                quando.add(u == null ? 0L : data(u.optString("LastPlayedDate")));
            }
        }
        b.andamentoLocal(l, quando, ids);
    }

    public List<Titulo.Episodio> episodios(Banco b, long serie) throws IOException {
        try {
            JSONArray a =
                    itens(
                            "/Shows/"
                                    + b.guid(serie)
                                    + "/Episodes?isMissing=false&enableImages=false");
            List<Titulo.Episodio> l = new ArrayList<>();
            Map<Long, String> ids = new HashMap<>();
            Map<Long, long[]> vistos = new HashMap<>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i), u = x.optJSONObject("UserData");
                String g = x.getString("Id");
                Titulo.Episodio e = new Titulo.Episodio();
                e.id = id(g);
                if (ids.put(e.id, g) != null) continue;
                e.temporada = x.optInt("ParentIndexNumber", 0);
                e.numero = x.optInt("IndexNumber", i + 1);
                e.nome = x.optString("Name");
                e.duracao = ms(x, "RunTimeTicks");
                l.add(e);
                long p = ms(u, "PlaybackPositionTicks"),
                        q = u == null ? 0 : data(u.optString("LastPlayedDate"));
                vistos.put(
                        e.id,
                        p > 0
                                ? new long[] {p, e.duracao, q}
                                : u != null && u.optBoolean("Played")
                                        ? new long[] {1, 1, q}
                                        : null);
            }
            l.sort((x, y) ->
                    x.temporada != y.temporada
                            ? Integer.compare(
                                    x.temporada == 0 ? 9999 : x.temporada,
                                    y.temporada == 0 ? 9999 : y.temporada)
                            : Integer.compare(x.numero, y.numero));
            b.vistosLocal(serie, ids, vistos);
            return l;
        } catch (JSONException | RuntimeException e) {
            throw new Rede.Falha("Não entendi a lista de episódios do Jellyfin.");
        }
    }

    public Catalogo.Ficha ficha(Banco b, long id) throws IOException {
        try {
            JSONObject o =
                    new JSONObject(
                            pedir("GET", "/Items/" + b.guid(id) + "?userId=" + usuario, null));
            Catalogo.Ficha f = new Catalogo.Ficha();
            f.duracao = ms(o, "RunTimeTicks");
            JSONArray g = o.optJSONArray("People");
            StringBuilder s = new StringBuilder();
            int n = 0;
            for (int i = 0; g != null && i < g.length() && n < 6; i++)
                if ("Actor".equals(g.getJSONObject(i).optString("Type"))) {
                    s.append(n++ > 0 ? ", " : "").append(g.getJSONObject(i).optString("Name"));
                }
            f.elenco = s.toString();
            return f;
        } catch (JSONException | RuntimeException e) {
            throw new Rede.Falha("Não entendi a resposta do Jellyfin.");
        }
    }

    // ================= tocar =================
    public static final class Legenda {
        int indice;
        public String idioma, nome;
        public boolean fora;
    }

    public static final class Fonte {
        public String guid, midia, sessao, video, audio;
        long dur;
        public List<Legenda> legendas = new ArrayList<>();
    }

    public Fonte fonte(Banco b, long id) throws IOException {
        try {
            Fonte f = new Fonte();
            f.guid = b.guid(id);
            JSONObject o =
                    new JSONObject(
                            pedir(
                                    "GET",
                                    "/Items/" + f.guid + "/PlaybackInfo?userId=" + usuario,
                                    null));
            f.sessao = o.optString("PlaySessionId");
            JSONArray ms = o.optJSONArray("MediaSources");
            if (ms == null || ms.length() == 0)
                throw new Rede.Falha("O Jellyfin não encontrou o arquivo deste vídeo.");
            JSONObject m = ms.getJSONObject(0);
            f.midia = m.getString("Id");
            f.dur = ms(m, "RunTimeTicks");
            JSONArray st = m.optJSONArray("MediaStreams");
            for (int i = 0; st != null && i < st.length(); i++) {
                JSONObject x = st.getJSONObject(i);
                String t = x.optString("Type");
                if (t.equals("Video") && f.video == null) f.video = x.optString("Codec");
                else if (t.equals("Audio") && f.audio == null) f.audio = x.optString("Codec");
                else if (t.equals("Subtitle") && x.optBoolean("IsTextSubtitleStream")) {
                    Legenda l = new Legenda();
                    l.indice = x.getInt("Index");
                    l.idioma = txt(x, "Language");
                    l.nome = txt(x, "Title");
                    l.fora = x.optBoolean("IsExternal");
                    f.legendas.add(l);
                }
            }
            return f;
        } catch (JSONException | RuntimeException e) {
            throw new Rede.Falha("Não entendi a resposta do Jellyfin.");
        }
    }

    /** O arquivo como ele e: o Pi so entrega, nao converte. */
    public String direto(Fonte f) {
        return base
                + "/Videos/"
                + f.guid
                + "/stream?static=true&mediaSourceId="
                + f.midia
                + "&playSessionId="
                + f.sessao;
    }

    /**
     * Mesmo video, so o audio vira AAC (leve para o Pi). Serve para DTS e outros que a TV nao toca.
     */
    public String soAudio(Fonte f) {
        return base
                + "/Videos/"
                + f.guid
                + "/master.m3u8?mediaSourceId="
                + f.midia
                + "&playSessionId="
                + f.sessao
                + "&deviceId="
                + aparelho
                + "&videoCodec="
                + f.video
                + "&audioCodec=aac&audioBitrate=256000&videoBitrate=140000000&maxAudioChannels=2&transcodingMaxAudioChannels=2&segmentContainer=ts&minSegments=1&breakOnNonKeyFrames=false&allowVideoStreamCopy=true&allowAudioStreamCopy=false&requireAvc=false&enableAudioVbrEncoding=false";
    }

    public static boolean copiavel(Fonte f) {
        return "h264".equals(f.video) || "hevc".equals(f.video);
    }

    public String urlLegenda(Fonte f, Legenda l) {
        return base
                + "/Videos/"
                + f.guid
                + "/"
                + f.midia
                + "/Subtitles/"
                + l.indice
                + "/0/Stream.srt";
    }

    /** etapa: "" comecou, "/Progress" andando, "/Stopped" parou. */
    public static void relatar(
            Context c, Fonte f, String etapa, long pos, boolean pausado, boolean convertendo) {
        if (f == null) return;
        final Local s = de(new Cofre(c));
        if (s == null) return;
        App.local.execute(() -> {
            try {
                s.pedir(
                        "POST",
                        "/Sessions/Playing" + etapa,
                        new JSONObject()
                                .put("ItemId", f.guid)
                                .put("MediaSourceId", f.midia)
                                .put("PlaySessionId", f.sessao)
                                .put("PositionTicks", Math.max(0, pos) * 10000)
                                .put("IsPaused", pausado)
                                .put("CanSeek", true)
                                .put("PlayMethod", convertendo ? "Transcode" : "DirectPlay")
                                .toString());
                if (etapa.equals("/Stopped") && convertendo)
                    s.pedir(
                            "DELETE",
                            "/Videos/ActiveEncodings?deviceId="
                                    + s.aparelho
                                    + "&playSessionId="
                                    + f.sessao,
                            null);
            } catch (IOException | JSONException e) { // o proximo aviso de posicao corrige
            }
        });
    }

    private static void avisarServidor(
            Context c, String metodo, String antes, long id, String depois, String corpo) {
        final Context a = c.getApplicationContext();
        final Local s = de(new Cofre(a));
        if (s == null) return;
        App.local.execute(() -> {
            try {
                s.pedir(metodo, antes + Banco.de(a).guid(id) + depois, corpo);
            } catch (IOException e) {
                erro = e.getMessage();
            }
        });
    }

    public static void favoritar(Context c, long id, boolean sim) {
        avisarServidor(c, sim ? "POST" : "DELETE", "/UserFavoriteItems/", id, "", null);
    }

    public static void marcar(Context c, long id, boolean visto) {
        avisarServidor(c, visto ? "POST" : "DELETE", "/UserPlayedItems/", id, "", null);
    }

    /**
     * Tira de Continue assistindo: zera a posicao no servidor e lembra, para o "proximo episodio"
     * nao trazer de volta.
     */
    public static void tirar(Context c, Titulo.Retomada r) {
        if (r == null) return;
        Cofre f = new Cofre(c);
        Set<String> x = new HashSet<>(f.p.getStringSet("local_fora", new HashSet<>()));
        x.add(r.item + ":" + r.episodio);
        f.p.edit().putStringSet("local_fora", x).apply();
        if (r.pos > 0)
            avisarServidor(
                    c,
                    "POST",
                    "/UserItems/",
                    r.episodio,
                    "/UserData",
                    "{\"PlaybackPositionTicks\":0}");
    }

    public static void devolver(Context c, long item) {
        Cofre f = new Cofre(c);
        Set<String> x = new HashSet<>(f.p.getStringSet("local_fora", new HashSet<>()));
        if (x.removeIf(s -> s.startsWith(item + ":")))
            f.p.edit().putStringSet("local_fora", x).apply();
    }
}
