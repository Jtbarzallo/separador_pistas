import ec.jat.separadorpistas.*;
import java.util.*;
/** Batería inventada con respuesta conocida: bombo, caja y platillo, con volúmenes distintos, pulso humano y ruido de fondo. */
public class ProbarBateria {
    public static void main(String[] z) throws Exception {
        String[][] R = {{"x...x...x...x...", "....x.......x...", "x.x.x.x.x.x.x.x."}, {"x.....x.x.......", "....x.......x..x", "x.x.x.x.x.x.x.x."}, {"x...x...x...x...", "....x.......x...", "..x...x...x...x."}, {"x..x..x.........", "....x.......x...", "xxxxxxxxxxxxxxxx"}};
        int mal = 0;
        for (int p = 0; p < R.length; p++) for (int bpm : new int[]{80, 120}) for (int fuga = 0; fuga < 2; fuga++) {
            Random q = new Random(p * 10 + bpm); int sr = 22050; double paso = 15.0 / bpm; int C = 16; float[] x = new float[(int) ((C * 16 * paso + 2) * sr)]; Set<Long> V = new TreeSet<>();
            for (int c = 0; c < C * 16; c++) for (int k = 0; k < 3; k++) if (R[p][k].charAt(c % 16) == 'x') {
                double t0 = .5 + c * paso + q.nextGaussian() * .006, vol = .7 + .3 * q.nextDouble(); int a = (int) (t0 * sr); V.add(c * 100L + new int[]{36, 38, 42}[k]); double hp = 0, ant = 0;
                for (int i = 0; i < sr * .35 && a + i < x.length; i++) { double t = i / (double) sr, r = q.nextGaussian(), s;
                    if (k == 0) s = .8 * Math.sin(2 * Math.PI * (52 * t + 3.2 * (1 - Math.exp(-t * 32)))) * Math.exp(-t * 13) + .15 * r * Math.exp(-t * 300);
                    else if (k == 1) s = .35 * Math.sin(2 * Math.PI * 195 * t) * Math.exp(-t * 22) + .22 * r * Math.exp(-t * 17);
                    else { hp = .25 * (r - ant) + .0 * hp; ant = r; s = .5 * hp * Math.exp(-t * 45); }
                    x[a + i] += (float) (s * vol * .6); } }
            if (fuga == 1) for (int i = 0; i < x.length; i++) x[i] += (float) (.012 * q.nextGaussian() + .02 * Math.sin(2 * Math.PI * 110 * i / sr));       // restos de otros instrumentos
            List<Notas.Nota> l = Bateria.escuchar(x); int[] b = new int[3], s = new int[3], T = new int[3]; for (long v : V) T[ix((int) (v % 100))]++;
            Set<Long> ya = new HashSet<>(); for (Notas.Nota n : l) { long c = Math.round((n.ini - .5) / paso) * 100 + n.midi; if (V.contains(c) && ya.add(c)) b[ix(n.midi)]++; else s[ix(n.midi)]++; }
            double[] g = new double[C * 4 + 8]; for (int i = 0; i < g.length; i++) g[i] = .5 + i * paso * 4;
            String xml = Notas.xml("Batería", bpm, List.of(Bateria.parte(l, g, 0))); int col = 0; for (String m : xml.split("<measure")) { int d = 0; for (String n : m.split("<note>")) if (n.contains("<duration>") && !n.contains("<chord/>")) d += Integer.parseInt(n.replaceAll("(?s).*<duration>(\\d+)</duration>.*", "$1")); if (m.contains("<note>") && d != 16) mal++; }
            int f = 0, t = 0, so = 0; for (int k = 0; k < 3; k++) { f += b[k]; t += T[k]; so += s[k]; } boolean ok = f >= .85 * t && so <= .12 * t; if (!ok) mal++;
            System.out.printf("%s ritmo %d a %d%s: bombo %d/%d (+%d) caja %d/%d (+%d) platillo %d/%d (+%d)%n", ok ? "OK " : "MAL", p + 1, bpm, fuga == 1 ? " con ruido" : "", b[0], T[0], s[0], b[1], T[1], s[1], b[2], T[2], s[2]);
            if (z.length > 0) java.nio.file.Files.write(java.nio.file.Path.of(z[0]), Notas.mxl(xml));
        }
        if (mal > 0) { System.out.println("fallas: " + mal); System.exit(1); }
    }
    static int ix(int m) { return m == 36 ? 0 : m == 38 ? 1 : 2; }
}
