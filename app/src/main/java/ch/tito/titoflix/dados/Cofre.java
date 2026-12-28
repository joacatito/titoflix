package ch.tito.titoflix.dados;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.*;
import javax.crypto.spec.*;

/** Login cifrado com chave do chip/Keystore da TV, PIN em hash e preferencias simples. */
public final class Cofre {
    static SecretKey chaveTeste;
    public final SharedPreferences p;

    public Cofre(Context c) {
        p = c.getSharedPreferences("cofre", Context.MODE_PRIVATE);
    }

    private static SecretKey chave() throws Exception {
        if (chaveTeste != null) return chaveTeste;
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        SecretKey k = (SecretKey) ks.getKey("titoflix", null);
        if (k != null) return k;
        KeyGenerator g =
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(
                new KeyGenParameterSpec.Builder(
                                "titoflix",
                                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build());
        return g.generateKey();
    }

    public void guardar(String nome, String valor) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, chave());
        byte[] d = c.doFinal(valor.getBytes(StandardCharsets.UTF_8));
        p.edit()
                .putString(
                        nome,
                        Base64.encodeToString(c.getIV(), 2) + ":" + Base64.encodeToString(d, 2))
                .apply();
    }

    public String abrir(String nome) {
        String v = p.getString(nome, null);
        if (v == null) return null;
        try {
            String[] s = v.split(":");
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, chave(), new GCMParameterSpec(128, Base64.decode(s[0], 2)));
            return new String(c.doFinal(Base64.decode(s[1], 2)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    // ---- PIN ----
    public boolean temPin() {
        return p.contains("pin");
    }

    private static byte[] hash(String pin, byte[] sal) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                    .generateSecret(new PBEKeySpec(pin.toCharArray(), sal, 20000, 160))
                    .getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public void definirPin(String pin) {
        byte[] sal = new byte[16];
        new SecureRandom().nextBytes(sal);
        p.edit()
                .putString("sal", Base64.encodeToString(sal, 2))
                .putString("pin", Base64.encodeToString(hash(pin, sal), 2))
                .putInt("erros", 0)
                .apply();
    }

    /** Segundos de espera depois de 5 erros; 0 = pode tentar. */
    public long espera(long agora) {
        if (p.getInt("erros", 0) < 5) return 0;
        long passou = agora - p.getLong("erro_em", 0);
        return passou < 0 ? 300 : Math.max(0, 300 - passou / 1000);
    }

    public boolean conferirPin(String pin, long agora) {
        if (pin == null || !pin.matches("\\d{4}") || espera(agora) > 0) return false;
        if (p.getInt("erros", 0) >= 5) p.edit().putInt("erros", 0).apply();
        boolean ok =
                Arrays.equals(
                        hash(pin, Base64.decode(p.getString("sal", ""), 2)),
                        Base64.decode(p.getString("pin", ""), 2));
        if (ok) p.edit().putInt("erros", 0).apply();
        else p.edit().putInt("erros", p.getInt("erros", 0) + 1).putLong("erro_em", agora).apply();
        return ok;
    }
}
