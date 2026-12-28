package ch.tito.titoflix.dados;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/**
 * Servidor HTTP minimo, so em 127.0.0.1. Atende varios pedidos ao mesmo tempo, como os de video.
 */
public final class Servidor {
    public static final class Pedido {
        public String metodo, caminho, corpo = "";
        public final Map<String, String> cabecalhos = new HashMap<>();
    }

    public static final class Resposta {
        final int codigo;
        final byte[] corpo;

        public Resposta(int codigo, byte[] corpo) {
            this.codigo = codigo;
            this.corpo = corpo;
        }

        public Resposta(int codigo, String corpo) {
            this(codigo, corpo.getBytes(StandardCharsets.UTF_8));
        }
    }

    public interface Tratador {
        Resposta tratar(Pedido p) throws Exception;
    }

    private final ServerSocket s;
    private final ExecutorService fila = Executors.newCachedThreadPool();
    public final List<Pedido> pedidos = new CopyOnWriteArrayList<>();

    public Servidor(Tratador t) throws IOException {
        s = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        fila.execute(() -> {
            while (!s.isClosed())
                try {
                    Socket c = s.accept();
                    fila.execute(() -> atender(c, t));
                } catch (IOException e) {
                    return;
                }
        });
    }

    private void atender(Socket c, Tratador t) {
        try (Socket x = c) {
            InputStream in = new BufferedInputStream(x.getInputStream());
            String l = linha(in);
            if (l.isEmpty()) return;
            Pedido p = new Pedido();
            p.metodo = l.split(" ")[0];
            p.caminho = l.split(" ")[1];
            while (!(l = linha(in)).isEmpty()) {
                int i = l.indexOf(':');
                p.cabecalhos.put(
                        l.substring(0, i).toLowerCase(Locale.ROOT), l.substring(i + 1).trim());
            }
            byte[] b = new byte[Integer.parseInt(p.cabecalhos.getOrDefault("content-length", "0"))];
            new DataInputStream(in).readFully(b);
            p.corpo = new String(b, StandardCharsets.UTF_8);
            pedidos.add(p);
            Resposta r = t.tratar(p);
            int de = 0;
            String faixa = p.cabecalhos.get("range"), extra = "";
            if (faixa != null && r.codigo == 200) {
                de = Integer.parseInt(faixa.replaceAll("bytes=(\\d+)-.*", "$1"));
                extra =
                        "Content-Range: bytes "
                                + de
                                + "-"
                                + (r.corpo.length - 1)
                                + "/"
                                + r.corpo.length
                                + "\r\n";
            }
            OutputStream o = x.getOutputStream();
            o.write(
                    ("HTTP/1.1 "
                                    + (extra.isEmpty() ? r.codigo : 206)
                                    + " x\r\nContent-Length: "
                                    + (r.corpo.length - de)
                                    + "\r\nAccept-Ranges: bytes\r\n"
                                    + extra
                                    + "Connection: close\r\n\r\n")
                            .getBytes(StandardCharsets.UTF_8));
            o.write(r.corpo, de, r.corpo.length - de);
            o.flush();
        } catch (Exception e) { // o cliente desistiu do pedido
        }
    }

    private static String linha(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        int c;
        while ((c = in.read()) >= 0 && c != '\n') if (c != '\r') b.append((char) c);
        return b.toString();
    }

    public String base() {
        return "http://127.0.0.1:" + s.getLocalPort();
    }

    /** Quantos pedidos comecam assim. */
    public long quantos(String metodo, String inicio) {
        return pedidos.stream()
                .filter(p -> p.metodo.equals(metodo) && p.caminho.startsWith(inicio))
                .count();
    }

    public void fechar() {
        try {
            s.close();
        } catch (IOException e) { // ja estava fechado
        }
        fila.shutdownNow();
    }
}
