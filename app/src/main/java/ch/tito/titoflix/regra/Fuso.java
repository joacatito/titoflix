package ch.tito.titoflix.regra;

import java.util.*;

/**
 * Confere o horario do guia completo (XMLTV) contra os horarios absolutos que o proprio servidor
 * informa por canal.
 */
public final class Fuso {
    public static final long QUARTO = 15 * 60000L, MAXIMO = 14 * 3600000L;

    public static final class Item {
        final String titulo;
        final long inicio;

        public Item(String t, long i) {
            titulo = t;
            inicio = i;
        }
    }

    public static final class Resultado {
        public long correcao;
        public int conferidos, concordam;
        public boolean confiavel;
    }

    /** Diferenca que alinha um canal, ou null se nao der para ter certeza. */
    public static Long canal(List<Item> guia, List<Item> certo) {
        Map<Long, Integer> votos = new HashMap<>();
        int titulos = 0;
        for (Item c : certo) {
            Set<Long> vistas = new HashSet<>();
            for (Item g : guia)
                if (!c.titulo.isEmpty() && c.titulo.equalsIgnoreCase(g.titulo)) {
                    long d = Math.round((c.inicio - g.inicio) / (double) QUARTO) * QUARTO;
                    if (Math.abs(d) <= MAXIMO) vistas.add(d);
                }
            if (!vistas.isEmpty()) titulos++;
            for (Long d : vistas) votos.merge(d, 1, Integer::sum);
        }
        if (titulos < 2) return null;
        int max = Collections.max(votos.values());
        if (max < 2) return null;
        if (votos.getOrDefault(0L, 0) == max) return 0L; // na duvida, nao mexe
        Long r = null;
        for (Map.Entry<Long, Integer> e : votos.entrySet())
            if (e.getValue() == max) {
                if (r != null) return null;
                r = e.getKey();
            }
        return r;
    }

    /** So corrige se pelo menos 3 canais foram conferidos e 70% apontam a mesma diferenca. */
    public static Resultado decidir(List<Long> canais) {
        Resultado r = new Resultado();
        Map<Long, Integer> v = new HashMap<>();
        for (Long d : canais)
            if (d != null) {
                r.conferidos++;
                v.merge(d, 1, Integer::sum);
            }
        for (Map.Entry<Long, Integer> e : v.entrySet())
            if (e.getValue() > r.concordam) {
                r.concordam = e.getValue();
                r.correcao = e.getKey();
            }
        r.confiavel = r.conferidos >= 3 && r.concordam * 10 >= r.conferidos * 7;
        if (!r.confiavel) r.correcao = 0;
        return r;
    }

    public static String horas(long ms) {
        if (ms == 0) return "0h";
        long m = Math.abs(ms) / 60000;
        return (ms > 0 ? "+" : "−")
                + m / 60
                + "h"
                + (m % 60 == 0 ? "" : String.format(Locale.ROOT, "%02d", m % 60));
    }
}
