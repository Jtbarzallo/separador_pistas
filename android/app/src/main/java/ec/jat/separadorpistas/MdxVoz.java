package ec.jat.separadorpistas;

/**
 * Separar la voz del artista (modelo MDX-Net "Kim Vocal 2").
 * Aquí está la parte de cálculo: cortar la canción en pedazos de ~6 s, pasarlos a espectro (STFT),
 * y volver a armar el sonido (iSTFT) con lo que devuelve el modelo. No usa nada de Android,
 * así se puede probar en una computadora.
 * JanOceans · JAT – Jorge Andrés Toledo · Cuenca, Ecuador · Dic 2026
 */
public final class MdxVoz {

    public static final int SR = 44100;
    public static final int NFFT = 7680, HOP = 1024, DIMF = 3072, DIMT = 256;
    public static final int CHUNK = HOP * (DIMT - 1);       // 261120 muestras (~5,9 s)
    public static final int TRIM = NFFT / 2;
    public static final int GEN = CHUNK - 2 * TRIM;         // lo que se guarda de cada pedazo
    public static final float COMP = 1.009f;
    public static final int TAM_ENTRADA = 4 * DIMF * DIMT;

    /** Lee muestras estéreo: llena l[] y r[] desde la muestra "desde" (fuera de la canción = 0). */
    public interface Fuente { void leer(long desde, float[] l, float[] r) throws Exception; }
    /** El modelo: recibe [4][DIMF][DIMT] y devuelve lo mismo (solo la voz). */
    public interface Modelo { float[] correr(float[] x) throws Exception; }
    /** Recibe la voz ya separada, pedazo por pedazo y en orden (n muestras de l y r). */
    public interface Destino { void escribir(float[] l, float[] r, int n) throws Exception; }
    public interface Progreso { boolean avance(double p); }   // false = cancelar

    private final double[] win = new double[NFFT];
    private final double[] win2sum = new double[CHUNK];
    private final Fft fft = new Fft(NFFT);
    private final double[] re = new double[NFFT], im = new double[NFFT];

    public MdxVoz() {
        for (int i = 0; i < NFFT; i++) win[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / NFFT);   // Hann periódica
        // suma de ventanas² (para normalizar al volver a armar), igual para todos los pedazos
        int p = NFFT / 2, n = NFFT + HOP * (DIMT - 1);
        double[] w = new double[n];
        for (int t = 0; t < DIMT; t++) for (int i = 0; i < NFFT; i++) w[t * HOP + i] += win[i] * win[i];
        for (int i = 0; i < CHUNK; i++) win2sum[i] = Math.max(w[p + i], 1e-8);
    }

    /** Separa toda la canción (n muestras por canal). */
    public void procesar(Fuente src, long n, Modelo m, Destino dst, Progreso prog) throws Exception {
        long pad = GEN - n % GEN, total = n + pad;
        float[] l = new float[CHUNK], r = new float[CHUNK];
        float[] x = new float[TAM_ENTRADA];
        float[] ol = new float[CHUNK], or = new float[CHUNK];
        float[] gl = new float[GEN], gr = new float[GEN];
        long escrito = 0;
        for (long i = 0; i < total; i += GEN) {
            src.leer(i - TRIM, l, r);                // con TRIM de margen a cada lado
            entrada(l, r, x);
            float[] y = m.correr(x);
            salida(y, ol, or);
            int k = (int) Math.min(GEN, n - escrito);
            if (k <= 0) break;
            for (int j = 0; j < k; j++) { gl[j] = ol[TRIM + j] * COMP; gr[j] = or[TRIM + j] * COMP; }
            dst.escribir(gl, gr, k);
            escrito += k;
            if (prog != null && !prog.avance((double) escrito / n)) throw new InterruptedException("cancelado");
        }
    }

    /** STFT de los dos canales → [L real, L imag, R real, R imag][DIMF][DIMT]. */
    public void entrada(float[] l, float[] r, float[] x) {
        stft(l, x, 0);
        stft(r, x, 2);
    }

    private void stft(float[] s, float[] x, int c0) {
        int p = NFFT / 2, F = DIMF * DIMT;
        for (int t = 0; t < DIMT; t++) {
            int o = t * HOP - p;
            for (int i = 0; i < NFFT; i++) {
                int k = o + i;
                if (k < 0) k = -k;                               // reflejo (como torch.stft center=True)
                else if (k >= CHUNK) k = 2 * (CHUNK - 1) - k;
                re[i] = s[k] * win[i]; im[i] = 0;
            }
            fft.hacer(re, im, false);
            for (int f = 0; f < DIMF; f++) {
                x[c0 * F + f * DIMT + t] = (float) re[f];
                x[(c0 + 1) * F + f * DIMT + t] = (float) im[f];
            }
        }
    }

    /** iSTFT de la salida del modelo → sonido de los dos canales (CHUNK muestras). */
    public void salida(float[] y, float[] ol, float[] or) {
        istft(y, 0, ol);
        istft(y, 2, or);
    }

    private void istft(float[] y, int c0, float[] out) {
        int p = NFFT / 2, F = DIMF * DIMT;
        java.util.Arrays.fill(out, 0f);
        double[] acc = new double[CHUNK];
        for (int t = 0; t < DIMT; t++) {
            // espectro completo (simétrico conjugado); arriba de DIMF va en cero
            for (int f = 0; f < NFFT; f++) { re[f] = 0; im[f] = 0; }
            for (int f = 0; f < DIMF; f++) {
                double a = y[c0 * F + f * DIMT + t], b = y[(c0 + 1) * F + f * DIMT + t];
                if (f == 0) { re[0] = a; continue; }            // la parte imaginaria de 0 Hz no cuenta
                re[f] = a; im[f] = b;
                re[NFFT - f] = a; im[NFFT - f] = -b;
            }
            fft.hacer(re, im, true);
            int o = t * HOP - p;
            for (int i = 0; i < NFFT; i++) {
                int k = o + i;
                if (k >= 0 && k < CHUNK) acc[k] += re[i] / NFFT * win[i];
            }
        }
        for (int i = 0; i < CHUNK; i++) out[i] = (float) (acc[i] / win2sum[i]);
    }

    /** FFT para tamaños hechos de 2, 3 y 5 (7680 = 2⁹ · 3 · 5). */
    static final class Fft {
        final int n; final int[] rad; final double[] cs, sn;
        final double[] tr, ti;
        Fft(int n) {
            this.n = n;
            java.util.ArrayList<Integer> f = new java.util.ArrayList<>();
            int m = n;
            for (int q : new int[]{4, 2, 3, 5}) while (m % q == 0) { f.add(q); m /= q; }
            if (m != 1) throw new IllegalArgumentException("tamaño no soportado");
            rad = new int[f.size()]; for (int i = 0; i < rad.length; i++) rad[i] = f.get(i);
            cs = new double[n]; sn = new double[n];
            for (int i = 0; i < n; i++) { cs[i] = Math.cos(2 * Math.PI * i / n); sn[i] = Math.sin(2 * Math.PI * i / n); }
            tr = new double[n]; ti = new double[n];
        }
        /** En el lugar. inversa = sin dividir entre n. */
        void hacer(double[] re, double[] im, boolean inversa) {
            rec(re, im, 0, 1, tr, ti, 0, n, 0, inversa ? 1 : -1);
            System.arraycopy(tr, 0, re, 0, n); System.arraycopy(ti, 0, im, 0, n);
        }
        // DFT de x[off + k*paso], k = 0..len-1 → salida en o[ooff .. ooff+len)
        private void rec(double[] xr, double[] xi, int off, int paso, double[] or, double[] oi, int ooff, int len, int nivel, int signo) {
            if (len == 1) { or[ooff] = xr[off]; oi[ooff] = xi[off]; return; }
            int p = rad[nivel], m = len / p;
            for (int q = 0; q < p; q++) rec(xr, xi, off + q * paso, paso * p, or, oi, ooff + q * m, m, nivel + 1, signo);
            int tstep = n / len;
            double[] ar = new double[p], ai = new double[p];
            for (int k = 0; k < m; k++) {
                for (int q = 0; q < p; q++) {             // giro (twiddle)
                    int idx = (q * k * tstep) % n;
                    double c = cs[idx], s = signo * sn[idx];
                    double vr = or[ooff + q * m + k], vi = oi[ooff + q * m + k];
                    ar[q] = vr * c - vi * s; ai[q] = vr * s + vi * c;
                }
                for (int u = 0; u < p; u++) {             // mariposa de p puntos
                    double sr = 0, si = 0;
                    for (int q = 0; q < p; q++) {
                        int idx = ((q * u) % p) * (n / p);
                        double c = cs[idx], s = signo * sn[idx];
                        sr += ar[q] * c - ai[q] * s; si += ar[q] * s + ai[q] * c;
                    }
                    or[ooff + u * m + k] = sr; oi[ooff + u * m + k] = si;
                }
            }
        }
    }
}
