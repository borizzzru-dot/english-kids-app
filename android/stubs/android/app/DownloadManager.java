package android.app;
public class DownloadManager {
  public static final String ACTION_DOWNLOAD_COMPLETE="android.intent.action.DOWNLOAD_COMPLETE", EXTRA_DOWNLOAD_ID="extra_download_id", ACTION_VIEW_DOWNLOADS="android.intent.action.VIEW_DOWNLOADS";
  public long enqueue(Request r){return 0;} public android.net.Uri getUriForDownloadedFile(long id){return null;}
  public static class Request { public static final int VISIBILITY_VISIBLE_NOTIFY_COMPLETED=1;
    public Request(android.net.Uri u){} public Request setTitle(CharSequence t){return this;} public Request setDescription(CharSequence t){return this;}
    public Request setNotificationVisibility(int v){return this;} public Request setMimeType(String m){return this;}
    public Request setDestinationInExternalFilesDir(android.content.Context c,String d,String s){return this;} }
}
