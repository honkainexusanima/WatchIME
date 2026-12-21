package probe;

import android.content.Context;
import com.wanyu.ime.Dict;
import java.lang.reflect.Field;

public class DumpProbe {
    public static void main(String[] a) throws Exception {
        String base = ".";
        Context c = new Context(base + "/app/src/main/assets", base + "/tools/jvmtest/files");
        Dict d = Dict.get(c);
        long t0 = System.currentTimeMillis();
        while (!d.ready && System.currentTimeMillis() - t0 < 30000) Thread.sleep(50);
        Field fp = Dict.class.getDeclaredField("py");
        Field fw = Dict.class.getDeclaredField("word");
        Field ff = Dict.class.getDeclaredField("freq");
        fp.setAccessible(true); fw.setAccessible(true); ff.setAccessible(true);
        String[] py = (String[]) fp.get(d);
        String[] w = (String[]) fw.get(d);
        int[] f = (int[]) ff.get(d);
        System.out.println("rows=" + py.length);
        for (int i = 0; i < py.length; i++) {
            if (!py[i].equals(a[0])) continue;
            System.out.println(i + " " + py[i] + " " + w[i] + " " + f[i]);
        }
    }
}
