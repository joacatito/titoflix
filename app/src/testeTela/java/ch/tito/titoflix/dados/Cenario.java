package ch.tito.titoflix.dados;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.robolectric.RuntimeEnvironment;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Banco vazio e um provedor simulado, com 41 canais e guia. Os testes com Android partem daqui. */
public abstract class Cenario {
    Servidor s;
    protected String base;
    protected Context c;
    protected final List<String> pedidos = Collections.synchronizedList(new ArrayList<>());
    protected boolean quebrado;

    @Before
    public void antes() throws Exception {
        byte[] k = new byte[32];
        Cofre.chaveTeste = new javax.crypto.spec.SecretKeySpec(k, "AES");
        c = RuntimeEnvironment.getApplication();
        Banco.esquecer();
        s =
                new Servidor(u -> {
                    pedidos.add(u);
                    String r;
                    int cod = 200;
                    boolean ok = u.contains("username=joao&password=s%26nha");
                    if (u.startsWith("/player_api")) {
                        if (!ok) r = "{\"user_info\":{\"auth\":0}}";
                        else if (u.contains("get_live_categories"))
                            r =
                                    quebrado
                                            ? "<html>erro</html>"
                                            : "[{\"category_id\":\"1\",\"category_name\":\"Abertos\",\"parent_id\":0},{\"category_id\":\"2\",\"category_name\":\"Notícias\"},{\"category_id\":\"3\",\"category_name\":\"Esportes\"},{\"category_id\":\"9\",\"category_name\":\"ADULTOS"
                                                  + " | XXX\"}]";
                        else if (u.contains("get_live_streams")) {
                            StringBuilder b = new StringBuilder("[");
                            String[] n = {
                                "Canal Um HD",
                                "Praça TV",
                                "Notícia 24h",
                                "Rede Azul",
                                "Futebol Já",
                                "Cine Tarde",
                                "Documenta",
                                "Infantil Lua",
                                "Música+",
                                "Canal do Vale"
                            };
                            for (int i = 0; i < 40; i++)
                                b.append(i > 0 ? "," : "")
                                        .append("{\"num\":")
                                        .append(i + 1)
                                        .append(",\"name\":\"")
                                        .append(n[i % 10])
                                        .append(i >= 10 ? " " + (i / 10 + 1) : "")
                                        .append("\",\"stream_id\":")
                                        .append(100 + i)
                                        .append(",\"stream_icon\":null,\"epg_channel_id\":")
                                        .append(i < 20 ? "\"c" + i + "\"" : "null")
                                        .append(",\"category_id\":\"")
                                        .append(i % 3 + 1)
                                        .append("\",\"direct_source\":\"\"}");
                            r =
                                    b
                                            + ",{\"num\":99,\"name\":\"Canal"
                                            + " Proibido\",\"stream_id\":\"999\",\"category_id\":\"9\"}]";
                        } else
                            r =
                                    "{\"user_info\":{\"username\":\"joao\",\"auth\":1,\"status\":\"Active\",\"exp_date\":\""
                                            + (System.currentTimeMillis() / 1000 + 90000)
                                            + "\",\"max_connections\":\"1\"},\"server_info\":{}}";
                    } else if (u.startsWith("/xmltv")) {
                        StringBuilder b = new StringBuilder("<?xml version=\"1.0\"?><tv>");
                        DateTimeFormatter f = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z");
                        ZonedDateTime t =
                                ZonedDateTime.now(ZoneId.of("America/Sao_Paulo"))
                                        .truncatedTo(java.time.temporal.ChronoUnit.HOURS);
                        String[] p = {
                            "Jornal da Noite",
                            "Filme: A Travessia",
                            "Esporte em Debate",
                            "Cozinha de Casa",
                            "Série Mistério &amp; Cia"
                        };
                        for (int i = 0; i < 20; i++)
                            for (int j = -2; j < 8; j++)
                                b.append("<programme channel=\"c")
                                        .append(i)
                                        .append("\" start=\"")
                                        .append(f.format(t.plusHours(j)))
                                        .append("\" stop=\"")
                                        .append(f.format(t.plusHours(j + 1)))
                                        .append("\"><title lang=\"pt\">")
                                        .append(p[Math.floorMod(i + j, 5)])
                                        .append(
                                                "</title><desc>Resumo do programa com os principais"
                                                    + " assuntos do dia, convidados e reportagens"
                                                    + " especiais.</desc></programme>");
                        r =
                                b
                                        + "<programme channel=\"naoexiste\" start=\"20200101000000"
                                        + " +0000\" stop=\"20300101000000"
                                        + " +0000\"><title>x</title></programme></tv>";
                    } else {
                        cod = 403;
                        r = "nao";
                    }
                    return cod + "|" + r;
                });
        base = "http://127.0.0.1:" + s.porta();
    }

    @After
    public void depois() {
        s.fechar();
    }

    protected final Conta conta() {
        Conta k = Conta.criar(base, "joao", "s&nha");
        k.semCripto = true;
        return k;
    }

    /** Desliga o provedor no meio do teste. */
    protected final void desligar() {
        s.fechar();
    }
}
