package ch.tito.titoflix.dados;

import android.net.Uri;

import ch.tito.titoflix.regra.Titulo;

/**
 * Xtream (servidor + usuario + senha) ou M3U (link). Nunca aparece em log nem em mensagem de erro.
 */
public final class Conta {
    public String servidor = "", usuario = "", senha = "", m3u = "";
    public boolean semCripto; // o usuario aceitou http

    public boolean ehM3u() {
        return !m3u.isEmpty();
    }

    /** Lanca IllegalArgumentException com texto para a tela. */
    public static Conta criar(String endereco, String usuario, String senha) {
        Conta c = new Conta();
        String e = endereco.trim();
        if (e.isEmpty()) throw new IllegalArgumentException("Digite o endereço do servidor.");
        if (!e.contains("://")) e = "https://" + e;
        Uri u = Uri.parse(e);
        String esquema = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
        if (u.getHost() == null || !(esquema.equals("https") || esquema.equals("http")))
            throw new IllegalArgumentException("Endereço inválido.");
        String base = esquema + "://" + u.getEncodedAuthority();
        String qu = null, qs = null;
        try {
            qu = u.getQueryParameter("username");
            qs = u.getQueryParameter("password");
        } catch (RuntimeException x) { // nao e um link com login: segue como endereco comum
        }
        if (qu != null && qs != null && e.contains("get.php")) {
            c.servidor = base;
            c.usuario = qu;
            c.senha = qs;
        } else if (usuario.trim().isEmpty()) c.m3u = e;
        else {
            if (senha.isEmpty()) throw new IllegalArgumentException("Digite a senha.");
            String path =
                    u.getEncodedPath() == null
                            ? ""
                            : u.getEncodedPath()
                                    .replaceAll("/(player_api\\.php|get\\.php|c)?/?$", "");
            c.servidor = base + path;
            c.usuario = usuario.trim();
            c.senha = senha;
        }
        return c;
    }

    public boolean usaHttp() {
        return (ehM3u() ? m3u : servidor).startsWith("http://");
    }

    public String api(String acao) {
        return servidor
                + "/player_api.php?username="
                + Uri.encode(usuario)
                + "&password="
                + Uri.encode(senha)
                + (acao == null ? "" : "&action=" + acao);
    }

    public String guia() {
        return servidor
                + "/xmltv.php?username="
                + Uri.encode(usuario)
                + "&password="
                + Uri.encode(senha);
    }

    public String video(int tipo, long id, String ext) {
        return servidor
                + (tipo == Titulo.FILME ? "/movie/" : "/series/")
                + Uri.encode(usuario)
                + "/"
                + Uri.encode(senha)
                + "/"
                + id
                + "."
                + (ext == null || !ext.matches("[a-zA-Z0-9]{1,5}") ? "mp4" : ext);
    }

    public String aoVivo(String id, boolean hls) {
        return servidor
                + "/live/"
                + Uri.encode(usuario)
                + "/"
                + Uri.encode(senha)
                + "/"
                + id
                + (hls ? ".m3u8" : ".ts");
    }

    public void salvar(Cofre f) throws Exception {
        f.guardar("conta", String.join("\n", servidor, usuario, senha, m3u, semCripto ? "1" : "0"));
    }

    public static Conta carregar(Cofre f) {
        String s = f.abrir("conta");
        if (s == null) return null;
        String[] v = s.split("\n", -1);
        if (v.length < 5) return null;
        Conta c = new Conta();
        c.servidor = v[0];
        c.usuario = v[1];
        c.senha = v[2];
        c.m3u = v[3];
        c.semCripto = v[4].equals("1");
        return c;
    }
}
