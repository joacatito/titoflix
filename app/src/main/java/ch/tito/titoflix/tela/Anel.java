package ch.tito.titoflix.tela;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Foco das capas: anel amarelo por fora, com um vao escuro. Aparece sobre qualquer cor. */
final class Anel extends Drawable {
    final float traco, vao, raio;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    Anel(float d) {
        traco = 3 * d;
        vao = 2 * d;
        raio = 6 * d + vao;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(traco);
        p.setColor(Telas.DESTAQUE);
    }

    @Override
    public boolean getPadding(Rect r) {
        int m = Math.round(traco + vao);
        r.set(m, m, m, m);
        return true;
    }

    @Override
    public void draw(Canvas c) {
        RectF r = new RectF(getBounds());
        r.inset(traco / 2, traco / 2);
        c.drawRoundRect(r, raio, raio, p);
    }

    @Override
    public void setAlpha(int a) {
        p.setAlpha(a);
    }

    @Override
    public void setColorFilter(ColorFilter f) {
        p.setColorFilter(f);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
