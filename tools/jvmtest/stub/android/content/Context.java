package android.content;
import android.content.res.AssetManager;
import java.io.File;
public class Context {
    private final String assets, files;
    public Context(String a, String f) { assets = a; files = f; }
    public Context getApplicationContext() { return this; }
    public AssetManager getAssets() { return new AssetManager(assets); }
    public File getFilesDir() { File f = new File(files); f.mkdirs(); return f; }
}
