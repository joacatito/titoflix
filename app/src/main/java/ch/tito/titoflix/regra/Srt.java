package ch.tito.titoflix.regra;

import java.util.*;
import java.util.regex.*;

/** Legenda SRT em memoria. O atraso muda na hora, sem recarregar o video. */
public final class Srt {
    private static final Pattern TEMPO =
            Pattern.compile(
                    "(?:(\\d{1,3}):)?(\\d{1,2}):(\\d{1,2})[,.](\\d{1,3})\\s*-->\\s*(?:(\\d{1,3}):)?(\\d{1,2}):(\\d{1,2})[,.](\\d{1,3})");
    final long[] ini, fim;
    final String[] texto;

    private Srt(int n) {
        ini = new long[n];
        fim = new long[n];
        texto = new String[n];
    }

    public static Srt ler(String s) {
        List<Object[]> l = new ArrayList<>();
        String[] v = s.replace("\uFEFF", "").replace("\r", "").split("\n", -1);
        for (int i = 0; i < v.length; i++) {
            Matcher m = TEMPO.matcher(v[i]);
            if (!m.find()) continue;
            StringBuilder t = new StringBuilder();
            int j = i + 1;
            for (; j < v.length && !v[j].trim().isEmpty() && !TEMPO.matcher(v[j]).find(); j++)
                t.append(t.length() > 0 ? "\n" : "").append(v[j].trim());
            boolean colado = j < v.length && !v[j].trim().isEmpty();
            String x = t.toString();
            if (colado) x = x.replaceFirst("\n\\d+$", ""); // sem linha vazia entre blocos
            x =
                    x.replaceAll("(?i)</?(b|i|u|font|c)[^<>]{0,200}>|\\{\\\\[^{}]{0,200}\\}", "")
                            .trim();
            long a = ms(m, 1), b = ms(m, 5);
            if (!x.isEmpty() && b > a) l.add(new Object[] {a, b, x});
            i = j - 1;
        }
        l.sort((a, b) -> Long.compare((Long) a[0], (Long) b[0]));
        Srt r = new Srt(l.size());
        for (int i = 0; i < l.size(); i++) {
            r.ini[i] = (Long) l.get(i)[0];
            r.fim[i] = (Long) l.get(i)[1];
            r.texto[i] = (String) l.get(i)[2];
        }
        return r;
    }

    private static long ms(Matcher m, int g) {
        String f = m.group(g + 3);
        while (f.length() < 3) f += "0";
        return ((m.group(g) == null ? 0 : Long.parseLong(m.group(g))) * 3600
                                + Long.parseLong(m.group(g + 1)) * 60
                                + Long.parseLong(m.group(g + 2)))
                        * 1000
                + Long.parseLong(f);
    }

    /** Texto no instante t, ou "" . Junta falas sobrepostas. */
    public String em(long t) {
        int i = Arrays.binarySearch(ini, t);
        if (i < 0) i = -i - 2;
        else while (i + 1 < ini.length && ini[i + 1] == t) i++;
        String r = "";
        for (int k = Math.max(0, i - 3); k <= i; k++)
            if (fim[k] > t) r += (r.isEmpty() ? "" : "\n") + texto[k];
        return r;
    }

    public int falas() {
        return ini.length;
    }
}
