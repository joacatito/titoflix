package ch.tito.titoflix.dados;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;

/** Servidor HTTP minimo para os testes. A funcao devolve "codigo|corpo". */
final class Servidor {
    final ServerSocket s;

    Servidor(Function<String, String> f) throws IOException {
        s = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"));
        Thread t =
                new Thread(() -> {
                    while (!s.isClosed())
                        try (Socket c = s.accept()) {
                            BufferedReader r =
                                    new BufferedReader(new InputStreamReader(c.getInputStream()));
                            String l = r.readLine();
                            if (l == null) continue;
                            String x;
                            while ((x = r.readLine()) != null && !x.isEmpty()) {}
                            String v = f.apply(l.split(" ")[1]);
                            byte[] d =
                                    v.substring(v.indexOf('|') + 1)
                                            .getBytes(StandardCharsets.UTF_8);
                            c.getOutputStream()
                                    .write(
                                            ("HTTP/1.1 "
                                                            + v.substring(0, v.indexOf('|'))
                                                            + " x\r\nContent-Length: "
                                                            + d.length
                                                            + "\r\nConnection: close\r\n\r\n")
                                                    .getBytes());
                            c.getOutputStream().write(d);
                            c.getOutputStream().flush();
                        } catch (IOException e) {
                        }
                });
        t.setDaemon(true);
        t.start();
    }

    int porta() {
        return s.getLocalPort();
    }

    void fechar() {
        try {
            s.close();
        } catch (IOException e) {
        }
    }
}
