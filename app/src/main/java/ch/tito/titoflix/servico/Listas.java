package ch.tito.titoflix.servico;

import android.content.Context;
import android.util.JsonReader;
import android.util.JsonToken;
import android.util.Xml;

import ch.tito.titoflix.dados.Banco;
import ch.tito.titoflix.dados.Cofre;
import ch.tito.titoflix.dados.Conta;
import ch.tito.titoflix.regra.Canal;
import ch.tito.titoflix.regra.Fuso;

import org.xmlpull.v1.XmlPullParser;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/**
 * Baixa e interpreta login, canais (Xtream ou M3U) e guia, sempre em fluxo: nada fica inteiro na
 * memoria.
 */
public final class Listas {
    public interface Aviso {
        void diga(String texto);
    }

    public static void entrarEAtualizar(Context ctx, Conta c, Aviso a) throws IOException {
        Banco b = Banco.de(ctx);
        Cofre f = new Cofre(ctx);
        List<Canal.Categoria> cats = new ArrayList<>();
        List<Canal> canais = new ArrayList<>();
        String guia = null;
        try {
            if (c.ehM3u()) {
                a.diga("Baixando a lista…");
                try (InputStream in = Rede.abrir(c.m3u, c.semCripto)) {
                    guia =
                            m3u(
                                    new BufferedReader(
                                            new InputStreamReader(in, StandardCharsets.UTF_8)),
                                    cats,
                                    canais);
                }
            } else {
                a.diga("Entrando…");
                login(c, f);
                a.diga("Baixando categorias…");
                categorias(c, cats);
                a.diga("Baixando canais…");
                canais(c, canais);
                guia = c.guia();
            }
        } catch (Rede.Falha e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new Rede.Falha("O servidor enviou uma resposta que não entendi.");
        }
        if (canais.isEmpty()) throw new Rede.Falha("O servidor não enviou nenhum canal.");
        Set<String> tem = new HashSet<>();
        for (Canal.Categoria k : cats) tem.add(k.id);
        for (Canal n : canais)
            if (!tem.contains(n.categoria)) {
                n.categoria = "outros";
                if (tem.add("outros")) {
                    Canal.Categoria k = new Canal.Categoria();
                    k.id = "outros";
                    k.nome = "Outros";
                    cats.add(k);
                }
            }
        a.diga("Gravando " + canais.size() + " canais…");
        b.trocarCanais(cats, canais);
        f.p.edit()
                .putLong("listas_em", System.currentTimeMillis())
                .putString("guia", c.ehM3u() ? guia : null)
                .apply();
    }

    static JsonReader json(Conta c, String acao) throws IOException {
        JsonReader r =
                new JsonReader(
                        new InputStreamReader(
                                Rede.abrir(c.api(acao), c.semCripto), StandardCharsets.UTF_8));
        r.setLenient(true);
        return r;
    }

    static String texto(JsonReader r) throws IOException {
        JsonToken t = r.peek();
        if (t == JsonToken.STRING || t == JsonToken.NUMBER) return r.nextString();
        if (t == JsonToken.BOOLEAN) return r.nextBoolean() ? "1" : "0";
        r.skipValue();
        return "";
    }

    static void login(Conta c, Cofre f) throws IOException {
        Map<String, String> m = new HashMap<>();
        try (JsonReader r = json(c, null)) {
            if (r.peek() != JsonToken.BEGIN_OBJECT)
                throw new Rede.Falha("Usuário ou senha incorretos.");
            r.beginObject();
            while (r.hasNext()) {
                if (r.nextName().equals("user_info") && r.peek() == JsonToken.BEGIN_OBJECT) {
                    r.beginObject();
                    while (r.hasNext()) m.put(r.nextName(), texto(r));
                    r.endObject();
                } else if (r.peek() == JsonToken.BEGIN_OBJECT) {
                    r.beginObject();
                    while (r.hasNext()) {
                        String k = r.nextName();
                        m.put("srv_" + k, texto(r));
                    }
                    r.endObject();
                } else r.skipValue();
            }
        }
        if (!"1".equals(m.get("auth"))) throw new Rede.Falha("Usuário ou senha incorretos.");
        String s = m.get("status");
        long vence = 0;
        try {
            vence = Long.parseLong(m.get("exp_date")) * 1000;
        } catch (RuntimeException e) { // sem data de vencimento
        }
        long relogio =
                0; // quanto o relogio da TV esta diferente do servidor (que pode vir de cache de
        // alguns minutos)
        try {
            relogio =
                    System.currentTimeMillis() - Long.parseLong(m.get("srv_timestamp_now")) * 1000;
        } catch (RuntimeException e) { // servidor sem hora: nao da para comparar
        }
        f.p.edit()
                .putString("fuso", m.get("srv_timezone"))
                .putLong("relogio", relogio)
                .putString("status", s)
                .putLong("vence", vence)
                .putString("telas", m.get("max_connections"))
                .apply();
        if (s != null && !s.isEmpty() && !s.equalsIgnoreCase("Active"))
            throw new Rede.Falha(
                    s.equalsIgnoreCase("Expired")
                            ? "Sua assinatura venceu."
                            : "Sua conta não está ativa (" + s + ").");
    }

    static void categorias(Conta c, List<Canal.Categoria> l) throws IOException {
        categorias(c, "get_live_categories", l);
    }

    static void categorias(Conta c, String acao, List<Canal.Categoria> l) throws IOException {
        try (JsonReader r = json(c, acao)) {
            if (r.peek() != JsonToken.BEGIN_ARRAY) return;
            r.beginArray();
            while (r.hasNext()) {
                Canal.Categoria k = new Canal.Categoria();
                r.beginObject();
                while (r.hasNext())
                    switch (r.nextName()) {
                        case "category_id":
                            k.id = texto(r);
                            break;
                        case "category_name":
                            k.nome = texto(r).trim();
                            break;
                        default:
                            r.skipValue();
                    }
                r.endObject();
                if (k.id != null && k.nome != null) l.add(k);
            }
        }
    }

    static void canais(Conta c, List<Canal> l) throws IOException {
        try (JsonReader r = json(c, "get_live_streams")) {
            if (r.peek() != JsonToken.BEGIN_ARRAY) return;
            r.beginArray();
            while (r.hasNext()) {
                Canal n = new Canal();
                r.beginObject();
                while (r.hasNext())
                    switch (r.nextName()) {
                        case "num":
                            try {
                                n.num = (int) Double.parseDouble(texto(r));
                            } catch (
                                    NumberFormatException e) { // sem numero: usa a posicao na lista
                            }
                            break;
                        case "name":
                            n.nome = texto(r).trim();
                            break;
                        case "stream_id":
                            n.id = texto(r);
                            break;
                        case "stream_icon":
                            n.icone = texto(r);
                            break;
                        case "epg_channel_id":
                            n.epg = texto(r);
                            break;
                        case "category_id":
                            n.categoria = texto(r);
                            break;
                        default:
                            r.skipValue();
                    }
                r.endObject();
                if (n.id != null && n.id.matches("[0-9]+") && n.nome != null) {
                    if (n.num == 0) n.num = l.size() + 1;
                    l.add(n);
                }
            }
        }
    }

    private static final Pattern ATRIBUTO =
            Pattern.compile("(?<![a-zA-Z0-9-])([a-zA-Z0-9-]{1,40})=\"([^\"]*)\"");
    private static final Pattern ARQUIVO =
            Pattern.compile("/(movie|series)/|\\.(mp4|mkv|avi|mov)(\\?|$)");

    /** Devolve o endereco do guia, se a lista informar. */
    static String m3u(BufferedReader in, List<Canal.Categoria> cats, List<Canal> canais)
            throws IOException {
        String l, guia = null, grupo = null;
        Canal n = null;
        boolean valida = false;
        Map<String, String> ids = new HashMap<>();
        Map<String, Integer> repetidos = new HashMap<>();
        while ((l = in.readLine()) != null) {
            l = l.trim();
            if (l.startsWith("\uFEFF")) l = l.substring(1);
            if (l.isEmpty()) continue;
            if (l.startsWith("#EXTM3U")) {
                valida = true;
                Matcher m = ATRIBUTO.matcher(l);
                while (m.find())
                    if (m.group(1).equals("url-tvg") || m.group(1).equals("x-tvg-url"))
                        guia = m.group(2).split(",")[0].trim();
            } else if (l.startsWith("#EXTINF")) {
                valida = true;
                n = new Canal();
                grupo = null;
                Matcher m = ATRIBUTO.matcher(l);
                int fim = 0;
                while (m.find()) {
                    fim = m.end();
                    switch (m.group(1).toLowerCase(Locale.ROOT)) {
                        case "tvg-id":
                            n.epg = m.group(2);
                            break;
                        case "tvg-logo":
                            n.icone = m.group(2);
                            break;
                        case "group-title":
                            grupo = m.group(2).trim();
                            break;
                    }
                }
                int v = l.indexOf(',', fim);
                n.nome = v < 0 ? "Sem nome" : l.substring(v + 1).trim();
            } else if (l.startsWith("#EXTGRP:")) {
                if (grupo == null) grupo = l.substring(8).trim();
            } else if (l.startsWith("#")) {
                continue;
            } else if (n != null) {
                if (!valida) break;
                if (l.regionMatches(true, 0, "http://", 0, 7)
                        || l.regionMatches(true, 0, "https://", 0, 8))
                    if (!ARQUIVO.matcher(l).find()) {
                        String g = grupo == null || grupo.isEmpty() ? "Outros" : grupo;
                        String id = ids.get(g);
                        if (id == null) {
                            Canal.Categoria k = new Canal.Categoria();
                            k.id = "g:" + g;
                            k.nome = g;
                            cats.add(k);
                            ids.put(g, id = k.id);
                        }
                        // o identificador vem do nome, para o favorito sobreviver a troca de link
                        String chave = "m:" + g + "|" + n.nome;
                        int vez = repetidos.merge(chave, 1, Integer::sum);
                        n.id = vez == 1 ? chave : chave + "#" + vez;
                        n.categoria = id;
                        n.url = l;
                        n.num = canais.size() + 1;
                        canais.add(n);
                    }
                n = null;
            }
        }
        if (!valida) throw new Rede.Falha("O link não é de uma lista M3U.");
        return guia;
    }

    public static void atualizarGuia(Context ctx, Conta c) throws IOException {
        Cofre f = new Cofre(ctx);
        String url = c.ehM3u() ? f.p.getString("guia", null) : c.guia();
        if (url == null || url.isEmpty()) return;
        try (InputStream in = Rede.abrir(url, c.semCripto || c.ehM3u())) {
            in.mark(2);
            int a = in.read(), b = in.read();
            in.reset();
            guia(
                    Banco.de(ctx),
                    a == 0x1f && b == 0x8b ? new java.util.zip.GZIPInputStream(in) : in,
                    System.currentTimeMillis(),
                    zona(f.p.getString("fuso", null)));
            conferirFuso(Banco.de(ctx), c, f);
        } catch (Rede.Falha e) {
            throw e;
        } catch (Exception e) {
            throw new Rede.Falha("Não consegui ler o guia de programação.");
        }
        f.p.edit().putLong("guia_em", System.currentTimeMillis()).apply();
    }

    static java.time.ZoneId zona(String s) {
        try {
            return java.time.ZoneId.of(s);
        } catch (RuntimeException e) {
            return java.time.ZoneOffset.UTC;
        }
    }

    /**
     * Compara alguns canais com o horario absoluto do servidor e corrige o guia inteiro se a
     * diferenca for clara.
     */
    static void conferirFuso(Banco b, Conta c, Cofre f) {
        long agora = System.currentTimeMillis();
        Fuso.Resultado r = new Fuso.Resultado();
        if (!c.ehM3u()) {
            List<Long> v = new ArrayList<>();
            for (Map.Entry<String, String> e : b.amostra(8, agora).entrySet()) {
                try {
                    v.add(Fuso.canal(b.itens(e.getValue()), curto(c, e.getKey())));
                } catch (IOException
                        | RuntimeException
                                x) { // um canal sem resposta nao impede a conferencia dos outros
                }
            }
            r = Fuso.decidir(v);
            if (r.correcao != 0) b.deslocarGuia(r.correcao);
        }
        b.limparGuiaVelho(agora);
        f.p.edit()
                .putLong("guia_auto", r.correcao)
                .putInt("guia_conferidos", r.conferidos)
                .putInt("guia_concordam", r.concordam)
                .putBoolean("guia_ok", r.confiavel)
                .apply();
    }

    static List<Fuso.Item> curto(Conta c, String id) throws IOException {
        List<Fuso.Item> l = new ArrayList<>();
        try (JsonReader r = json(c, "get_short_epg&limit=6&stream_id=" + id)) {
            r.beginObject();
            while (r.hasNext()) {
                if (!r.nextName().equals("epg_listings") || r.peek() != JsonToken.BEGIN_ARRAY) {
                    r.skipValue();
                    continue;
                }
                r.beginArray();
                while (r.hasNext()) {
                    String t = "";
                    long i = 0;
                    r.beginObject();
                    while (r.hasNext())
                        switch (r.nextName()) {
                            case "title":
                                t =
                                        new String(
                                                        android.util.Base64.decode(texto(r), 0),
                                                        StandardCharsets.UTF_8)
                                                .trim();
                                break;
                            case "start_timestamp":
                                i = Long.parseLong(texto(r)) * 1000;
                                break;
                            default:
                                r.skipValue();
                        }
                    r.endObject();
                    if (i > 0) l.add(new Fuso.Item(t, i));
                }
                r.endArray();
            }
            r.endObject();
        }
        return l;
    }

    static int guia(Banco banco, InputStream in, long agora, java.time.ZoneId zona)
            throws Exception {
        Set<String> uteis = banco.idsDoGuia();
        int n = 0;
        XmlPullParser x = Xml.newPullParser();
        x.setInput(in, null);
        try (Banco.GravadorGuia g = banco.new GravadorGuia()) {
            for (int t = x.getEventType(); t != XmlPullParser.END_DOCUMENT; t = x.next()) {
                if (t != XmlPullParser.START_TAG || !x.getName().equals("programme")) continue;
                String canal = x.getAttributeValue(null, "channel");
                long i = hora(x.getAttributeValue(null, "start"), zona),
                        z = hora(x.getAttributeValue(null, "stop"), zona);
                if (!uteis.contains(canal)
                        || i == 0
                        || z <= i
                        || z < agora - Fuso.MAXIMO
                        || i > agora + 48 * 3600000L + Fuso.MAXIMO) continue;
                String titulo = "", desc = "";
                while ((t = x.next()) != XmlPullParser.END_DOCUMENT
                        && !(t == XmlPullParser.END_TAG && x.getName().equals("programme")))
                    if (t == XmlPullParser.START_TAG) {
                        if (x.getName().equals("title")) titulo = conteudo(x);
                        else if (x.getName().equals("desc")) desc = conteudo(x);
                    }
                if (desc.length() > 400) desc = desc.substring(0, 400) + "…";
                g.por(canal, i, z, titulo, desc);
                n++;
            }
            g.confirmar();
        }
        return n;
    }

    static String conteudo(XmlPullParser x) throws Exception {
        return x.next() == XmlPullParser.TEXT ? x.getText().trim() : "";
    }

    /** "20261223130001 -0300". Sem fuso no texto, vale o fuso do servidor. */
    static long hora(String s, java.time.ZoneId zona) {
        try {
            s = s.trim();
            String n = s.split("\\D", 2)[0]; // so os algarismos: a hora pode vir sem os segundos
            int[] v = new int[6];
            int[] p = {0, 4, 6, 8, 10, 12, 14};
            for (int i = 0; i < 6; i++)
                v[i] = n.length() >= p[i + 1] ? Integer.parseInt(n.substring(p[i], p[i + 1])) : 0;
            java.time.LocalDateTime d =
                    java.time.LocalDateTime.of(v[0], v[1], v[2], v[3], v[4], v[5]);
            long t = d.toEpochSecond(java.time.ZoneOffset.UTC);
            Matcher m = Pattern.compile("([+-])(\\d\\d):?(\\d\\d)$").matcher(s);
            if (m.find())
                t -=
                        (m.group(1).equals("-") ? -1 : 1)
                                * (Integer.parseInt(m.group(2)) * 3600L
                                        + Integer.parseInt(m.group(3)) * 60L);
            else if (!s.endsWith("Z") && !s.endsWith("UTC") && !s.endsWith("GMT"))
                t = d.atZone(zona).toEpochSecond();
            return t * 1000;
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
