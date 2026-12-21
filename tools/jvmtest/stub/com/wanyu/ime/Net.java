package com.wanyu.ime;
import android.content.Context;
import java.io.*;
import java.util.zip.GZIPInputStream;
public final class Net {
    public static BufferedReader gzipReader(Context c, String name) throws Exception {
        return new BufferedReader(new InputStreamReader(new GZIPInputStream(c.getAssets().open(name)), "UTF-8"), 16384);
    }
}
