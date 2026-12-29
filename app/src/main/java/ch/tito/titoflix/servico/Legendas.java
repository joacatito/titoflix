package ch.tito.titoflix.servico;

import ch.tito.titoflix.dados.Cofre;
import ch.tito.titoflix.regra.Titulo;

import org.json.*;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;

/**
 * Legendas do OpenSubtitles.com, direto da TV. A chave fica cifrada no Cofre e so vai para
 * api.opensubtitles.com.
 */
public final class Legendas {
    static final String API = "https://api.opensubtitles.com/api/v1", AGENTE = "TitoFlix v0.14";
    private static final String[][] IDIOMAS = {
        {"pt-br", "Português (Brasil)"}, {"pt-pt", "Português (Portugal)"}, {"en", "Inglês"}
    };

    public static final class Recusada extends Rede.Falha {
        Recusada() {
            super("O OpenSubtitles recusou a chave. Confira em Configurações > Chave de legendas.");
        }
    }

    public static final class Leg {
        public long id;
        public String rotulo;
        int idioma, usos;
        boolean auto;
    }

    public static String chave(Cofre f) {
        return f.abrir("legendas");
    }

    private static String pedir(String chave, String caminho, String corpo) throws IOException {
        try {
            URL u = new URL(API + caminho);
            final String casa = u.getHost();
            for (int i = 0; i < 4; i++) {
                if (!u.getProtocol().equals(new URL(API).getProtocol())
                        || !u.getHost().equals(casa))
                    throw new Rede.Falha(
                            "O OpenSubtitles respondeu de um jeito inesperado."); // a chave nao
                // segue para
                // outro servidor
                HttpURLConnection c = (HttpURLConnection) u.openConnection();
                c.setInstanceFollowRedirects(false);
                c.setUseCaches(false);
                c.setConnectTimeout(10000);
                c.setReadTimeout(25000);
                c.setRequestProperty("Api-Key", chave);
                c.setRequestProperty("User-Agent", AGENTE);
                c.setRequestProperty("Accept", "application/json");
                try {
                    if (corpo != null) {
                        c.setDoOutput(true);
                        c.setRequestProperty("Content-Type", "application/json");
                        try (OutputStream s = c.getOutputStream()) {
                            s.write(corpo.getBytes(StandardCharsets.UTF_8));
                        }
                    }
                    int r = c.getResponseCode();
                    String para = c.getHeaderField("Location");
                    if (r >= 300 && r < 400 && para != null) {
                        u = new URL(u, para);
                        continue;
                    }
                    if (r == 200)
                        return new String(
                                Rede.ler(c.getInputStream(), 8 << 20), StandardCharsets.UTF_8);
                    if (r == 401 || r == 403) throw new Recusada();
                    throw new Rede.Falha(
                            r == 406
                                    ? "A cota de legendas de hoje acabou. Ela volta em até 24"
                                            + " horas."
                                    : r == 429
                                            ? "Pedidos demais. Tente de novo em instantes."
                                            : "O OpenSubtitles respondeu com erro " + r + ".");
                } finally {
                    c.disconnect();
                }
            }
            throw new Rede.Falha("Redirecionamentos demais.");
        } catch (Rede.Falha e) {
            throw e;
        } catch (IOException e) {
            throw new Rede.Falha("Sem resposta do OpenSubtitles. Confira a internet.");
        }
    }

    public static void testar(String chave) throws IOException {
        pedir(chave, "/subtitles?languages=pt-br&tmdb_id=27205&type=movie", null);
    }

    static String limpar(String t) {
        return t.replaceAll(
                        "\\[[^\\]]*\\]|\\((19|20)\\d\\d\\)|(?iu)\\b(dublado|legendado|dual|4k|uhd|fhd|hd|cam)\\b",
                        " ")
                .replaceAll("\\s+", " ")
                .replaceAll("^[\\s|-]+|[\\s|-]+$", "");
    }

    static String ano(String ano, String titulo) {
        if (ano != null && ano.matches("(19|20)\\d\\d.*")) return ano.substring(0, 4);
        Matcher m = Pattern.compile("\\(((?:19|20)\\d\\d)\\)").matcher(titulo);
        return m.find() ? m.group(1) : null;
    }

    public static List<Leg> procurar(
            String chave, int tipo, String titulo, String ano, int t, int e, long tmdb)
            throws IOException {
        List<Leg> l = tmdb > 0 ? buscar(chave, tipo, titulo, ano, t, e, tmdb) : new ArrayList<>();
        return l.isEmpty()
                ? buscar(chave, tipo, titulo, ano, t, e, 0)
                : l; // o codigo que o provedor manda pode estar errado
    }

    private static List<Leg> buscar(
            String chave, int tipo, String titulo, String ano, int t, int e, long tmdb)
            throws IOException {
        TreeMap<String, String> a = new TreeMap<>();
        a.put("languages", "en,pt-br,pt-pt");
        String nome = limpar(titulo).toLowerCase(Locale.ROOT);
        ano = ano(ano, titulo);
        if (tmdb <= 0 && nome.isEmpty()) return new ArrayList<>();
        if (Titulo.ehSerie(tipo)) {
            a.put("type", "episode");
            a.put("season_number", "" + t);
            a.put("episode_number", "" + e);
            if (tmdb > 0) a.put("parent_tmdb_id", "" + tmdb);
            else a.put("query", nome);
        } else {
            a.put("type", "movie");
            if (tmdb > 0) a.put("tmdb_id", "" + tmdb);
            else {
                a.put("query", nome);
                if (ano != null) a.put("year", ano);
            }
        }
        StringBuilder q = new StringBuilder();
        for (Map.Entry<String, String> x : a.entrySet())
            q.append(q.length() == 0 ? '?' : '&')
                    .append(x.getKey())
                    .append('=')
                    .append(URLEncoder.encode(x.getValue(), "UTF-8"));
        return interpretar(pedir(chave, "/subtitles" + q, null));
    }

    /** Da resposta do servico para a lista da tela: portugues primeiro, maquina por ultimo. */
    static List<Leg> interpretar(String json) throws IOException {
        List<Leg> l = new ArrayList<>();
        try {
            JSONArray d = new JSONObject(json).optJSONArray("data");
            for (int i = 0; d != null && i < d.length(); i++) {
                JSONObject o = d.getJSONObject(i).optJSONObject("attributes");
                JSONArray f = o == null ? null : o.optJSONArray("files");
                if (f == null || f.length() != 1)
                    continue; // filme dividido em dois arquivos nao serve
                Leg x = new Leg();
                x.id = f.getJSONObject(0).optLong("file_id");
                x.idioma = -1;
                for (int k = 0; k < IDIOMAS.length; k++)
                    if (IDIOMAS[k][0].equalsIgnoreCase(o.optString("language"))) x.idioma = k;
                if (x.id <= 0 || x.idioma < 0) continue;
                x.usos = o.optInt("download_count");
                x.auto = o.optBoolean("ai_translated") || o.optBoolean("machine_translated");
                String n =
                        o.isNull("release") || o.optString("release").isEmpty()
                                ? f.getJSONObject(0).optString("file_name")
                                : o.optString("release");
                if (n.length() > 110) n = n.substring(0, 110);
                x.rotulo =
                        IDIOMAS[x.idioma][1]
                                + (x.auto ? " (tradução automática)" : "")
                                + (x.usos > 0 ? "  ·  " + x.usos + " usos" : "")
                                + "\n"
                                + n;
                l.add(x);
            }
        } catch (JSONException x) {
            throw new Rede.Falha("Não entendi a resposta do OpenSubtitles.");
        }
        l.sort((x, y) ->
                x.idioma != y.idioma
                        ? x.idioma - y.idioma
                        : x.auto != y.auto ? (x.auto ? 1 : -1) : Integer.compare(y.usos, x.usos));
        return l.size() > 40 ? new ArrayList<>(l.subList(0, 40)) : l;
    }

    public static String baixar(String chave, long id) throws IOException {
        String link;
        try {
            link =
                    new JSONObject(
                                    pedir(
                                            chave,
                                            "/download",
                                            "{\"file_id\":" + id + ",\"sub_format\":\"srt\"}"))
                            .optString("link");
        } catch (JSONException e) {
            link = "";
        }
        if (link.isEmpty())
            throw new Rede.Falha("O OpenSubtitles não entregou esse arquivo. Escolha outra.");
        byte[] b;
        try {
            b = baixado(link);
        } catch (IOException e) {
            throw new Rede.Falha(
                    "Não consegui baixar essa legenda. Tente de novo ou escolha outra.");
        }
        return texto(b);
    }

    static String texto(byte[] b) {
        if (b.length > 1 && (b[0] == -1 && b[1] == -2 || b[0] == -2 && b[1] == -1))
            return new String(b, StandardCharsets.UTF_16);
        try {
            String s =
                    StandardCharsets.UTF_8
                            .newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(b))
                            .toString();
            return s.startsWith("\uFEFF") ? s.substring(1) : s;
        } catch (CharacterCodingException e) {
            return new String(b, Charset.forName("windows-1252"));
        }
    }

    private static byte[] baixado(String link) throws IOException {
        try (InputStream in = Rede.abrir(link, false)) {
            return Rede.ler(in, 8 << 20);
        }
    }
}
