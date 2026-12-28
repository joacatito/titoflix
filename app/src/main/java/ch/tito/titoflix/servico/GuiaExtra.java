package ch.tito.titoflix.servico;

import android.content.Context;
import android.util.Xml;

import ch.tito.titoflix.dados.Banco;
import ch.tito.titoflix.dados.Cofre;
import ch.tito.titoflix.regra.Canal;
import ch.tito.titoflix.regra.Nome;

import org.xmlpull.v1.XmlPullParser;

import java.io.*;
import java.util.*;

/**
 * Preenche so os canais que o provedor deixa sem guia, casando pelo nome. Nada do seu login ou da
 * sua lista sai da TV.
 */
public final class GuiaExtra {
    static final String REPO =
            "https://raw.githubusercontent.com/limaalef/BrazilTVEPG/refs/heads/main/";
    static final String[] FONTES = {"claro.xml", "vivoplay.xml"};

    public static void atualizar(Context ctx) throws IOException {
        Banco b = Banco.de(ctx);
        long agora = System.currentTimeMillis();
        Map<String, List<String>> faltam = b.semGuia(agora);
        Map<String, String> achados = new HashMap<>();
        List<Canal.ItemGuia> ps = new ArrayList<>();
        int falhas = 0;
        for (String f : FONTES) {
            if (faltam.isEmpty()) break;
            try (InputStream in = Rede.abrir(REPO + f, false)) {
                List<Canal.ItemGuia> l = new ArrayList<>();
                Map<String, String> usados = ler(in, f, faltam.keySet(), agora, l);
                ps.addAll(l);
                for (Map.Entry<String, String> e : usados.entrySet())
                    for (String id : faltam.remove(e.getKey())) achados.put(id, e.getValue());
            } catch (Exception e) {
                falhas++;
            }
        }
        if (falhas == FONTES.length)
            throw new Rede.Falha("O guia extra não respondeu. Mantive o anterior.");
        b.guardarExtra(achados, ps);
        if (falhas == 0)
            new Cofre(ctx)
                    .p
                    .edit()
                    .putLong("extra_em", agora)
                    .apply(); // com falha parcial, tenta de novo na proxima
    }

    /** Devolve nome normalizado -> epg, so para canais com programacao daqui para a frente. */
    static Map<String, String> ler(
            InputStream in,
            String fonte,
            Set<String> querem,
            long agora,
            List<Canal.ItemGuia> saida)
            throws Exception {
        Map<String, String> chaves = new HashMap<>(), usados = new HashMap<>();
        Set<String> tomadas = new HashSet<>(), repetidos = new HashSet<>();
        XmlPullParser x = Xml.newPullParser();
        x.setInput(in, null);
        for (int t = x.getEventType(); t != XmlPullParser.END_DOCUMENT; t = x.next()) {
            if (t != XmlPullParser.START_TAG) continue;
            if (x.getName().equals("channel")) {
                String id = x.getAttributeValue(null, "id"), nome = null;
                while ((t = x.next()) != XmlPullParser.END_DOCUMENT
                        && !(t == XmlPullParser.END_TAG && x.getName().equals("channel")))
                    if (t == XmlPullParser.START_TAG
                            && nome == null
                            && x.getName().equals("display-name")) nome = Listas.conteudo(x);
                String k = Nome.chave(nome == null || nome.isEmpty() ? String.valueOf(id) : nome);
                if (id != null && querem.contains(k) && tomadas.add(k)) chaves.put(id, k);
            } else if (x.getName().equals("programme")) {
                String c = x.getAttributeValue(null, "channel"), k = chaves.get(c);
                if (k == null) continue;
                Canal.ItemGuia p = new Canal.ItemGuia();
                p.inicio =
                        Listas.hora(x.getAttributeValue(null, "start"), java.time.ZoneOffset.UTC);
                p.fim = Listas.hora(x.getAttributeValue(null, "stop"), java.time.ZoneOffset.UTC);
                if (p.inicio == 0
                        || p.fim <= Math.max(p.inicio, agora - 3600000L)
                        || p.inicio > agora + 72 * 3600000L
                        || p.fim - p.inicio > 86400000L
                        || !repetidos.add(c + "|" + p.inicio)) continue;
                String titulo = "", sub = "", desc = "";
                while ((t = x.next()) != XmlPullParser.END_DOCUMENT
                        && !(t == XmlPullParser.END_TAG && x.getName().equals("programme")))
                    if (t == XmlPullParser.START_TAG)
                        switch (x.getName()) {
                            case "title":
                                titulo = Listas.conteudo(x);
                                break;
                            case "sub-title":
                                sub = Listas.conteudo(x);
                                break;
                            case "desc":
                                desc = Listas.conteudo(x);
                                break;
                        }
                p.epg = "extra:" + fonte + ":" + c;
                p.titulo =
                        sub.isEmpty()
                                        || titulo.toLowerCase(Locale.ROOT)
                                                .contains(sub.toLowerCase(Locale.ROOT))
                                ? titulo
                                : titulo + ": " + sub;
                p.desc = desc.length() > 400 ? desc.substring(0, 400) + "…" : desc;
                saida.add(p);
                if (p.fim > agora) usados.put(k, p.epg);
            }
        }
        saida.removeIf(p -> !usados.containsValue(p.epg));
        return usados;
    }
}
