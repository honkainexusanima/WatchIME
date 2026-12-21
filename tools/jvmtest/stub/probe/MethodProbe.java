package probe;

import android.content.Context;
import com.wanyu.ime.CodeTable;
import com.wanyu.ime.Dict;
import com.wanyu.ime.Hand;

import java.util.ArrayList;
import java.util.List;

/** 九键、五笔、仓颉、手写四套逻辑的桌面验证。 */
public class MethodProbe {
    public static void main(String[] a) throws Exception {
        String base = a.length > 0 ? a[0] : ".";
        Context c = new Context(base + "/app/src/main/assets", base + "/tools/jvmtest/files");
        Dict d = Dict.get(c);
        long t0 = System.currentTimeMillis();
        while (!d.ready && System.currentTimeMillis() - t0 < 30000) Thread.sleep(50);
        System.out.println("dict ready=" + d.ready);

        for (String q : new String[]{"2", "64", "6426", "94"}) {
            long t = System.nanoTime();
            List<String> r = d.queryT9(q, false);
            System.out.println("t9 " + q + " (" + (System.nanoTime() - t) / 1000000 + "ms) -> "
                    + r.size() + " " + head(r));
        }

        CodeTable w = CodeTable.get(c, "wubi86");
        System.out.println("wubi loaded=" + (w != null) + " n=" + (w == null ? 0 : w.size()));
        if (w != null) {
            for (String q : new String[]{"a", "w", "wq", "wqi", "r", "nhn"}) {
                long t = System.nanoTime();
                List<String> r = w.query(q, 6);
                System.out.println("wubi " + q + " (" + (System.nanoTime() - t) / 1000000 + "ms) -> "
                        + r.size() + " " + head(r));
            }
        }

        CodeTable cj = CodeTable.get(c, "cangjie5");
        System.out.println("cangjie loaded=" + (cj != null) + " n=" + (cj == null ? 0 : cj.size()));
        if (cj != null) {
            for (String q : new String[]{"a", "o", "on", "omd"}) {
                List<String> r = cj.query(q, 6);
                System.out.println("cj " + q + " -> " + r.size() + " " + head(r));
            }
        }

        Hand h = Hand.get(c);
        System.out.println("hand loaded=" + (h != null) + " n=" + (h == null ? 0 : h.size()));
        if (h != null) {
            // 画一横一竖，看返回是否稳定
            ArrayList<float[]> strokes = new ArrayList<float[]>();
            strokes.add(new float[]{-0.5f, 0f, -0.2f, 0f, 0.1f, 0f, 0.4f, 0f, 0.5f, 0f});
            strokes.add(new float[]{0f, -0.5f, 0f, -0.2f, 0f, 0.1f, 0f, 0.4f, 0f, 0.5f});
            long t = System.nanoTime();
            String[] r = h.recognize(strokes, 12);
            System.out.println("hand (十) " + (System.nanoTime() - t) / 1000000 + "ms -> " + java.util.Arrays.toString(r));
        }
    }

    private static String head(List<String> r) {
        return r.subList(0, Math.min(8, r.size())).toString();
    }
}
