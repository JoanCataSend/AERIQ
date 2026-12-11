package com.aeriq.app.ui;
/*
 * Fichero: SplashView.java
 * Autor: Codigo Norte
 * Descripción: Animación de arranque con el logotipo.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Typeface;
import android.graphics.Shader;
import android.provider.Settings;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import com.aeriq.app.R;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Animación de apertura (HU34): el logo de AERIQ gira como un ventilador —acelera, va rápido y frena— y suelta
 * partículas de «aire» por las puntas de las aspas, que salen girando hacia los lados y se desvanecen. Debajo aparece
 * la palabra AERIQ. Dura {@link #DURATION} ms y termina sola (también se puede tocar para saltarla).
 * Si el móvil tiene las animaciones desactivadas, se ve el logo fijo un momento. Si el logo no se puede cargar, se
 * termina al instante: la app nunca se queda bloqueada en esta pantalla.
 */
public final class SplashView extends View {
    public static final long DURATION = 1900, STATIC_DURATION = 600;
    /**
     * Centro de simetría del trébol dentro de aeriq_mark.png (289 × 288 px), medido girando la imagen 120° sobre
     * sí misma: (147,5; 162). No coincide con el centro de la imagen; si se gira sobre el centro de la imagen, el
     * logo parece rodar sobre un aspa y subir y bajar.
     */
    private static final float PIVOT_X = 147.5f / 289f, PIVOT_Y = 162f / 288f;
    /** Direcciones de las puntas de las aspas en la imagen original (grados; 0 = derecha, 270 = arriba). */
    private static final int[] BLADE_TIPS = {270, 38, 148};
    /** Vueltas completas: un número entero hace que termine como el logo original, con un aspa hacia arriba. */
    private static final int TURNS = 2;
    /** Aceleración corta y frenado progresivo, como un ventilador que se pone en marcha y se detiene. */
    private static final PathInterpolator SPIN = new PathInterpolator(0.32f, 0.02f, 0.22f, 1f);
    private static final int[] PARTICLE_COLORS = {0xff0e6b5e, 0xff219c72, 0xff62d2b3, 0xff9fd9c6};

    private static final class Particle {
        float angle, radius, speed, spin, size, born;
        int color;
    }

    private final Bitmap logo;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Particle> particles = new ArrayList<>();
    private final Random random = new Random(7);
    private final boolean reduced;
    private ValueAnimator animator;
    private float progress, lastEmit, rotation;
    private Runnable done;
    private boolean finished;

    // ----------------------------------------------------------------
    //
    // + context: Contexto
    //     -->
    //         SplashView() -->
    //
    // ----------------------------------------------------------------
    public SplashView(Context context) {
        super(context);
        setBackgroundColor(Views.BACKGROUND);
        Bitmap image = null;
        try { image = BitmapFactory.decodeResource(getResources(), R.drawable.aeriq_mark); } catch (RuntimeException ignored) { }
        logo = image;
        float scale = Settings.Global.getFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        reduced = scale == 0f;
        text.setColor(Views.INK);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(new Views(context).font(true));
        text.setLetterSpacing(0.12f);
        setContentDescription("AERIQ");
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setOnClickListener(view -> finish());
    }

    // ----------------------------------------------------------------
    //
    // +
    //         start() -->
    //
    // ----------------------------------------------------------------
    public void start(Runnable onDone) {
        done = onDone;
        if (logo == null) { post(this::finish); return; }
        if (reduced) {
            progress = 1;
            invalidate();
            post(this::finish);
            return;
        }
        animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(DURATION);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            step();
            invalidate();
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            // ----------------------------------------------------------------
            //
            // + animation: Animator
            //     -->
            //         onAnimationEnd() <--
            //
            // ----------------------------------------------------------------
            @Override public void onAnimationEnd(android.animation.Animator animation) { finish(); }
        });
        animator.start();
    }

    /**
     * Ángulo del logo según el avance: {@link #TURNS} vueltas con frenado fuerte. Termina en un múltiplo de 360°,
     * es decir, en la orientación original del logo, con un aspa hacia arriba.
     */
    // ----------------------------------------------------------------
    //
    // - t: R
    //     -->
    //         angleAt() --x
    //     <--
    // R
    //
    // ----------------------------------------------------------------
    private static float angleAt(float t) {
        return 360f * TURNS * SPIN.getInterpolation(Math.max(0f, Math.min(1f, t)));
    }

    // ----------------------------------------------------------------
    //
    // -
    //         step() -->
    //
    // ----------------------------------------------------------------
    private void step() {
        rotation = angleAt(progress);
        // Unas pocas partículas salen mientras el ventilador coge velocidad.
        if (progress > 0.05f && progress < 0.42f && progress - lastEmit > 0.035f) {
            lastEmit = progress;
            for (int blade = 0; blade < 3; blade++) {
                Particle p = new Particle();
                p.angle = (float) Math.toRadians(rotation + BLADE_TIPS[blade] + 10 + random.nextInt(25));
                p.radius = 0.42f;
                p.speed = 0.55f + random.nextFloat() * 0.5f;
                p.spin = 2.2f + random.nextFloat() * 1.5f;
                p.size = 1.8f + random.nextFloat() * 2.2f;
                p.color = PARTICLE_COLORS[random.nextInt(PARTICLE_COLORS.length)];
                p.born = progress;
                particles.add(p);
            }
        }
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + canvas: Lienzo
    //     -->
    //         onDraw() -->
    //
    // ----------------------------------------------------------------
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h * 0.44f;
        float size = Math.min(w, h) * 0.34f, density = getResources().getDisplayMetrics().density;
        // Halo verde tenue: entra con el giro y se apaga mientras el logo frena.
        float glowIn = Math.min(1f, Math.max(0f, (progress - 0.06f) / 0.28f));
        float glowOut = 1f - Math.min(1f, Math.max(0f, (progress - 0.38f) / 0.38f));
        float glowAlpha = reduced ? 0f : glowIn * glowOut;
        if (glowAlpha > 0f && logo != null) {
            float radius = size * 0.9f;
            glow.setShader(new RadialGradient(cx, cy, radius,
                new int[] {0x5520b879, 0x2820b879, 0x0020b879}, new float[] {0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            glow.setAlpha((int) (255 * glowAlpha));
            canvas.drawCircle(cx, cy, radius, glow);
            glow.setShader(null);
        }
        // Partículas: salen girando (como el aire de un ventilador) y se desvanecen al alejarse.
        for (Particle p : particles) {
            float age = progress - p.born;
            if (age < 0 || age > 0.45f) continue;
            float r = (p.radius + p.speed * age) * size;
            float a = p.angle + p.spin * age;
            float alpha = 1f - age / 0.45f;
            paint.setColor(p.color);
            paint.setAlpha((int) (230 * alpha));
            canvas.drawCircle(cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, p.size * density * (0.6f + alpha * 0.4f), paint);
        }
        if (logo != null) {
            paint.setAlpha(255);
            float appear = Math.min(1f, progress / 0.12f);
            float s = size * (0.85f + 0.15f * appear), sh = s * logo.getHeight() / logo.getWidth();
            canvas.save();
            // Gira sobre el centro de simetría del trébol, que se coloca exactamente en (cx, cy).
            canvas.rotate(rotation, cx, cy);
            paint.setAlpha((int) (255 * appear));
            float left = cx - s * PIVOT_X, top = cy - sh * PIVOT_Y;
            android.graphics.RectF box = new android.graphics.RectF(left, top, left + s, top + sh);
            canvas.drawBitmap(logo, null, box, paint);
            canvas.restore();
        }
        // La palabra AERIQ aparece cuando el ventilador ya frena.
        float word = reduced ? 1f : Math.max(0f, Math.min(1f, (progress - 0.4f) / 0.25f));
        if (word > 0) {
            text.setTextSize(30 * density);
            text.setAlpha((int) (255 * word));
            canvas.drawText("AERIQ", cx, cy + size * 0.5f + 64 * density - 10 * density * (1 - word), text);
        }
    }

    // ----------------------------------------------------------------
    //
    // -
    //         finish() -->
    //
    // ----------------------------------------------------------------
    private void finish() {
        if (finished) return;
        finished = true;
        if (animator != null) animator.cancel();
        animate().alpha(0f).setDuration(reduced ? 0 : 300).withEndAction(() -> { if (done != null) done.run(); }).start();
    }

    // ----------------------------------------------------------------
    //
    // +
    //         onDetachedFromWindow() <--
    //
    // ----------------------------------------------------------------
    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (animator != null) animator.cancel();
    }
}
