package com.example.ytdaterepair;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final int PICK_CATALOGUE = 1, SAVE_CATALOGUE = 2;
    private boolean jsMode = false;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Object pauseLock = new Object();
    private volatile boolean paused = false, running = false, stopRequested = false;
    private List<List<String>> rows = new ArrayList<>();
    private int idCol = -1, dateCol = -1, exactCol = -1, statusCol = -1;
    private TextView status, summary;
    private ProgressBar progress;
    private Button startButton, pauseButton, exportButton;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff777777);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(18), dp(18), dp(18), dp(16)); root.setBackgroundColor(0xfffafafa);
        TextView title = new TextView(this); title.setText("YouTube Upload Date Repair"); title.setTextSize(27); title.setTextColor(0xff777777); root.addView(title);
        TextView desc = new TextView(this); desc.setText("Import catalogue.js directly from your GitHub repository. The app retrieves each video's upload date, repairs publishedAt, and exports a replacement catalogue.js. Keep this app open and connected to the internet."); desc.setTextSize(16); desc.setTextColor(0xff666666); desc.setPadding(0,dp(12),0,dp(18)); root.addView(desc);
        Button choose = button("1. CHOOSE CATALOGUE.JS"); root.addView(choose); choose.setOnClickListener(v -> { Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE); startActivityForResult(i,PICK_CATALOGUE); });
        startButton = button("2. START DATE REPAIR"); root.addView(startButton); startButton.setEnabled(false); startButton.setOnClickListener(v -> startRepair());
        pauseButton = button("PAUSE / RESUME"); root.addView(pauseButton); pauseButton.setOnClickListener(v -> togglePause());
        exportButton = button("3. EXPORT REPAIRED CATALOGUE.JS"); root.addView(exportButton); exportButton.setOnClickListener(v -> saveCsv());
        progress = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal); progress.setMax(100); progress.setProgress(0); LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,dp(7)); pp.topMargin=dp(16); pp.bottomMargin=dp(14); root.addView(progress,pp);
        summary = new TextView(this); summary.setText("No catalogue loaded."); summary.setTextSize(16); summary.setTextColor(0xff777777); root.addView(summary);
        status = new TextView(this); status.setTextSize(14); status.setTextColor(0xff555555); status.setPadding(0,dp(12),0,0); root.addView(status);
        setContentView(root);
    }
    private int dp(int x){return (int)(x*getResources().getDisplayMetrics().density+0.5f);}
    private Button button(String text){ Button b=new Button(this); b.setText(text); b.setTextSize(15); LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(58)); p.bottomMargin=dp(10); b.setLayoutParams(p); return b; }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){super.onActivityResult(requestCode,resultCode,data); if(resultCode!=RESULT_OK||data==null||data.getData()==null)return; Uri uri=data.getData(); if(requestCode==PICK_CATALOGUE){ try(InputStream in=getContentResolver().openInputStream(uri)){ StringBuilder content=new StringBuilder(); try(BufferedReader br=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){String line;while((line=br.readLine())!=null)content.append(line).append('\n');} String source=content.toString().trim(); if(source.startsWith("window.P0_CATALOGUE")||source.startsWith("P0_CATALOGUE")){ rows=parseCatalogueJs(source); jsMode=true; }else{ rows=parseCsv(new BufferedReader(new java.io.StringReader(source))); jsMode=false; } prepareColumns(); startButton.setEnabled(true); summary.setText("Loaded "+(rows.size()-1)+" videos. Dates needing repair: "+pendingCount()); status.setText(jsMode?"Catalogue.js loaded. Export will produce catalogue.js.":"CSV loaded. Export will produce CSV."); }catch(Exception e){ toast("Could not read catalogue: "+e.getMessage()); }} else if(requestCode==SAVE_CATALOGUE){ try(OutputStream out=getContentResolver().openOutputStream(uri)){ out.write((jsMode?toCatalogueJs(rows):toCsv(rows)).getBytes(StandardCharsets.UTF_8)); status.setText("Export complete."); toast(jsMode?"Repaired catalogue.js exported.":"Repaired CSV exported."); }catch(Exception e){toast("Export failed: "+e.getMessage());}} }

    private void prepareColumns(){ if(rows.isEmpty())throw new IllegalArgumentException("CSV is empty"); List<String> h=rows.get(0); idCol=find(h,"id","video_id","videoid","youtube_id","url","video_url"); if(idCol<0)throw new IllegalArgumentException("Couldn't find a video ID column (id/video_id/url)"); dateCol=find(h,"publishedat","upload_date","uploaddate","published_at","date"); if(dateCol<0){dateCol=h.size();h.add("upload_date");} exactCol=find(h,"dateexact","date_exact"); if(exactCol<0){exactCol=h.size();h.add("dateExact");} statusCol=find(h,"datestatus","date_status"); if(statusCol<0){statusCol=h.size();h.add("dateStatus");} for(int i=1;i<rows.size();i++)while(rows.get(i).size()<h.size())rows.get(i).add(""); }
    private int find(List<String> h,String...names){for(int i=0;i<h.size();i++){String x=h.get(i).toLowerCase(Locale.ROOT).replace(" ","").replace("-","");for(String n:names)if(x.equals(n))return i;}return -1;}
    private int pendingCount(){int n=0;for(int i=1;i<rows.size();i++)if(!"true".equalsIgnoreCase(rows.get(i).get(exactCol)))n++;return n;}

    private void startRepair(){if(running)return; running=true;paused=false;stopRequested=false; startButton.setEnabled(false); pauseButton.setEnabled(true); Thread worker=new Thread(()->{int total=pendingCount(),done=0,success=0,failed=0;for(int i=1;i<rows.size()&&!stopRequested;i++){List<String> r=rows.get(i);if("true".equalsIgnoreCase(r.get(exactCol)))continue;waitIfPaused();if(stopRequested)break;String id=extractId(r.get(idCol));String date=id==null?null:fetchUploadDate(id);if(date!=null){r.set(dateCol,date);r.set(exactCol,"true");r.set(statusCol,"exact");success++;}else{r.set(statusCol,"unresolved");failed++;}done++;final int d=done,s=success,f=failed;ui.post(()->{progress.setProgress(total==0?100:(int)(100.0*d/total));summary.setText("Checked "+d+" / "+total+" pending videos\nExact dates: "+s+"   Unresolved: "+f+"\nRemaining: "+Math.max(0,total-d));status.setText(id==null?"Invalid video ID in row.":"Last checked: "+id);});try{if(i<rows.size()-1)Thread.sleep(2000);}catch(InterruptedException ignored){}} final int s=success,f=failed;ui.post(()->{running=false;startButton.setEnabled(true);pauseButton.setText("PAUSE / RESUME");status.setText(stopRequested?"Stopped. You can export progress and resume later.":"Repair pass complete. Export the CSV to save results.");toast("Finished: "+s+" exact, "+f+" unresolved.");});});worker.start();}
    private void waitIfPaused(){synchronized(pauseLock){while(paused&&!stopRequested)try{pauseLock.wait();}catch(InterruptedException ignored){}}}
    private void togglePause(){synchronized(pauseLock){paused=!paused;if(!paused)pauseLock.notifyAll();pauseButton.setText(paused?"RESUME CHECKING":"PAUSE CHECKING");status.setText(paused?"Paused. Keep app open.":"Resumed.");}}
    private String extractId(String raw){if(raw==null)return null;String s=raw.trim();Matcher m=Pattern.compile("(?:youtu\\.be/|youtube\\.com/(?:watch\\?v=|embed/|shorts/))([A-Za-z0-9_-]{11})").matcher(s);if(m.find())return m.group(1);return s.matches("[A-Za-z0-9_-]{11}")?s:null;}

    private String fetchUploadDate(String id){HttpURLConnection c=null;try{URL u=new URL("https://www.youtube.com/watch?v="+id);c=(HttpURLConnection)u.openConnection();c.setRequestMethod("GET");c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setInstanceFollowRedirects(true);c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36");c.setRequestProperty("Accept-Language","en-US,en;q=0.9");if(c.getResponseCode()!=200)return null;StringBuilder html=new StringBuilder();try(BufferedReader br=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))){String line;while((line=br.readLine())!=null){html.append(line);if(html.length()>6_000_000)break;}}String text=html.toString();String[] patterns={"\\\"uploadDate\\\"\\s*:\\s*\\\"(\\d{4}-\\d{2}-\\d{2})","\\\"uploadDate\\\"\\s*:\\s*\\\"(\\d{8})","itemprop=\\\"uploadDate\\\"[^>]*content=\\\"(\\d{4}-\\d{2}-\\d{2})","itemprop=\\\"uploadDate\\\"[^>]*content=\\\"(\\d{8})"};for(String p:patterns){Matcher m=Pattern.compile(p,Pattern.CASE_INSENSITIVE).matcher(text);if(m.find()){String d=m.group(1);if(d.length()==8)return d.substring(0,4)+"-"+d.substring(4,6)+"-"+d.substring(6,8)+"T00:00:00Z";return d+"T00:00:00Z";}}return null;}catch(Exception e){return null;}finally{if(c!=null)c.disconnect();}}

    private List<List<String>> parseCatalogueJs(String source)throws Exception{ int start=source.indexOf('['); int end=source.lastIndexOf(']'); if(start<0||end<start)throw new IllegalArgumentException("P0_CATALOGUE array not found"); JSONArray arr=new JSONArray(source.substring(start,end+1)); List<List<String>> out=new ArrayList<>(); List<String> header=new ArrayList<>(); header.add("id");header.add("title");header.add("publishedAt");header.add("thumb");out.add(header); for(int i=0;i<arr.length();i++){JSONObject o=arr.getJSONObject(i);List<String> row=new ArrayList<>();row.add(o.optString("id",""));row.add(o.optString("title",""));row.add(o.optString("publishedAt",""));row.add(o.optString("thumb",""));out.add(row);} return out;}
    private String toCatalogueJs(List<List<String>> data){ JSONArray arr=new JSONArray(); for(int i=1;i<data.size();i++){List<String> r=data.get(i);JSONObject o=new JSONObject();try{o.put("id",cell(r,0));o.put("title",cell(r,1));o.put("publishedAt",cell(r,dateCol));o.put("thumb",cell(r,3));}catch(Exception ignored){}arr.put(o);} return "window.P0_CATALOGUE = "+arr.toString()+";\n"; }
    private String cell(List<String> r,int index){return index>=0&&index<r.size()?r.get(index):"";}

    private List<List<String>> parseCsv(BufferedReader br)throws Exception{List<List<String>> out=new ArrayList<>();StringBuilder field=new StringBuilder();List<String> row=new ArrayList<>();boolean quote=false;int ch;while((ch=br.read())!=-1){char c=(char)ch;if(quote){if(c=='"'){br.mark(1);int next=br.read();if(next=='"')field.append('"');else{quote=false;if(next!=-1)br.reset();}}else field.append(c);}else{if(c=='"'&&field.length()==0)quote=true;else if(c==','){row.add(field.toString());field.setLength(0);}else if(c=='\n'){row.add(field.toString());field.setLength(0);out.add(row);row=new ArrayList<>();}else if(c!='\r')field.append(c);}}if(field.length()>0||!row.isEmpty()){row.add(field.toString());out.add(row);}if(!out.isEmpty()&&!out.get(0).isEmpty())out.get(0).set(0,out.get(0).get(0).replace("\uFEFF",""));return out;}
    private String toCsv(List<List<String>> data){StringBuilder b=new StringBuilder();for(List<String> r:data){for(int i=0;i<r.size();i++){if(i>0)b.append(',');String s=r.get(i)==null?"":r.get(i);if(s.contains(",")||s.contains("\"")||s.contains("\n")||s.contains("\r"))b.append('"').append(s.replace("\"","\"\"")).append('"');else b.append(s);}b.append("\r\n");}return b.toString();}
    private void saveCsv(){if(rows.size()<2){toast("Load a catalogue first.");return;}Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType(jsMode?"application/javascript":"text/csv");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_TITLE,jsMode?"catalogue.js":"penguinz0-exact-upload-dates.csv");startActivityForResult(i,SAVE_CATALOGUE);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
