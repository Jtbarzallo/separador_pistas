package ec.jat.separadorpistas;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 🎼 De sonido a partitura: escucha una pista (una nota a la vez), la pone en su compás con el pulso de la batería y
 * escribe un .mxl que abre MuseScore. Java puro, sin nada de Android: se prueba en la PC (pruebas/ProbarNotas.java).
 */
public final class Notas {
    public static final class Nota {
        public final double ini, fin; public final int midi;
        public Nota(double i, double f, int m) { ini = i; fin = f; midi = m; }
    }
    /** Nota en la partitura, medida en semicorcheas. */
    public static final class Figura { public int ini, dur, midi; public int[] mas = {}; Figura(int i, int d, int m) { ini = i; dur = d; midi = m; } }      // mas: las otras notas que suenan junto con midi
    public static final class Parte {
        String nombre; final boolean grave; final List<Figura> notas; List<Figura> abajo; int sonido; boolean guitarra, bateria; String[] acordes = {};
        public Parte(String n, boolean g, List<Figura> f) { nombre = n; grave = g; notas = f; sonido = g ? 34 : 54; }
        /** Guitarra: un pentagrama, escrito una octava arriba como se acostumbra. */
        public static Parte guitarra(List<Figura> f, String[] ac) { Parte p = new Parte("Guitarra", false, f); p.guitarra = true; p.sonido = 26; p.acordes = ac; return p; }
        /** La misma parte con otro nombre (teclado, otros). */
        public Parte con(String n) { nombre = n; return this; }
        public static Parte bateria(List<Figura> f) { Parte p = new Parte("Batería", false, f); p.bateria = true; p.sonido = 1; return p; }
        /** Piano: mano derecha y mano izquierda. */
        public static Parte piano(List<Figura> der, List<Figura> izq, String[] ac) { Parte p = new Parte("Piano", false, der); p.abajo = izq; p.sonido = 1; p.acordes = ac; return p; }
    }

    /** Baja la cantidad de muestras a la mitad, quitando antes lo agudo que estorbaría. */
    public static float[] mitad(float[] x) {
        final float[] h = {0.5f, 0.3123f, 0, -0.0937f, 0, 0.0445f, 0, -0.0207f, 0, 0.0076f};
        float[] y = new float[x.length / 2];
        for (int i = 0; i < y.length; i++) {
            int c = 2 * i; float s = h[0] * x[c];
            for (int k = 1; k < 10; k += 2) s += h[k] * ((c - k >= 0 ? x[c - k] : 0) + (c + k < x.length ? x[c + k] : 0));
            y[i] = s;
        }
        return y;
    }

    // ------------------------------------------------------------------ altura
    private static final int CAND = 5;

    /** Notas de una pista de voz o de bajo. x: mono; sr: 22050 para la voz, 5512 para el bajo. */
    public static List<Nota> escuchar(float[] x, int sr, double lo, double hi, double minimo) {
        final int W = sr > 10000 ? 1024 : 420, H = Math.max(1, sr / 86), T = (int) Math.ceil(sr / lo) + 2, t0 = Math.max(2, (int) (sr / hi));
        final int n = Math.max(0, (x.length - W - T) / H);
        double[][] alt = new double[n][CAND], cos = new double[n][CAND]; double[] rms = new double[n];
        double[] d = new double[T + 1];
        for (int f = 0; f < n; f++) {
            int a = f * H; double e = 0; for (int i = 0; i < W; i++) e += x[a + i] * x[a + i]; rms[f] = Math.sqrt(e / W);
            Arrays.fill(cos[f], 9);
            if (rms[f] < 1e-4) continue;
            double ac = 0; d[0] = 1;
            for (int t = 1; t <= T; t++) {
                double s = 0; for (int i = 0; i < W; i++) { float q = x[a + i] - x[a + i + t]; s += q * q; }
                ac += s; d[t] = ac > 0 ? s * t / ac : 1;
            }
            int c = 0;
            for (int t = t0; t < T && c < CAND; t++) if (d[t] < 0.55 && d[t] <= d[t - 1] && d[t] < d[t + 1]) {
                double q = d[t - 1] - 2 * d[t] + d[t + 1], tt = q != 0 ? t + 0.5 * (d[t - 1] - d[t + 1]) / q : t;
                alt[f][c] = 69 + 12 * Math.log(sr / tt / 440) / Math.log(2); cos[f][c] = d[t] + 0.03 * c; c++;   // de los iguales gana el más agudo: evita octavas de menos
            }
        }
        // el camino más parejo entre los candidatos (evita saltos de octava); el último estado es "no suena"
        double[] ant = new double[CAND + 1]; int[][] de = new int[n][CAND + 1];
        for (int f = 0; f < n; f++) {
            double[] u = new double[CAND + 1];
            for (int j = 0; j <= CAND; j++) {
                double propio = j == CAND ? 0.32 : cos[f][j]; double m = 1e9; int k = CAND;
                for (int i = 0; i <= CAND; i++) {
                    double paso = f == 0 ? 0 : i == CAND || j == CAND ? (i == j ? 0 : 0.12) : Math.min(0.9, 0.035 * Math.abs(alt[f][j] - alt[f - 1][i]));
                    if (ant[i] + paso < m) { m = ant[i] + paso; k = i; }
                }
                u[j] = m + propio; de[f][j] = k;
            }
            ant = u;
        }
        double[] m = new double[n]; int j = CAND; for (int i = 0; i <= CAND; i++) if (ant[i] < ant[j]) j = i;
        for (int f = n - 1; f >= 0; f--) { m[f] = j == CAND || cos[f][j] > 1 ? Double.NaN : alt[f][j]; j = de[f][j]; }
        double[] o = rms.clone(); Arrays.sort(o); double piso = n == 0 ? 1 : o[(int) (n * 0.95)] * 0.07;
        for (int f = 0; f < n; f++) if (rms[f] < piso) m[f] = Double.NaN;
        // el adorno (vibrato, deslices) se alisa con la mediana de ~80 ms
        double[] l = new double[n];
        for (int f = 0; f < n; f++) { l[f] = m[f]; if (!Double.isNaN(m[f])) { double[] v = new double[9]; int c = 0; for (int q = Math.max(0, f - 4); q <= Math.min(n - 1, f + 4); q++) if (!Double.isNaN(m[q])) v[c++] = m[q]; Arrays.sort(v, 0, c); l[f] = v[c / 2]; } }
        double afin = afinacion(l);
        List<Nota> r = new ArrayList<>(); double seg = H / (double) sr, cen = W / 2.0 / sr;
        for (int i = 0; i < n; ) {
            if (Double.isNaN(l[i])) { i++; continue; }
            int k = i + 1; double centro = l[i], pico = rms[i]; int c = 1;
            while (k < n) {
                if (Double.isNaN(l[k])) { if (k + 3 < n && !Double.isNaN(l[k + 3]) && Math.abs(l[k + 3] - centro) < 0.6 && rms[k] > piso) { k++; continue; } break; }
                boolean cambia = Math.abs(l[k] - centro) > 0.65;
                if (cambia) { int g = 0; for (int q = k; q < Math.min(n, k + 6); q++) if (Double.isNaN(l[q]) || Math.abs(l[q] - centro) > 0.65) g++; if (g >= 5 || k + 6 >= n) break; k++; continue; }
                // la misma nota otra vez: el sonido había bajado y vuelve a subir de golpe (si solo venía creciendo, es el comienzo)
                pico = Math.max(pico, rms[k]);
                if (k - i > 7 && pico > 1.25 * Math.min(rms[k], rms[k - 2]) && k + 4 < n && rms[k + 4] > 1.45 * Math.min(rms[k], rms[k - 2]) && rms[k + 4] > 2.2 * piso) { k++; break; }
                c = Math.min(c + 1, 25); centro += (l[k] - centro) / c; k++;
            }
            if ((k - i) * seg >= minimo) { double[] v = new double[k - i]; int q = 0; for (int z = i; z < k; z++) if (!Double.isNaN(l[z])) v[q++] = l[z]; Arrays.sort(v, 0, q); int a = i, tope = r.isEmpty() ? 0 : (int) ((r.get(r.size() - 1).fin - cen) / seg) + 1;
                while (a > tope && i - a < 10 && Double.isNaN(l[a - 1]) && rms[a - 1] > piso * 0.6) a--;       // la consonante también es parte de la nota
                r.add(new Nota(a * seg + cen, k * seg + cen, (int) Math.round(v[q / 2] - afin)));
            }
            i = k;
        }
        // un pedacito pegado a una nota igual, o un desliz a un semitono, es el comienzo de esa nota
        for (int i = r.size() - 2; i >= 0; i--) {
            Nota p = r.get(i), q = r.get(i + 1);
            if (q.ini - p.fin < 0.05 && p.fin - p.ini < 0.15 && Math.abs(p.midi - q.midi) <= 1 && q.fin - q.ini > 1.6 * (p.fin - p.ini)) { r.set(i, new Nota(p.ini, q.fin, q.midi)); r.remove(i + 1); }
        }
        return r;
    }

    /** Cuánto está corrida la afinación de la grabación, en semitonos (-0,5 … 0,5). */
    private static double afinacion(double[] m) {
        double s = 0, c = 0; for (double v : m) if (!Double.isNaN(v)) { s += Math.sin(2 * Math.PI * v); c += Math.cos(2 * Math.PI * v); }
        return Math.atan2(s, c) / (2 * Math.PI);
    }

    // ------------------------------------------------------------------ pulso
    /** Los tiempos de cada negra, desde la batería (22050 muestras por segundo). Cubren toda la canción. */
    public static double[] pulso(float[] x) {
        final int sr = 22050, N = 1024, H = 256; int n = Math.max(0, (x.length - N) / H); double fps = sr / (double) H;
        float[] on = new float[n]; double[] ant = new double[24]; double[] re = new double[N], im = new double[N], ven = new double[N];
        for (int i = 0; i < N; i++) ven[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / N);
        for (int f = 0; f < n; f++) {
            for (int i = 0; i < N; i++) { re[i] = x[f * H + i] * ven[i]; im[i] = 0; }
            fft(re, im); double s = 0;
            for (int b = 0; b < 24; b++) {
                int a = (int) (Math.pow(N / 2.0, b / 24.0)), z = Math.max(a + 1, (int) (Math.pow(N / 2.0, (b + 1) / 24.0))); double e = 0;
                for (int i = a; i < z; i++) e += re[i] * re[i] + im[i] * im[i];
                double l = Math.log(1e-3 + e); if (f > 0) s += Math.max(0, l - ant[b]); ant[b] = l;
            }
            on[f] = (float) s;
        }
        double med = 0; for (float v : on) med += v; med /= Math.max(1, n); double var = 0; for (float v : on) var += (v - med) * (v - med); double des = Math.sqrt(var / Math.max(1, n));
        if (n < 200 || des < 1e-6) return regular(0.5, x.length / (double) sr);
        for (int f = 0; f < n; f++) on[f] = (float) ((on[f] - med) / des);
        // qué tan rápido va: entre 55 y 200 por minuto, prefiriendo lo cercano a 110
        double mejor = -1e9; double per = 0; double[] ac = new double[200];
        for (int t = 20; t < 200; t++) { double s = 0; for (int f = t; f < n; f++) s += on[f] * on[f - t]; ac[t] = s / (n - t); }
        for (int t = 26; t < 95; t++) { double bpm = 60 * fps / t, w = Math.exp(-0.5 * Math.pow(Math.log(bpm / 110) / Math.log(2) / 0.75, 2)); double v = (ac[t] + 0.5 * ac[2 * t] + 0.25 * Math.max(ac[2 * t - 1], ac[2 * t + 1])) * w; if (v > mejor) { mejor = v; per = t; } }
        // el mejor camino de golpes con ese paso
        double[] pt = new double[n]; int[] de = new int[n]; int P = (int) per;
        for (int f = 0; f < n; f++) {
            double m = 0; int k = -1;
            for (int g = f - 2 * P; g <= f - P / 2; g++) if (g >= 0) { double q = Math.log((f - g) / per), v = pt[g] - 100 * q * q; if (k < 0 || v > m) { m = v; k = g; } }
            pt[f] = on[f] + (k >= 0 ? Math.max(0, m) : 0); de[f] = k >= 0 && m > 0 ? k : -1;
        }
        int u = n - 1; for (int f = Math.max(0, n - 2 * P); f < n; f++) if (pt[f] > pt[u]) u = f;
        List<Double> b = new ArrayList<>(); for (int f = u; f >= 0; f = de[f]) b.add(0, (f * H + N / 2.0) / sr);
        if (b.size() < 8) return regular(per / fps, x.length / (double) sr);
        // se alisa: cada golpe con la recta de sus vecinos
        int c = b.size(); double[] s = new double[c];
        for (int i = 0; i < c; i++) { int a = Math.max(0, i - 4), z = Math.min(c - 1, i + 4); double sx = 0, sy = 0, xx = 0, xy = 0; int q = z - a + 1; for (int k = a; k <= z; k++) { sx += k; sy += b.get(k); xx += (double) k * k; xy += k * b.get(k); } double m = (q * xy - sx * sy) / (q * xx - sx * sx); s[i] = (sy - m * sx) / q + m * i; }
        double paso0 = (s[Math.min(c - 1, 8)] - s[0]) / Math.min(c - 1, 8), paso1 = (s[c - 1] - s[Math.max(0, c - 9)]) / Math.min(c - 1, 8), total = x.length / (double) sr;
        List<Double> r = new ArrayList<>(); int antes = (int) Math.ceil(s[0] / paso0); for (int i = antes; i > 0; i--) r.add(s[0] - i * paso0);
        for (double v : s) r.add(v); for (double t = s[c - 1] + paso1; t < total + paso1; t += paso1) r.add(t);
        double[] o = new double[r.size()]; for (int i = 0; i < o.length; i++) o[i] = r.get(i); return o;
    }
    private static double[] regular(double paso, double total) { double[] r = new double[(int) (total / paso) + 3]; for (int i = 0; i < r.length; i++) r[i] = i * paso; return r; }
    public static double velocidad(double[] b) { double[] d = new double[b.length - 1]; for (int i = 0; i < d.length; i++) d[i] = b[i + 1] - b[i]; Arrays.sort(d); return 60 / d[d.length / 2]; }

    /** El golpe donde empieza el primer compás: donde el bajo cambia de nota y se queda, y donde suele entrar por primera vez. Puede ser negativo si la canción empieza antes. */
    public static int primero(List<Nota> bajo, List<Nota> voz, double[] b) {
        double[] p = new double[4]; int ant = -1; double suma = 0;
        for (Nota n : bajo) { double q = lugar(n.ini, b); long k = Math.round(q); if (Math.abs(q - k) < 0.2) { double v = Math.min(1.5, n.fin - n.ini) * (n.midi != ant ? 1.6 : 1); p[(int) (k % 4)] += v; suma += v; } ant = n.midi; }
        if (!bajo.isEmpty()) p[(int) (Math.round(lugar(bajo.get(0).ini, b)) % 4)] += suma * 0.06;
        int m = 0; for (int i = 1; i < 4; i++) if (p[i] > p[m] * 1.0001) m = i;
        double ini = 1e9; if (!bajo.isEmpty()) ini = lugar(bajo.get(0).ini, b); if (!voz.isEmpty()) ini = Math.min(ini, lugar(voz.get(0).ini, b));
        return ini < m - 0.15 ? m - 4 : m;                                       // lo que entra antes va en un compás de anticipo, no se pierde
    }
    static double lugar(double t, double[] b) {
        int i = Arrays.binarySearch(b, t); if (i >= 0) return i; i = Math.max(0, Math.min(b.length - 2, -i - 2)); return i + (t - b[i]) / (b[i + 1] - b[i]);
    }

    /** Pone las notas en semicorcheas. inicio = golpe donde empieza el primer compás. */
    public static List<Figura> escribir(List<Nota> ns, double[] b, int inicio, boolean voz) {
        List<Figura> r = new ArrayList<>();
        for (int k = 0; k < ns.size(); k++) {
            Nota n = ns.get(k); double q = (lugar(n.ini, b) - inicio) * 4; int a = (int) Math.round(q);
            // quien canta entra un poquito antes o después: si cabe, la nota va a la corchea más cercana (se lee mejor)
            if (voz && a % 2 != 0) {
                int par = 2 * (int) Math.round(q / 2); double sig = k + 1 < ns.size() ? (lugar(ns.get(k + 1).ini, b) - inicio) * 4 : 1e9;
                if (Math.abs(q - par) < 0.85 && (r.isEmpty() || par > r.get(r.size() - 1).ini) && sig - par > 1.2) a = par;
            }
            int z = (int) Math.round((lugar(n.fin, b) - inicio) * 4); if (a < 0) continue;
            Figura f = new Figura(a, Math.max(1, z - a), n.midi);
            if (!r.isEmpty()) {
                Figura p = r.get(r.size() - 1);
                if (p.ini >= f.ini) { if (f.dur > p.dur) r.set(r.size() - 1, f); continue; }
                if (p.ini + p.dur > f.ini || f.ini - p.ini - p.dur == 1) p.dur = f.ini - p.ini;        // sin encimarse y sin silencios mínimos entre notas
            }
            r.add(f);
        }
        return r;
    }

    /** Varias notas a la vez: las que nacen juntas (hasta 45 ms, como un rasgueo) forman un acorde. Cada acorde dura hasta el siguiente: así se lee fácil. */
    public static List<Figura> juntar(List<Nota> ns, double[] b, int inicio, int tope) {
        java.util.TreeMap<Integer, java.util.TreeMap<Integer, Double>> g = new java.util.TreeMap<>();                     // lugar → nota → dónde termina
        for (int i = 0; i < ns.size(); ) {
            int k = i; double t = 0; while (k < ns.size() && ns.get(k).ini - ns.get(i).ini < .045) t += ns.get(k++).ini;
            int a = (int) Math.round((lugar(t / (k - i), b) - inicio) * 4);
            if (a >= 0) for (; i < k; i++) g.computeIfAbsent(a, q -> new java.util.TreeMap<>()).merge(ns.get(i).midi, (lugar(ns.get(i).fin, b) - inicio) * 4, Math::max);
            i = k;
        }
        List<Figura> r = new ArrayList<>(); Integer sig;
        for (int a : g.keySet()) {
            java.util.TreeMap<Integer, Double> m = g.get(a); while (m.size() > tope) m.remove(new ArrayList<>(m.keySet()).get(1));      // se quedan el bajo y las de arriba
            double fin = 0; for (double v : m.values()) fin = Math.max(fin, v); int d = Math.max(1, (int) Math.round(fin) - a); sig = g.higherKey(a);
            if (sig != null) { if (a + d > sig || sig - a - d <= 2) d = sig - a; } else if (d == 3 || d == 7 || d == 15) d++;
            Figura f = new Figura(a, d, m.firstKey()); f.mas = new int[m.size() - 1]; int c = 0; for (int p : m.keySet()) if (p != f.midi) f.mas[c++] = p; r.add(f);
        }
        return r;
    }

    /** El acorde de cada medio compás ("" si es el mismo o no está claro). Usa todo lo que suena y el bajo. */
    public static String[] acordes(List<Nota> todas, List<Nota> bajo, double[] b, int inicio) {
        double fin = 0; for (Nota n : todas) fin = Math.max(fin, n.fin); int m = Math.max(0, (int) Math.ceil((lugar(fin, b) - inicio) / 2)); double[][] h = new double[m][12], g = new double[m][12]; boolean[] nace = new boolean[m];                     // sin una nota que empiece ahí no hay acorde nuevo: es el eco del anterior
        for (int k = 0; k < 2; k++) for (Nota n : k == 0 ? todas : bajo) { double a = (lugar(n.ini, b) - inicio) / 2, z = Math.min(a + 1.5, (lugar(n.fin, b) - inicio) / 2); int en = (int) Math.floor(a + .06); if (en >= 0 && en < m) nace[en] = true;
            for (int i = Math.max(0, (int) Math.floor(a + .06)); i < m && i < z; i++) { double q = Math.min(z, i + 1) - Math.max(a, i); if (q > 0) (k == 0 ? h : g)[i][n.midi % 12] += Math.min(q, .5); } }
        // los acordes propios de la tonalidad tienen ventaja: ayuda cuando solo hay un punteo encima del bajo
        double[] tt = new double[12]; for (int i = 0; i < m; i++) for (int p = 0; p < 12; p++) tt[p] += h[i][p] + g[i][p]; int ton = 0; double mt = -1;
        for (int k = 0; k < 12; k++) { double x = 0; for (int q : new int[]{0, 2, 4, 5, 7, 9, 11}) x += tt[(k + q) % 12]; if (x > mt) { mt = x; ton = k; } }
        boolean[] propio = new boolean[24]; for (int q : new int[]{0, 5, 7}) propio[(ton + q) % 12] = true; for (int q : new int[]{2, 4, 9}) propio[12 + (ton + q) % 12] = true;
        String[] r = new String[m]; int[] cual = new int[m]; double[][] v = new double[m][24];
        for (int i = 0; i < m; i++) { double t = 1e-6, tb = 1e-6; for (int p = 0; p < 12; p++) { t += h[i][p]; tb += g[i][p]; }
            for (int c = 0; c < 24; c++) { int x = c % 12, ter = (x + (c < 12 ? 4 : 3)) % 12, qui = (x + 7) % 12; v[i][c] = (h[i][x] + h[i][ter] + .8 * h[i][qui]) / t - .35 * h[i][(x + (c < 12 ? 3 : 4)) % 12] / t + .75 * g[i][x] / tb + .1 * g[i][qui] / tb + (propio[c] ? .15 : 0); } if (t < .2) Arrays.fill(v[i], 0); }
        for (int c = 0; c + 1 < m; c += 2) {                                               // un acorde por compás, salvo que la segunda mitad sea claramente otro
            int x = 0, p = 0, q = 0; for (int k = 0; k < 24; k++) { if (v[c][k] + v[c + 1][k] > v[c][x] + v[c + 1][x]) x = k; if (v[c][k] > v[c][p]) p = k; if (v[c + 1][k] > v[c + 1][q]) q = k; }
            boolean dos = v[c][p] + v[c + 1][q] > v[c][x] + v[c + 1][x] + .5; cual[c] = dos ? p : x; cual[c + 1] = dos ? q : x; }
        if (m % 2 == 1) { int x = 0; for (int k = 0; k < 24; k++) if (v[m - 1][k] > v[m - 1][x]) x = k; cual[m - 1] = x; }
        int ant = -1; for (int i = 0; i < m; i++) { boolean claro = nace[i] && v[i][cual[i]] > 1; r[i] = claro && cual[i] != ant ? cual[i] % 12 + (cual[i] < 12 ? "" : "m") : ""; if (claro) ant = cual[i]; }
        return r;
    }

    // ------------------------------------------------------------------ partitura
    private static final int[] GOLPE = {36, 38, 42};
    private static final int[] VAL = {16, 12, 8, 6, 4, 3, 2, 1};
    private static final String[] TIPO = {"whole", "half", "half", "quarter", "quarter", "eighth", "eighth", "16th"};
    private static final boolean[] PUNTO = {false, true, false, true, false, true, false, false};
    private static final String[] SOS = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"}, BEM = {"C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"};

    private static List<List<Figura>> pentagramas(Parte p) { return p.abajo == null ? List.of(p.notas) : List.of(p.notas, p.abajo); }

    /** Armadura (-6 bemoles … 6 sostenidos) que mejor calza con todas las notas. */
    static int armadura(List<Parte> ps) {
        double[] h = new double[12]; for (Parte p : ps) if (!p.bateria) for (List<Figura> l : pentagramas(p)) for (Figura f : l) { h[((f.midi % 12) + 12) % 12] += f.dur; for (int q : f.mas) h[q % 12] += f.dur; }
        int m = 0; double mv = -1;
        for (int k = 0; k <= 6; k++) for (int s = -1; s <= 1; s += 2) { int do_ = ((s * k * 7) % 12 + 12) % 12; double v = 0; for (int g : new int[]{0, 2, 4, 5, 7, 9, 11}) v += h[(do_ + g) % 12]; if (v > mv * 1.001) { mv = v; m = s * k; } }
        return m;
    }

    public static String xml(String titulo, double bpm, List<Parte> ps) {
        int fin = 16; for (Parte p : ps) for (List<Figura> l : pentagramas(p)) for (Figura f : l) fin = Math.max(fin, f.ini + f.dur); int comp = (fin + 15) / 16, arm = armadura(ps);
        StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE score-partwise PUBLIC \"-//Recordare//DTD MusicXML 3.1 Partwise//EN\" \"http://www.musicxml.org/dtds/partwise.dtd\">\n<score-partwise version=\"3.1\">\n<work><work-title>").append(esc(titulo)).append("</work-title></work>\n<identification><encoding><software>Separador de Pistas JAT</software></encoding></identification>\n<part-list>\n");
        for (int i = 0; i < ps.size(); i++) if (ps.get(i).bateria) {
            String id = "P" + (i + 1); s.append("<score-part id=\"").append(id).append("\"><part-name>Batería</part-name>");
            for (int k = 0; k < 3; k++) s.append("<score-instrument id=\"").append(id).append("-I").append(GOLPE[k] + 1).append("\"><instrument-name>").append(new String[]{"Bombo", "Caja", "Platillo"}[k]).append("</instrument-name></score-instrument>");
            for (int m : GOLPE) s.append("<midi-instrument id=\"").append(id).append("-I").append(m + 1).append("\"><midi-channel>10</midi-channel><midi-program>1</midi-program><midi-unpitched>").append(m + 1).append("</midi-unpitched></midi-instrument>");
            s.append("</score-part>\n");
        } else s.append("<score-part id=\"P").append(i + 1).append("\"><part-name>").append(esc(ps.get(i).nombre)).append("</part-name><score-instrument id=\"P").append(i + 1).append("-I1\"><instrument-name>").append(esc(ps.get(i).nombre)).append("</instrument-name></score-instrument><midi-instrument id=\"P").append(i + 1).append("-I1\"><midi-channel>").append(i + 1).append("</midi-channel><midi-program>").append(ps.get(i).sonido).append("</midi-program></midi-instrument></score-part>\n");
        s.append("</part-list>\n");
        for (int i = 0; i < ps.size(); i++) {
            Parte p = ps.get(i); s.append("<part id=\"P").append(i + 1).append("\">\n");
            for (int c = 0; c < comp; c++) {
                s.append("<measure number=\"").append(c + 1).append("\">\n");
                if (c == 0) {
                    s.append("<attributes><divisions>4</divisions><key><fifths>").append(arm).append("</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time>").append(p.abajo != null ? "<staves>2</staves><clef number=\"1\"><sign>G</sign><line>2</line></clef><clef number=\"2\"><sign>F</sign><line>4</line>" : "<clef><sign>").append(p.abajo != null ? "" : p.bateria ? "percussion</sign><line>2</line>" : p.guitarra ? "G</sign><line>2</line><clef-octave-change>-1</clef-octave-change>" : p.grave ? "F</sign><line>4</line><clef-octave-change>-1</clef-octave-change>" : "G</sign><line>2</line>").append("</clef></attributes>\n");
                    if (i == 0) s.append("<direction placement=\"above\"><direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>").append(Math.round(bpm)).append("</per-minute></metronome></direction-type><sound tempo=\"").append(Math.round(bpm)).append("\"/></direction>\n");
                }
                compas(s, p.notas, c, arm, p.bateria ? -1 - i : p.abajo == null ? 0 : 1, p.acordes);
                if (p.abajo != null) { s.append("<backup><duration>16</duration></backup>\n"); compas(s, p.abajo, c, arm, 2, new String[0]); }
                s.append("</measure>\n");
            }
            s.append("</part>\n");
        }
        return s.append("</score-partwise>\n").toString();
    }

    /** Un compás de un pentagrama (0: el único; 1 y 2: las manos del piano). */
    private static void compas(StringBuilder s, List<Figura> l, int c, int arm, int pent, String[] ac) {
        int t = c * 16, z = t + 16, lo = 0, hi = l.size(); while (lo < hi) { int m = (lo + hi) / 2; if (l.get(m).ini + l.get(m).dur <= t) lo = m + 1; else hi = m; } int k = lo;
        while (t < z) {
            // el nombre del acorde va donde cambia; si cae en media nota, se corre con offset
            while (k < l.size() && l.get(k).ini + l.get(k).dur <= t) k++;
            Figura f = k < l.size() ? l.get(k) : null; int a = f == null || f.ini >= z ? z : f.ini > t ? f.ini : Math.min(z, f.ini + f.dur);
            for (int h = 2 * c; h < 2 * c + 2 && h < ac.length; h++) if (h * 8 >= t && h * 8 < a && !ac[h].isEmpty()) acorde(s, ac[h], h * 8 - t, arm);
            if (f == null || f.ini > t) trozos(s, t % 16, a - t, null, 0, 0, arm, pent); else trozos(s, t % 16, a - t, f, t - f.ini, f.dur, arm, pent);
            t = a;
        }
    }
    private static void acorde(StringBuilder s, String ac, int corre, int arm) {
        boolean men = ac.endsWith("m"); String n = (arm < 0 ? BEM : SOS)[Integer.parseInt(men ? ac.substring(0, ac.length() - 1) : ac)];
        s.append("<harmony><root><root-step>").append(n.charAt(0)).append("</root-step>"); if (n.length() > 1) s.append("<root-alter>").append(n.charAt(1) == '#' ? 1 : -1).append("</root-alter>");
        s.append("</root><kind text=\"").append(men ? "m" : "").append("\">").append(men ? "minor" : "major").append("</kind>"); if (corre > 0) s.append("<offset>").append(corre).append("</offset>"); s.append("</harmony>\n");
    }

    /** Escribe una duración con figuras que existan, ligadas entre sí. */
    private static void trozos(StringBuilder s, int pos, int largo, Figura f, int van, int total, int arm, int pent) {
        String voz = "<voice>" + (pent == 2 ? 5 : 1) + "</voice>", donde = pent <= 0 ? "" : "<staff>" + pent + "</staff>";
        if (f == null && pos == 0 && largo == 16) { s.append("<note><rest measure=\"yes\"/><duration>16</duration>").append(voz).append(donde).append("</note>\n"); return; }
        while (largo > 0) {
            int cabe = pos % 4 != 0 ? 4 - pos % 4 : f == null && pos % 8 == 4 ? 4 : 16, v = 0; while (VAL[v] > largo || VAL[v] > cabe) v++;
            boolean viene = f != null && van > 0, sigue = f != null && van + VAL[v] < total;
            for (int q = -1; q < (f == null ? 0 : f.mas.length); q++) {
                s.append("<note>");
                if (f == null) s.append("<rest/>");
                else { int midi = q < 0 ? f.midi : f.mas[q]; if (q >= 0) s.append("<chord/>"); if (pent < 0) { s.append("<unpitched><display-step>").append(midi == 36 ? 'F' : midi == 38 ? 'C' : 'G').append("</display-step><display-octave>").append(midi == 36 ? 4 : 5).append("</display-octave></unpitched>"); } else { String n = (arm < 0 ? BEM : SOS)[((midi % 12) + 12) % 12]; s.append("<pitch><step>").append(n.charAt(0)).append("</step>"); if (n.length() > 1) s.append("<alter>").append(n.charAt(1) == '#' ? 1 : -1).append("</alter>"); s.append("<octave>").append(midi / 12 - 1).append("</octave></pitch>"); } }
                s.append("<duration>").append(VAL[v]).append("</duration>");
                if (f != null && pent < 0) s.append("<instrument id=\"P").append(-pent).append("-I").append((q < 0 ? f.midi : f.mas[q]) + 1).append("\"/>");
                if (viene) s.append("<tie type=\"stop\"/>"); if (sigue) s.append("<tie type=\"start\"/>");
                s.append(voz).append("<type>").append(TIPO[v]).append("</type>"); if (PUNTO[v]) s.append("<dot/>"); s.append(donde); if (f != null && pent < 0 && (q < 0 ? f.midi : f.mas[q]) == 42) s.append("<notehead>x</notehead>");
                if (viene || sigue) { s.append("<notations>"); if (viene) s.append("<tied type=\"stop\"/>"); if (sigue) s.append("<tied type=\"start\"/>"); s.append("</notations>"); }
                s.append("</note>\n");
            }
            van += VAL[v]; pos += VAL[v]; largo -= VAL[v];
        }
    }
    private static String esc(String t) { return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", ""); }

    /** El .mxl es el XML comprimido, como lo pide MuseScore. */
    public static byte[] mxl(String xml) throws java.io.IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            z.putNextEntry(new ZipEntry("META-INF/container.xml"));
            z.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<container><rootfiles><rootfile full-path=\"partitura.xml\" media-type=\"application/vnd.recordare.musicxml+xml\"/></rootfiles></container>".getBytes(StandardCharsets.UTF_8)); z.closeEntry();
            z.putNextEntry(new ZipEntry("partitura.xml")); z.write(xml.getBytes(StandardCharsets.UTF_8)); z.closeEntry();
        }
        return b.toByteArray();
    }

    static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) { int b = n >> 1; for (; (j & b) != 0; b >>= 1) j ^= b; j ^= b; if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; } }
        for (int l = 2; l <= n; l <<= 1) { double a = -2 * Math.PI / l, wr = Math.cos(a), wi = Math.sin(a);
            for (int i = 0; i < n; i += l) { double r = 1, q = 0; for (int k = 0; k < l / 2; k++) { int u = i + k, v = u + l / 2; double x = re[v] * r - im[v] * q, y = re[v] * q + im[v] * r; re[v] = re[u] - x; im[v] = im[u] - y; re[u] += x; im[u] += y; double t = r * wr - q * wi; q = r * wi + q * wr; r = t; } } }
    }
}
