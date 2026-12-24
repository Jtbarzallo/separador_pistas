import ec.jat.separadorpistas.Golpes;
import java.nio.*; import java.nio.file.*;
/** Uso: java ProbarGolpes sonido.f32 (mono 44100) → segundos de cada nota. Sin archivo: notas inventadas con respuesta conocida. */
public class ProbarGolpes {
    public static void main(String[] z) throws Exception {
        if (z.length > 0) { FloatBuffer f = ByteBuffer.wrap(Files.readAllBytes(Paths.get(z[0]))).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer(); long t0 = System.nanoTime();
            for (float t : Golpes.buscar(i -> f.get((int) i), f.limit(), 44100)) System.out.println(t); System.err.println((System.nanoTime() - t0) / 1000000 + " ms"); return; }
        int sr = 44100, n = sr * 20; float[] x = new float[n]; double[] v = new double[45]; java.util.Random r = new java.util.Random(3);
        for (int i = 0; i < 45; i++) { v[i] = .5 + i * .42 + r.nextDouble() * .1; double f = 200 * Math.pow(2, r.nextInt(24) / 12.0), a = .1 + .4 * r.nextDouble();
            for (int k = (int) (v[i] * sr); k < Math.min(n, (v[i] + .9) * sr); k++) { double t = (double) k / sr - v[i]; for (int h = 1; h < 6; h++) x[k] += a / h * Math.exp(-t * 4 * h) * Math.sin(2 * Math.PI * f * h * t); } }
        float[] g = Golpes.buscar(i -> x[(int) i], n, sr); int bien = 0; double peor = 0;
        for (double t : v) { double m = 9; for (float q : g) m = Math.min(m, Math.abs(q - t)); if (m < .02) { bien++; peor = Math.max(peor, m); } }
        System.out.printf("notas: %d de %d, de más: %d, error máximo %.0f ms%n", bien, v.length, g.length - bien, peor * 1000);
        if (bien < 43 || g.length - bien > 3) System.exit(1);
    }
}
