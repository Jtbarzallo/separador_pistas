import ec.jat.separadorpistas.*;
import java.nio.*; import java.nio.file.*; import java.util.*;
/** java ProbarVarias cuadros.f32 bajo.f32 bateria.f32 guitarra|piano salida.mxl → notas (n), figuras (F) y acordes (A) */
public class ProbarVarias {
    static float[] leer(String f) throws Exception { FloatBuffer b = ByteBuffer.wrap(Files.readAllBytes(Path.of(f))).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer(); float[] x = new float[b.remaining()]; b.get(x); return x; }
    public static void main(String[] a) throws Exception {
        float[] c = leer(a[0]); int n = c.length / 176; float[][][] r = new float[2][n][88]; for (int i = 0; i < c.length; i++) r[i / (n * 88)][i / 88 % n][i % 88] = c[i];
        double[] p = Notas.pulso(Notas.mitad(leer(a[2]))); List<Notas.Nota> nb = Notas.escuchar(Notas.mitad(Notas.mitad(Notas.mitad(leer(a[1])))), 5512, 30, 400, .08);
        boolean g = a[3].equals("guitarra"); List<Notas.Nota> l = g ? Varias.guitarra(r) : Varias.piano(r); int i = Notas.primero(nb, l, p); String[] ac = Notas.acordes(l, nb, p, i);
        Notas.Parte q = g ? Varias.parteGuitarra(l, ac, p, i) : Varias.partePiano(l, ac, p, i);
        Files.write(Path.of(a[4]), Notas.mxl(Notas.xml(a[4], Notas.velocidad(p), List.of(q))));
        System.out.printf(Locale.ROOT, "P %.2f %.3f %.4f%n", Notas.velocidad(p), i < 0 ? p[0] + i * (p[1] - p[0]) : p[i], (p[p.length - 1] - p[0]) / (p.length - 1));
        for (Notas.Nota k : l) System.out.printf(Locale.ROOT, "n %.3f %.3f %d%n", k.ini, k.fin, k.midi);
        for (int k = 0; k < ac.length; k++) System.out.println("A " + k + " " + (ac[k].isEmpty() ? "-" : ac[k]));
    }
}
