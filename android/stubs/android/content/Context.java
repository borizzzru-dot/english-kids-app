package android.content;
public abstract class Context { public static final String DOWNLOAD_SERVICE="download";
 public android.content.res.AssetManager getAssets(){return null;} public java.io.File getFilesDir(){return null;} public ContentResolver getContentResolver(){return null;}
 public Object getSystemService(String n){return null;} public Intent registerReceiver(BroadcastReceiver r, IntentFilter f){return null;} public void unregisterReceiver(BroadcastReceiver r){}
 public java.io.File getExternalFilesDir(String t){return null;} }
