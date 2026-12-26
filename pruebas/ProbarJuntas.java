import ec.jat.separadorpistas.*;
import java.nio.file.*; import java.util.*;
/** Canción inventada (voz, guitarra y teclado, con los dedos algo fuera de tiempo; la guitarra entra antes del primer compás) → juntas.mxl, y cada una por su lado. Uso: ProbarJuntas carpeta semilla */
public class ProbarJuntas {
    public static void main(String[] a) throws Exception {
        Random z = new Random(Long.parseLong(a[1])); double neg = 60.0 / (70 + z.nextInt(70)); double[] b = new double[140]; for (int i = 0; i < b.length; i++) b[i] = .37 + i * neg;
        List<Notas.Nota> v = new ArrayList<>(), g = new ArrayList<>(), t = new ArrayList<>(), bajo = new ArrayList<>(); int[] esc = {0, 2, 4, 5, 7, 9, 11}, raiz = {48, 45, 41, 43}; StringBuilder s = new StringBuilder();
        for (int c = 1; c < 32; c++) { int r = raiz[c % 4]; double x = b[c * 4 + 2]; if (c > 1) bajo.add(new Notas.Nota(x, x + 3.6 * neg, r - 12));
            int[] ac = {r, r + 7, r + 12, r + (r == 45 ? 15 : 16)};
            for (int k = 0; k < 8; k++) { double q = x + k * neg / 2 + z.nextGaussian() * .012; g.add(new Notas.Nota(q, q + neg * .6, ac[k % 4])); }
            for (int p : new int[]{12, 16, 19}) t.add(new Notas.Nota(x + z.nextGaussian() * .008, x + 3.5 * neg, r + p + (r == 45 && p == 16 ? -1 : 0)));
            if (c >= 2) for (int k = 0; k < 4; k++) if (z.nextInt(5) > 0) { double q = x + k * neg; int m = 60 + esc[z.nextInt(7)]; v.add(new Notas.Nota(q + z.nextGaussian() * .02, q + neg * .85, m)); s.append(((q - b[6]) / neg) + " " + m + "\n"); } }
        v.sort(Comparator.comparingDouble(n -> n.ini)); g.add(0, new Notas.Nota(b[1], b[1] + neg, 55));      // la guitarra avisa antes del primer compás
        List<Notas.Nota> todas = new ArrayList<>(v); todas.addAll(g); todas.addAll(t); todas.sort(Comparator.comparingDouble(n -> n.ini)); String[] no = {}; double bpm = Notas.velocidad(b);
        int i = Notas.primero(bajo, todas, b); Path d = Path.of(a[0]);
        Files.write(d.resolve("juntas.mxl"), Notas.mxl(Notas.xml("Prueba", bpm, List.of(new Notas.Parte("Voz", false, Notas.escribir(v, b, i, true)), Varias.partePiano(t, no, b, i).con("Teclado"), Varias.parteGuitarra(g, no, b, i)))));
        Files.write(d.resolve("voz.mxl"), Notas.mxl(Notas.xml("Prueba", bpm, List.of(new Notas.Parte("Voz", false, Notas.escribir(v, b, Notas.primero(bajo, v, b), true))))));
        Files.writeString(d.resolve("voz.txt"), s.toString());
    }
}
