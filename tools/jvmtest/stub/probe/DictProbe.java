package probe;

import android.content.Context;
import com.wanyu.ime.Dict;
import java.util.List;

/** 在桌面上跑真实词库引擎，验证候选与连打结果。 */
public class DictProbe {
    public static void main(String[] a) throws Exception {
        String base = a.length > 0 ? a[0] : ".";
        Context c = new Context(base + "/app/src/main/assets", base + "/tools/jvmtest/files");
        Dict d = Dict.get(c);
        long t0 = System.currentTimeMillis();
        while (!d.ready && System.currentTimeMillis() - t0 < 30000) Thread.sleep(50);
        System.out.println("ready=" + d.ready + " err=" + d.error);
        String[] qs = a.length > 1 ? java.util.Arrays.copyOfRange(a, 1, a.length) : new String[]{"nhao"};
        for (String q : qs) {
            long t1 = System.nanoTime();
            List<String> r = d.query(q, false);
            long ms = (System.nanoTime() - t1) / 1000000;
            System.out.println(q + " (" + ms + "ms) -> " + r.size() + " " + r.subList(0, Math.min(6, r.size())));
        }
    }
}
