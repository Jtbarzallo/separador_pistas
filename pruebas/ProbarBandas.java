import ec.jat.separadorpistas.*;
import java.io.*; import java.nio.*; import java.nio.file.*;
/** Sin argumentos: comprueba que repartir no pierda sonido. Con argumentos: java ProbarBandas mirar|repartir audio.s16 datos salida (herramientas/5_vientos.py). */
public class ProbarBandas {
    static short[] s16(String f) throws Exception { ShortBuffer b = ByteBuffer.wrap(Files.readAllBytes(Paths.get(f))).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); short[] x = new short[b.remaining()]; b.get(x); return x; }
    public static void main(String[] a) throws Exception {
        if (a.length == 0) {
            short[] x = new short[100_001]; java.util.Random r = new java.util.Random(1); for (int i = 0; i < x.length; i++) x[i] = (short) (r.nextGaussian() * 3000); Bandas b = new Bandas(x);
            for (int g : new int[]{255, 0}) { double[] mal = new double[1]; int[] n = new int[1]; b.repartir((t, m) -> java.util.Arrays.fill(m, (byte) g), (v, s, k) -> { for (int i = 0; i < k; i++) { double o = x[n[0]++] / 32768.0; mal[0] = Math.max(mal[0], Math.abs((g == 0 ? v[i] : s[i]) - o)); } });
                System.out.println("todo a un lado (" + g + "): error " + mal[0]); if (mal[0] > 1e-5 || n[0] != x.length) System.exit(1); }
            float[] s = new float[672 * 160]; if (!(b.mirar(-16, 160, s) > 0)) System.exit(1); return;
        }
        Bandas b = new Bandas(s16(a[1])); long t0 = System.currentTimeMillis();
        if (a[0].equals("mirar")) { int n = b.cuadros + b.cuadros % 2; float[] s = new float[672 * n]; float m = b.mirar(0, n, s); ByteBuffer o = ByteBuffer.allocate(s.length * 4).order(ByteOrder.LITTLE_ENDIAN); o.asFloatBuffer().put(s); Files.write(Paths.get(a[3]), o.array()); System.out.println(n + " cuadros, max " + m); }
        else { byte[] M = Files.readAllBytes(Paths.get(a[2])); try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(a[3])))) { b.repartir((t, m) -> System.arraycopy(M, t * 672, m, 0, 672), (v, r, n) -> { for (int i = 0; i < n; i++) { o.writeFloat(v[i]); o.writeFloat(r[i]); } }); } }
        System.out.println((System.currentTimeMillis() - t0) + " ms");
    }
}
