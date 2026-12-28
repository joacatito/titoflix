package ch.tito.titoflix;

import android.app.Activity;
import android.app.Application;
import android.net.http.HttpResponseCache;
import android.os.*;

import java.io.File;
import java.util.concurrent.*;

@androidx.media3.common.util.UnstableApi
public class App extends Application implements Application.ActivityLifecycleCallbacks {
    public static final Handler tela = new Handler(Looper.getMainLooper());

    /**
     * Filas separadas: banco (ordem garantida), listas e guia, catalogo (demorado) e consultas
     * avulsas.
     */
    public static final ExecutorService banco = Executors.newSingleThreadExecutor(),
            rede = Executors.newSingleThreadExecutor(),
            acervo = Executors.newSingleThreadExecutor(),
            consulta = Executors.newSingleThreadExecutor(),
            local = Executors.newSingleThreadExecutor();

    /** PIN ja digitado. Volta a travar quando o app sai da tela. */
    public static volatile boolean liberado;

    private int visiveis;

    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(this);
        androidx.media3.common.util.Log.setLogLevel(
                androidx.media3.common.util.Log
                        .LOG_LEVEL_OFF); // enderecos de video levam o login: nada no log
        // o cache em disco e so para as capas: video nunca pode passar por ele
        try {
            new java.net.URL("https://localhost/").openConnection().setDefaultUseCaches(false);
        } catch (java.io.IOException e) { // sem isso, no maximo o video usaria o cache
        }
        try {
            HttpResponseCache.install(new File(getCacheDir(), "http"), 40L << 20);
        } catch (java.io.IOException e) { // sem cache as capas so carregam mais devagar
        }
    }

    @Override
    public void onActivityStarted(Activity a) {
        visiveis++;
    }

    @Override
    public void onActivityStopped(Activity a) {
        if (--visiveis == 0) liberado = false;
    }

    @Override
    public void onActivityCreated(Activity a, Bundle b) {}

    @Override
    public void onActivityResumed(Activity a) {}

    @Override
    public void onActivityPaused(Activity a) {}

    @Override
    public void onActivitySaveInstanceState(Activity a, Bundle b) {}

    @Override
    public void onActivityDestroyed(Activity a) {}
}
