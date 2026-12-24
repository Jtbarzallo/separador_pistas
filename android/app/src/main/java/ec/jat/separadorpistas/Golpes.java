package ec.jat.separadorpistas;

/** Busca dónde empieza cada nota (para el imán y los botones de nota) y resume la onda para dibujarla. Java puro: se prueba sin celular. */
public final class Golpes {
    public interface Sonido { float en(long i); }                       // muestra mono, -1..1
    static final int N = 1024, H = 256;

    /** Pico de cada 5 ms, 0..1. */
    public static float[] onda(Sonido s, long n, int sr) {
        int p = sr / 200; float[] o = new float[(int) (n / p) + 1]; float max = 1e-6f;
        for (int i = 0; i < o.length; i++) { float m = 0; for (long k = (long) i * p; k < Math.min(n, (long) (i + 1) * p); k += 2) m = Math.max(m, Math.abs(s.en(k))); o[i] = m; max = Math.max(max, m); }
        for (int i = 0; i < o.length; i++) o[i] = (float) Math.sqrt(o[i] / max);
        return o;
    }

    /** Segundos donde empieza cada nota, en orden. */
    public static float[] buscar(Sonido s, long n, int sr) {
        int nf = (int) (n / H) + 1, B = N / 2; float[] flujo = new float[nf], re = new float[N], im = new float[N], ven = new float[N];
        for (int i = 0; i < N; i++) ven[i] = (float) (.5 - .5 * Math.cos(2 * Math.PI * i / N));
        float[][] v = new float[3][B];
        for (int j = 0; j < nf; j++) {
            long ini = (long) j * H - N / 2;
            for (int i = 0; i < N; i++) { long k = ini + i; re[i] = k < 0 || k >= n ? 0 : s.en(k) * ven[i]; im[i] = 0; }
            fft(re, im); float[] a = v[j % 3], b = v[(j + 1) % 3]; float f = 0;
            for (int k = 2; k < B; k++) a[k] = (float) Math.log1p(20 * Math.sqrt(re[k] * re[k] + im[k] * im[k]));
            for (int k = 3; k < B - 1; k++) { float d = a[k] - Math.max(b[k], Math.max(b[k - 1], b[k + 1])); if (d > 0) f += d; }
            flujo[j] = j < 2 ? 0 : f;
        }
        float[] orden = flujo.clone(); java.util.Arrays.sort(orden); float piso = orden[nf / 2] + .10f * (orden[(int) (nf * .99)] - orden[nf / 2]);
        float[] t = new float[nf]; int c = 0;
        for (int j = 2; j < nf - 1; j++) {
            float x = flujo[j]; if (x < piso) continue;
            boolean pico = true; for (int k = Math.max(0, j - 5); k <= Math.min(nf - 1, j + 5) && pico; k++) if (flujo[k] > x || flujo[k] == x && k < j) pico = false;
            if (!pico) continue;
            float m = 0; int q = 0; for (int k = Math.max(0, j - 17); k <= Math.min(nf - 1, j + 8); k++) { m += flujo[k]; q++; }
            if (x < 1.4f * m / q) continue;
            float w = (float) afinar(s, n, sr, (long) j * H) / sr;
            if (c == 0 || w - t[c - 1] > .05f) t[c++] = w;
        }
        return java.util.Arrays.copyOf(t, c);
    }

    /** El instante del golpe: donde más crece el sonido (en pasos de 2 ms) cerca de ahí. */
    private static long afinar(Sonido s, long n, int sr, long c) {
        int p = sr / 500, A = 16, Z = 12; double[] e = new double[A + Z + 3];
        for (int i = 0; i < e.length; i++) { double x = 1e-7; for (int k = 0; k < p; k++) { long q = c + (long) (i - A) * p + k; if (q > 0 && q < n) { double d = s.en(q) - s.en(q - 1); x += d * d; } } e[i] = x; }
        int mejor = A; double mx = 0;
        for (int i = 3; i < e.length - 1; i++) { double r = Math.log((e[i] + e[i + 1]) / (e[i - 1] + e[i - 2] + e[i - 3]) * 1.5) * Math.sqrt(e[i] + e[i + 1]); if (r > mx) { mx = r; mejor = i; } }
        return Math.max(0, c + (long) (mejor - A) * p);
    }

    private static void fft(float[] re, float[] im) {
        for (int i = 1, j = 0; i < N; i++) { int b = N >> 1; for (; (j & b) != 0; b >>= 1) j ^= b; j ^= b; if (i < j) { float t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; } }
        for (int l = 2; l <= N; l <<= 1) { int h = l / 2, st = N / l; for (int i = 0; i < N; i += l) for (int k = 0; k < h; k++) { float c = C[k * st], z = -S[k * st]; int a = i + k, b = a + h; float x = re[b] * c - im[b] * z, y = re[b] * z + im[b] * c; re[b] = re[a] - x; im[b] = im[a] - y; re[a] += x; im[a] += y; } }
    }
    private static final float[] C = new float[N / 2], S = new float[N / 2];
    static { for (int i = 0; i < N / 2; i++) { C[i] = (float) Math.cos(2 * Math.PI * i / N); S[i] = (float) Math.sin(2 * Math.PI * i / N); } }
}
