package ec.jat.separadorpistas;

import java.util.ArrayList;
import java.util.List;

/** 🎹🎸 Varias notas a la vez: arma las notas con lo que ve el modelo Basic Pitch (Spotify, licencia Apache 2.0). Java puro: se prueba en la PC. */
public final class Varias {
    public static final int SR = 22050, VENTANA = 43844, CUADROS = 172, ORILLA = 15, SALTO = (CUADROS - 2 * ORILLA) * 256, TECLAS = 88;
    public static final double SEG = 256.0 / SR;
    static final int CORTE = 11;                                  // cuadros sin sonar para dar la nota por terminada

    public interface Modelo { void ver(float[] trozo, float[][] nota, float[][] golpe) throws Exception; }      // nota y golpe: [172][88]

    /** Pasa toda la pista (mono, 22050) por el modelo y une los pedazos: {suena, empieza}. */
    public static float[][][] mirar(float[] x, Modelo m, java.util.function.DoubleConsumer avance) throws Exception {
        int util = CUADROS - 2 * ORILLA, n = x.length / 256 + 1; float[][][] r = new float[2][n][TECLAS]; float[] t = new float[VENTANA]; float[][] a = new float[CUADROS][TECLAS], b = new float[CUADROS][TECLAS];
        float max = 1e-6f; for (float v : x) max = Math.max(max, Math.abs(v)); float g = .7f / max;
        for (int w = 0, f = 0; f < n; w++) {
            int ini = w * SALTO - 15 * 256; for (int i = 0; i < VENTANA; i++) { int k = ini + i; t[i] = k < 0 || k >= x.length ? 0 : x[k] * g; }
            m.ver(t, a, b); for (int i = ORILLA; i < CUADROS - ORILLA && f < n; i++, f++) { r[0][f] = a[i].clone(); r[1][f] = b[i].clone(); }
            avance.accept(Math.min(1, f / (double) n));
        }
        return r;
    }

    /** Las notas, en orden. lo y hi: la más grave y la más aguda del instrumento (número MIDI). */
    public static List<Notas.Nota> armar(float[][][] r, int lo, int hi, double uGolpe, double uNota) {
        int n = r[0].length; float[][] s = new float[n][], g = r[1]; for (int f = 0; f < n; f++) s[f] = r[0][f].clone();
        List<int[]> l = new ArrayList<>(); List<Double> fuerza = new ArrayList<>();
        for (int f = n - 2; f > 0; f--) for (int k = Math.max(0, lo - 21); k <= Math.min(87, hi - 21); k++) {
            float v = g[f][k]; if (v < uGolpe || v < g[f - 1][k] || v <= g[f + 1][k]) continue;
            int i = f + 1, c = 0; while (i < n - 1 && c < CORTE) { if (s[i][k] < uNota) c++; else c = 0; i++; }
            i -= c; if (i - f < 5) continue;
            double e = 0; for (int q = f; q < i; q++) { e += r[0][q][k]; s[q][k] = 0; if (k > 0) s[q][k - 1] = 0; if (k < 87) s[q][k + 1] = 0; }
            l.add(new int[]{f, i, k + 21}); fuerza.add(e / (i - f) + v);
        }
        // el eco una octava, o una octava y quinta, más arriba no es otra nota si nace junto a una mucho más clara
        boolean[] eco = new boolean[l.size()];
        for (int i = 0; i < eco.length; i++) for (int j = 0; j < eco.length; j++) { int d = l.get(i)[2] - l.get(j)[2]; if ((d == 12 || d == 19 || d == 24 || d == 28) && Math.abs(l.get(i)[0] - l.get(j)[0]) <= 3 && fuerza.get(i) < ECO * fuerza.get(j)) eco[i] = true; }
        List<Notas.Nota> o = new ArrayList<>(); for (int i = 0; i < eco.length; i++) if (!eco[i]) o.add(new Notas.Nota(l.get(i)[0] * SEG, l.get(i)[1] * SEG, l.get(i)[2]));
        o.sort((p, q) -> p.ini != q.ini ? Double.compare(p.ini, q.ini) : p.midi - q.midi); return o;
    }
    static final double ECO = 0.8;

    /** Quita lo que "oye" donde casi no hay sonido, como la cola de la canción. x: la pista a 22050. */
    public static List<Notas.Nota> limpiar(List<Notas.Nota> l, float[] x) {
        int B = 2205, n = x.length / B; if (n < 10) return l; double[] e = new double[n]; for (int i = 0; i < n; i++) { double s = 0; for (int k = i * B; k < (i + 1) * B; k++) s += x[k] * x[k]; e[i] = Math.sqrt(s / B); }
        double[] o = e.clone(); java.util.Arrays.sort(o); double piso = .03 * o[(int) (n * .95)]; List<Notas.Nota> r = new ArrayList<>();
        for (Notas.Nota q : l) { int i = Math.min(n - 1, (int) (q.ini * 10)); if (Math.max(e[i], e[Math.min(n - 1, i + 1)]) >= piso) r.add(q); }
        return r;
    }
    public static List<Notas.Nota> guitarra(float[][][] r) { return armar(r, 40, 88, .65, .4); }
    public static List<Notas.Nota> piano(float[][][] r) { return armar(r, 33, 96, .6, .4); }
    public static Notas.Parte parteGuitarra(List<Notas.Nota> l, String[] ac, double[] b, int inicio) { return Notas.Parte.guitarra(Notas.juntar(l, b, inicio, 6), ac); }

    /** Reparte entre las manos: lo que está bajo el do central va a la izquierda; una nota pegada a su acorde se queda con él. */
    public static Notas.Parte partePiano(List<Notas.Nota> l, String[] ac, double[] b, int inicio) {
        List<Notas.Nota> der = new ArrayList<>(), izq = new ArrayList<>();
        for (int i = 0; i < l.size(); ) {
            int k = i; List<Notas.Nota> g = new ArrayList<>(); while (k < l.size() && l.get(k).ini - l.get(i).ini < .045) g.add(l.get(k++)); g.sort((p, q) -> p.midi - q.midi); i = k;
            int corte = 60, hueco = 0; for (int j = 1; j < g.size(); j++) { int x = g.get(j - 1).midi, y = g.get(j).midi; if (y >= 55 && x <= 64 && y - x > hueco && y - x >= 5) { hueco = y - x; corte = y; } }
            for (Notas.Nota n : g) (n.midi < corte ? izq : der).add(n);
        }
        return Notas.Parte.piano(Notas.juntar(der, b, inicio, 5), Notas.juntar(izq, b, inicio, 4), ac);
    }
}
