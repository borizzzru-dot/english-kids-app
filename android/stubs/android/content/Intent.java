package android.content;
public class Intent { public static final String ACTION_OPEN_DOCUMENT="android.intent.action.OPEN_DOCUMENT", CATEGORY_OPENABLE="android.intent.category.OPENABLE";
 public static final String ACTION_VIEW="android.intent.action.VIEW"; public Intent(String a){} public Intent(String a, android.net.Uri u){} public Intent addCategory(String c){return this;} public Intent setType(String t){return this;} public android.net.Uri getData(){return null;} }
