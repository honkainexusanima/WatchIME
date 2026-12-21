package android.content.res;
import java.io.*;
public final class AssetManager {
    private final String dir;
    public AssetManager(String d) { dir = d; }
    public InputStream open(String name) throws IOException { return new FileInputStream(new File(dir, name)); }
}
