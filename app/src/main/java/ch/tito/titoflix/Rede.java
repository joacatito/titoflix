package ch.tito.titoflix;

import java.io.*;
import java.net.*;

/** HTTP para login, listas e guia. Exige https e certificado valido, inclusive nos redirecionamentos. */
final class Rede {
    static final String AGENTE = "TitoFlix/0.10";
    /** Mensagem segura para a tela: nunca contem o endereco completo. */
    static final class Falha extends IOException { Falha(String m) { super(m); } }

    static InputStream abrir(String url, boolean aceitaHttp) throws IOException {
        try {
            for (int i = 0; i < 6; i++) {
                URL u = new URL(url);
                if (!u.getProtocol().equals("https") && !(aceitaHttp && u.getProtocol().equals("http")))
                    throw new Falha("O servidor tentou usar uma conexão sem criptografia. Bloqueei para proteger sua senha.");
                HttpURLConnection c = (HttpURLConnection) u.openConnection();
                c.setInstanceFollowRedirects(false);
                c.setUseCaches(false); c.setConnectTimeout(15000); c.setReadTimeout(60000);
                c.setRequestProperty("User-Agent", AGENTE);
                int r = c.getResponseCode();
                if (r >= 300 && r < 400 && c.getHeaderField("Location") != null) {
                    url = new URL(u, c.getHeaderField("Location")).toString(); c.disconnect(); continue;
                }
                if (r == 401 || r == 403) { c.disconnect(); throw new Falha("O servidor recusou o acesso (" + r + "). Confira usuário, senha e validade da conta."); }
                if (r != 200) { c.disconnect(); throw new Falha("O servidor respondeu com erro " + r + "."); }
                return new BufferedInputStream(c.getInputStream(), 65536);
            }
            throw new Falha("Redirecionamentos demais.");
        } catch (Falha f) { throw f;
        } catch (javax.net.ssl.SSLException e) { throw new Falha("O certificado de segurança do servidor não é válido. Não enviei sua senha.");
        } catch (UnknownHostException e) { throw new Falha("Servidor não encontrado. Confira o endereço e a internet.");
        } catch (SocketTimeoutException e) { throw new Falha("O servidor demorou demais para responder.");
        } catch (IOException e) { throw new Falha("Falha de conexão com o servidor."); }
    }
}
