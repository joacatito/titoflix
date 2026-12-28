package ch.tito.titoflix.tela;

import android.graphics.*;
import android.util.LruCache;
import android.widget.ImageView;

import ch.tito.titoflix.App;
import ch.tito.titoflix.servico.Rede;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Logos pequenos, com pouca memoria. Tenta https primeiro e so usa http se o servidor da imagem nao
 * tiver.
 */
final class Imagens {
    private static final LruCache<String, Bitmap> memoria =
            new LruCache<String, Bitmap>(12 << 20) {
                @Override
                protected int sizeOf(String k, Bitmap b) {
                    return b.getByteCount();
                }
            };
    private static final Set<String> falhas = ConcurrentHashMap.newKeySet(),
            soHttp = ConcurrentHashMap.newKeySet();

    /**
     * As capas pedidas por ultimo vem primeiro: ao rolar rapido, as que ja passaram sao
     * descartadas.
     */
    private static final class Pilha extends LinkedBlockingDeque<Runnable> {
        @Override
        public synchronized boolean offer(Runnable r) {
            while (size() >= 30) pollLast();
            return offerFirst(r);
        }
    }

    private static final ThreadPoolExecutor fila =
            new ThreadPoolExecutor(3, 3, 20, TimeUnit.SECONDS, new Pilha());

    /** O TMDB entrega a mesma capa pronta em tamanho pequeno: 10 KB em vez de 100. */
    static String leve(String url) {
        return url == null
                ? null
                : url.replaceFirst(
                        "^https?://image\\.tmdb\\.org/t/p/[^/]+/",
                        "https://image.tmdb.org/t/p/w185/");
    }

    static void por(final ImageView v, final String url, final int px) {
        v.setTag(url);
        Bitmap b = url == null ? null : memoria.get(url);
        v.setImageBitmap(b);
        if (b != null || url == null || !url.startsWith("http") || falhas.contains(url)) return;
        fila.execute(() -> {
            if (!url.equals(v.getTag())) return;
            Bitmap n = null;
            try {
                n = baixar(url, px);
            } catch (IOException | RuntimeException e) { // sem imagem: entra em falhas logo abaixo
            }
            if (n == null) {
                if (falhas.size() > 300) falhas.clear();
                falhas.add(url);
                return;
            }
            memoria.put(url, n);
            final Bitmap f = n;
            App.tela.post(() -> {
                if (url.equals(v.getTag())) v.setImageBitmap(f);
            });
        });
    }

    private static Bitmap baixar(String url, int px) throws IOException {
        URL u = new URL(url);
        if (u.getProtocol().equals("http") && !soHttp.contains(u.getHost())) {
            try {
                return ler(
                        new URL(
                                "https",
                                u.getHost(),
                                u.getPort() == 80 ? -1 : u.getPort(),
                                u.getFile()),
                        px);
            } catch (IOException e) {
                soHttp.add(u.getHost());
            }
        }
        return ler(u, px);
    }

    private static Bitmap ler(URL u, int px) throws IOException {
        byte[] d = Rede.imagem(u);
        BitmapFactory.Options q = new BitmapFactory.Options();
        q.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(d, 0, d.length, q);
        q.inSampleSize = 1;
        while (Math.max(q.outWidth, q.outHeight) / (q.inSampleSize * 2) >= px) q.inSampleSize *= 2;
        q.inJustDecodeBounds = false;
        if (!"image/png".equals(q.outMimeType)) q.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeByteArray(d, 0, d.length, q);
    }
}
