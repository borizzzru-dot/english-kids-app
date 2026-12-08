package android.app;
public class Activity extends android.view.ContextThemeWrapper { public static final int RESULT_OK=-1;
 protected void onCreate(android.os.Bundle b){} protected void onPause(){} protected void onResume(){} protected void onDestroy(){} public void onBackPressed(){}
 protected void onActivityResult(int a,int b,android.content.Intent i){} public void setContentView(android.view.View v){} public final void runOnUiThread(Runnable r){}
 public void startActivity(android.content.Intent i){} public void startActivityForResult(android.content.Intent i,int c){} public void finish(){} }
