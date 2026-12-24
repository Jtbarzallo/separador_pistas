import ec.jat.separadorpistas.Notas;
import java.nio.*; import java.nio.file.*; import java.util.*;
/** java ProbarNotas voz.f32 bajo.f32 bateria.f32 (mono 44100) salida.mxl titulo → escribe las notas halladas y la partitura */
public class ProbarNotas {
    static float[] leer(String f) throws Exception { FloatBuffer b = ByteBuffer.wrap(Files.readAllBytes(Path.of(f))).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer(); float[] x = new float[b.remaining()]; b.get(x); return x; }
    public static void main(String[] a) throws Exception {
        long t = System.nanoTime(); float[] v = Notas.mitad(leer(a[0])), b = Notas.mitad(Notas.mitad(Notas.mitad(leer(a[1])))), d = Notas.mitad(leer(a[2]));
        double[] p = Notas.pulso(d); List<Notas.Nota> nv = Notas.escuchar(v, 22050, 75, 1000, .09), nb = Notas.escuchar(b, 5512, 30, 400, .08);
        int i = Notas.primero(nb, nv, p); double bpm = Notas.velocidad(p);
        List<Notas.Figura> fv = Notas.escribir(nv, p, i, true), fb = Notas.escribir(nb, p, i, false);
        String x = Notas.xml(a[4], bpm, List.of(new Notas.Parte("Voz", false, fv), new Notas.Parte("Bajo", true, fb)));
        Files.write(Path.of(a[3]), Notas.mxl(x));
        System.out.printf(Locale.ROOT, "%.2f %d %.1f%n", bpm, i, (System.nanoTime() - t) / 1e9);
        for (Notas.Nota n : nv) System.out.printf(Locale.ROOT, "v %.3f %.3f %d%n", n.ini, n.fin, n.midi); for (Notas.Nota n : nb) System.out.printf(Locale.ROOT, "b %.3f %.3f %d%n", n.ini, n.fin, n.midi);
        for (Notas.Figura n : fv) System.out.println("V " + n.ini + " " + n.dur + " " + n.midi); for (Notas.Figura n : fb) System.out.println("B " + n.ini + " " + n.dur + " " + n.midi);
        for (int k = 0; k < p.length; k++) System.out.printf(Locale.ROOT, "p %.3f%n", p[k]);
    }
}
