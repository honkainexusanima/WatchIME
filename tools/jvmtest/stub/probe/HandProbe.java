package probe;

import com.wanyu.ime.Hand;
import java.util.ArrayList;

public class HandProbe {
    public static void main(String[] a) {
        ArrayList<float[]> strokes = new ArrayList<float[]>();
        strokes.add(new float[]{-0.5f, 0f, -0.2f, 0f, 0.1f, 0f, 0.4f, 0f, 0.5f, 0f});
        strokes.add(new float[]{0f, -0.5f, 0f, -0.2f, 0f, 0.1f, 0f, 0.4f, 0f, 0.5f});
        float[] g = Hand.grid(strokes);
        for (int r = 0; r < 16; r++) {
            StringBuilder sb = new StringBuilder();
            for (int c = 0; c < 16; c++) {
                float v = g[r * 16 + c];
                sb.append(v > 9 ? '#' : (v > 3 ? '+' : (v > 0 ? '.' : ' ')));
            }
            System.out.println(sb);
        }
    }
}
