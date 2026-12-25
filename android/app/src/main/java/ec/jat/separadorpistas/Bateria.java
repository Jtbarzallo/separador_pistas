package ec.jat.separadorpistas;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 🥁 De la pista de batería a su partitura: encuentra los golpes y dice cuál es bombo, caja o platillo. Java puro: se prueba en la PC (pruebas/ProbarBateria.java). */
public final class Bateria {
    public static final int BOMBO = 36, CAJA = 38, PLATO = 42;
    private static final int N = 1024, H = 256; private static final double SR = 22050;

    /** x: mono a 22050. Cada golpe sale como una nota corta con midi BOMBO, CAJA o PLATO. */
    public static List<Notas.Nota> escuchar(float[] x) {
        int n = Math.max(0, (x.length - N) / H); List<Notas.Nota> r = new ArrayList<>(); if (n < 20) return r;
        double[][] rango = {{35, 110}, {160, 420}, {1500, 5000}, {7000, 10800}}; float[][] on = new float[4][n];     // golpe grave, cuerpo de la caja, su ruido, y el brillo del platillo
        double[] re = new double[N], im = new double[N], v = new double[N], ant = new double[4]; for (int i = 0; i < N; i++) v[i] = .5 - .5 * Math.cos(2 * Math.PI * i / N);
        for (int f = 0; f < n; f++) {
            for (int i = 0; i < N; i++) { re[i] = x[f * H + i] * v[i]; im[i] = 0; } Notas.fft(re, im);
            for (int b = 0; b < 4; b++) { double e = 0; for (int i = (int) Math.ceil(rango[b][0] * N / SR); i <= rango[b][1] * N / SR; i++) e += re[i] * re[i] + im[i] * im[i]; e = Math.sqrt(e); on[b][f] = (float) Math.max(0, e - ant[b]); ant[b] = e; }
        }
        double[][] g = new double[4][n];                                   // subida total de cada golpe (3 cuadros), comparada con los golpes fuertes de la canción
        for (int b = 0; b < 4; b++) { double[] o = new double[n]; for (int f = 0; f < n; f++) { g[b][f] = on[b][f] + (f > 0 ? on[b][f - 1] : 0) + (f + 1 < n ? on[b][f + 1] : 0); o[f] = g[b][f]; } Arrays.sort(o); double t = Math.max(1e-3, o[(int) (n * .985)]); for (int f = 0; f < n; f++) g[b][f] /= t; }
        double[] bom = new double[n], caj = new double[n], pla = new double[n];
        for (int f = 0; f < n; f++) { bom[f] = g[0][f]; caj[f] = Math.sqrt(g[1][f] * g[2][f]); pla[f] = g[3][f]; }
        List<Integer> B = picos(bom, .42), C = picos(caj, .42), P = picos(pla, .22);
        // el bombo también suena un poco como caja, y la caja como platillo: esos ecos no cuentan
        C.removeIf(c -> cerca(B, c) >= 0 && caj[c] < Math.max(.75, .6 * bom[cerca(B, c)]));
        for (int f : B) r.add(nota(f, BOMBO)); for (int f : C) r.add(nota(f, CAJA));
        List<Integer> Q = new ArrayList<>(); for (int f : P) if (cerca(B, f) >= 0 && pla[f] < .4) continue; else if (cerca(C, f) < 0 || pla[f] > 1.6 * caj[cerca(C, f)]) Q.add(f);
        // la caja tapa al platillo que suena con ella: si venía marcando parejo y sigue después, ahí también sonó
        List<Integer> T = new ArrayList<>(); for (int c : C) if (cerca(Q, c) < 0) { int a = -1, z = -1; for (int f : Q) { if (f < c) a = f; else if (z < 0) z = f; } if (a >= 0 && z >= 0 && Math.abs((c - a) - (z - c)) <= 4 && c - a < 60 && (cerca(Q, 2 * a - c) >= 0 || cerca(C, 2 * a - c) >= 0) && (cerca(Q, 2 * z - c) >= 0 || cerca(C, 2 * z - c) >= 0)) T.add(c); }
        Q.addAll(T); for (int f : Q) r.add(nota(f, PLATO));
        r.sort((p, q) -> Double.compare(p.ini, q.ini)); return r;
    }
    private static Notas.Nota nota(int f, int m) { double t = (f * H + N / 2.0) / SR; return new Notas.Nota(t, t + .05, m); }
    private static int cerca(List<Integer> l, int f) { for (int k : l) if (Math.abs(k - f) <= 3) return k; return -1; }
    private static List<Integer> picos(double[] g, double u) {
        List<Integer> l = new ArrayList<>();
        for (int f = 1; f + 1 < g.length; f++) { if (g[f] < u || g[f] < g[f - 1] || g[f] <= g[f + 1]) continue; int k = l.size() - 1; if (k >= 0 && f - l.get(k) < 6) { if (g[f] > g[l.get(k)]) l.set(k, f); } else l.add(f); }
        return l;
    }

    /** Los golpes en semicorcheas. Los que caen juntos van en la misma columna. Cada uno llega hasta el siguiente, sin pasar de la negra. */
    public static Notas.Parte parte(List<Notas.Nota> l, double[] b, int inicio) {
        java.util.TreeMap<Integer, java.util.TreeSet<Integer>> g = new java.util.TreeMap<>();
        for (Notas.Nota n : l) { int a = (int) Math.round((Notas.lugar(n.ini, b) - inicio) * 4); if (a >= 0) g.computeIfAbsent(a, q -> new java.util.TreeSet<>()).add(n.midi); }
        List<Notas.Figura> r = new ArrayList<>();
        for (int a : g.keySet()) {
            Integer s = g.higherKey(a); int d = Math.min(4 - a % 4, s == null ? 4 : s - a); Notas.Figura f = new Notas.Figura(a, d, g.get(a).first()); f.mas = new int[g.get(a).size() - 1]; int c = 0; for (int m : g.get(a)) if (m != f.midi) f.mas[c++] = m; r.add(f);
        }
        return Notas.Parte.bateria(r);
    }
}
