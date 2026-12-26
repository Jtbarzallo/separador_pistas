package ec.jat.separadorpistas;

/**
 * Las cuentas para separar trompetas (vientos) de «Otros»: arma lo que mira el modelo (cuatro transformadas de distinto largo, una por zona de tonos)
 * y aplica su respuesta al sonido. Java puro: se prueba en la computadora con pruebas/ProbarBandas.java.
 */
public final class Bandas {
    public static final int H = 480, BINS = 672, V = 160, O = 16, UTIL = V - 2 * O;
    private static final int[][] B = {{3840, 6, 0, 85}, {1920, 6, 4, 87}, {1536, 3, 17, 216}, {960, 1, 78, 383}};      // largo, escala, desde, hasta
    private static final double[][] CRUCE = {{287, 608}, {712, 1424}, {3991, 6029}};

    /** Transformada de Fourier para largos hechos de 2, 3 y 5. */
    static final class Fft {
        final int n; final int[] f; final double[] c, s, ar, ai, w, br = new double[5], bi = new double[5];
        Fft(int n) {
            this.n = n; int[] g = new int[20]; int k = 0, m = n; for (int p : new int[]{4, 2, 3, 5}) while (m % p == 0) { g[k++] = p; m /= p; }
            if (m != 1) throw new IllegalArgumentException(); f = java.util.Arrays.copyOf(g, k); c = new double[n]; s = new double[n]; ar = new double[n]; ai = new double[n]; w = new double[n];
            for (int i = 0; i < n; i++) { double a = 2 * Math.PI * i / n; c[i] = Math.cos(a); s[i] = -Math.sin(a); w[i] = .5 - .5 * c[i]; }
        }
        /** De ar/ai a re/im. */
        void ir(double[] re, double[] im) { paso(0, 1, re, im, 0, n, 0); }
        private void paso(int i, int salto, double[] re, double[] im, int o, int t, int q) {
            if (t == 1) { re[o] = ar[i]; im[o] = ai[i]; return; }
            int p = f[q], m = t / p; for (int j = 0; j < p; j++) paso(i + j * salto, salto * p, re, im, o + j * m, m, q + 1);
            for (int k = 0; k < m; k++) {
                for (int j = 0; j < p; j++) { int u = j * k * salto, z = o + j * m + k; double x = re[z], y = im[z]; br[j] = x * c[u] - y * s[u]; bi[j] = x * s[u] + y * c[u]; }
                if (p == 4) {
                    double a = br[0] + br[2], b = bi[0] + bi[2], d = br[0] - br[2], e = bi[0] - bi[2], g = br[1] + br[3], h = bi[1] + bi[3], r = br[1] - br[3], l = bi[1] - bi[3]; int z = o + k;
                    re[z] = a + g; im[z] = b + h; re[z + m] = d + l; im[z + m] = e - r; re[z + 2 * m] = a - g; im[z + 2 * m] = b - h; re[z + 3 * m] = d - l; im[z + 3 * m] = e + r;
                } else for (int j = 0; j < p; j++) { double x = 0, y = 0; for (int l = 0; l < p; l++) { int u = (j * l % p) * (n / p); x += br[l] * c[u] - bi[l] * s[u]; y += br[l] * s[u] + bi[l] * c[u]; } re[o + j * m + k] = x; im[o + j * m + k] = y; }
            }
        }
    }

    private final Fft[] fs = new Fft[4]; private final double[] re = new double[3840], im = new double[3840];
    private final int[][] cual = new int[961][]; private final float[][] peso = new float[961][];
    private final short[] x; public final int cuadros;

    public Bandas(short[] x) {
        this.x = x; cuadros = x.length / H + 1; for (int b = 0; b < 4; b++) fs[b] = new Fft(B[b][0]);
        for (int i = 0; i <= 960; i++) {      // a qué renglones del modelo corresponde cada tono
            double hz = i * 44100.0 / 1920, suma = 0; int[] q = new int[8]; float[] p = new float[8]; int o = 0;
            for (int b = 0; b < 4; b++) {
                int largo = B[b][3] - B[b][2]; double v = 1; if (b < 3) v *= lim((CRUCE[b][1] - hz) / (CRUCE[b][1] - CRUCE[b][0])); if (b > 0) v *= lim((hz - CRUCE[b - 1][0]) / (CRUCE[b - 1][1] - CRUCE[b - 1][0]));
                double z = Math.max(0, Math.min(largo - 1, hz * B[b][0] / 44100 - B[b][2])); int e = Math.min((int) z, largo - 2); z -= e;
                q[2 * b] = o + e; q[2 * b + 1] = o + e + 1; p[2 * b] = (float) (v * (1 - z)); p[2 * b + 1] = (float) (v * z); suma += v; o += largo;
            }
            for (int k = 0; k < 8; k++) p[k] /= suma; cual[i] = q; peso[i] = p;
        }
    }
    private static double lim(double v) { return Math.max(0, Math.min(1, v)); }
    private void poner(Fft f, int t) {      // dos cuadros seguidos de una vez: uno en la parte real y otro en la imaginaria
        int a = t * H - f.n / 2; for (int j = 0; j < f.n; j++) { int k = a + j, l = k + H; f.ar[j] = k >= 0 && k < x.length ? x[k] / 32768.0 * f.w[j] : 0; f.ai[j] = l >= 0 && l < x.length ? x[l] / 32768.0 * f.w[j] : 0; }
        f.ir(re, im);
    }
    /** Lo que mira el modelo desde el cuadro [t] ([cuantos], par): sal[renglón * cuantos + cuadro]. Devuelve el valor más alto. */
    public float mirar(int t, int cuantos, float[] sal) {
        float max = 0; java.util.Arrays.fill(sal, 0, BINS * cuantos, 0);
        for (int c = 0; c < cuantos; c += 2) {
            if (t + c + 1 < 0 || t + c >= cuadros) continue; int o = 0;
            for (int b = 0; b < 4; b++) {
                Fft f = fs[b]; poner(f, t + c); double e = .5 / B[b][1];
                for (int k = B[b][2]; k < B[b][3]; k++, o++) {
                    int m = k == 0 ? 0 : f.n - k; double r1 = re[k] + re[m], i1 = im[k] - im[m], r2 = im[k] + im[m], i2 = re[m] - re[k], g = o < 668 ? e : e * (672 - o) / 5;
                    if (t + c >= 0) { float v = (float) (Math.sqrt(r1 * r1 + i1 * i1) * g); sal[o * cuantos + c] = v; if (v > max) max = v; }
                    if (t + c + 1 < cuadros) { float v = (float) (Math.sqrt(r2 * r2 + i2 * i2) * g); sal[o * cuantos + c + 1] = v; if (v > max) max = v; }
                }
            }
        }
        return max;
    }

    public interface Mascara { void leer(int cuadro, byte[] m) throws Exception; }
    public interface Salida { void da(float[] vientos, float[] resto, int n) throws Exception; }
    /** Reparte el sonido: resto = lo que el modelo deja; vientos = lo demás. Los dos sumados dan exactamente lo de antes. */
    public void repartir(Mascara mas, Salida sal) throws Exception {
        final int N = 1920; Fft f = fs[1]; byte[] m1 = new byte[BINS], m2 = new byte[BINS]; double[] y = new double[N + H], q = new double[N + H]; float[] v = new float[2 * H], r = new float[2 * H]; int hecho = -N / 2;
        for (int t = 0; hecho < x.length; t += 2) {
            if (t < cuadros) {
                mas.leer(t, m1); mas.leer(Math.min(t + 1, cuadros - 1), m2); poner(f, t);
                for (int k = 0; k <= N / 2; k++) {
                    int m = k == 0 ? 0 : N - k; double g1 = 0, g2 = 0; for (int j = 0; j < 8; j++) { float p = peso[k][j]; if (p != 0) { g1 += p * (m1[cual[k][j]] & 255); g2 += p * (m2[cual[k][j]] & 255); } } g1 /= 510; g2 /= 510;
                    double r1 = (re[k] + re[m]) * g1, i1 = (im[k] - im[m]) * g1, r2 = (im[k] + im[m]) * g2, i2 = (re[m] - re[k]) * g2;
                    // de vuelta, con el truco de cambiar el signo de la parte imaginaria
                    f.ar[k] = r1 - i2; f.ai[k] = -(i1 + r2); if (m != k) { f.ar[m] = r1 + i2; f.ai[m] = -(r2 - i1); }
                }
                f.ir(re, im);
                for (int j = 0; j < N; j++) { double w = f.w[j]; y[j] += re[j] / N * w; q[j] += w * w; if (t + 1 < cuadros) { y[j + H] -= im[j] / N * w; q[j + H] += w * w; } }
            }
            int n = 0; for (int j = 0; j < 2 * H; j++) { int k = hecho + j; if (k < 0 || k >= x.length) continue; float o = x[k] / 32768f; r[n] = q[j] > 1e-3 ? (float) (y[j] / q[j]) : 0; v[n] = o - r[n]; n++; }
            if (n > 0) sal.da(v, r, n); hecho += 2 * H;
            System.arraycopy(y, 2 * H, y, 0, N - H); java.util.Arrays.fill(y, N - H, N + H, 0); System.arraycopy(q, 2 * H, q, 0, N - H); java.util.Arrays.fill(q, N - H, N + H, 0);
        }
    }
}
