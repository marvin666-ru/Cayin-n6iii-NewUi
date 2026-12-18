#!/usr/bin/env python3
"""Host lifecycle/order contracts for extracted components; Android IO uses test doubles.
Generated files stay in the project's ignored reviews directory. No ADB or installation.
"""
from pathlib import Path
import subprocess, json
ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'reviews/2026-12-18-component-refactor/host'
SRC = ROOT / 'app/player-ui/src/main/java/dev/hificontrol/n6launcher'
PKG = 'dev/hificontrol/n6launcher/'
stubs = {
'android/os/Looper.java': 'package android.os; public class Looper { public static Looper getMainLooper(){return new Looper();} }',
'android/os/Handler.java': '''package android.os;
import java.util.concurrent.ConcurrentLinkedQueue;
public class Handler {
 public record Posted(Handler owner, Runnable action) {}
 public static final ConcurrentLinkedQueue<Posted> pending=new ConcurrentLinkedQueue<>();
 public Handler(){} public Handler(Looper loop){} public Looper getLooper(){return Looper.getMainLooper();}
 public boolean post(Runnable action){pending.add(new Posted(this,action));return true;}
 public void removeCallbacksAndMessages(Object token){pending.removeIf(p->p.owner()==this);}
 public static void drain(){Posted p;while((p=pending.poll())!=null)p.action().run();}
}''',
'android/content/Context.java': '''package android.content; public class Context {
 public Context getApplicationContext(){return this;}
 public ContentResolver getContentResolver(){return new ContentResolver();}
}''',
'android/content/ContentResolver.java': '''package android.content; public class ContentResolver {
 public android.database.Cursor query(android.net.Uri uri,String[] columns,String selection,String[] args,String order){
 dev.hificontrol.n6launcher.ContractEnvironment.io();return new android.database.Cursor();}
}''',
'android/database/Cursor.java': '''package android.database; public class Cursor implements AutoCloseable {
 public boolean moveToNext(){return false;} public String getString(int n){return "";} public void close(){}
}''',
'android/net/Uri.java': '''package android.net; public record Uri(String value) {
 public static Uri parse(String value){return new Uri(value);}
}''',
'android/provider/DocumentsContract.java': '''package android.provider; public class DocumentsContract {
 public static class Document { public static final String COLUMN_DOCUMENT_ID="id",COLUMN_DISPLAY_NAME="name",COLUMN_MIME_TYPE="mime",MIME_TYPE_DIR="dir"; }
 public static android.net.Uri buildChildDocumentsUriUsingTree(android.net.Uri tree,String id){return tree;}
 public static android.net.Uri buildDocumentUriUsingTree(android.net.Uri tree,String id){return tree;}
 public static String getDocumentId(android.net.Uri uri){return uri.value();}
}''',
'android/os/CancellationSignal.java': '''package android.os; public class CancellationSignal {
 private volatile boolean cancelled;public void cancel(){cancelled=true;}public boolean isCanceled(){return cancelled;}
 public void throwIfCanceled(){if(cancelled)throw new OperationCanceledException();}
}''',
'android/os/OperationCanceledException.java': 'package android.os; public class OperationCanceledException extends RuntimeException {}',
'android/os/Process.java': 'package android.os; public class Process {public static final int THREAD_PRIORITY_BACKGROUND=10; public static void setThreadPriority(int p){} }',
'android/util/Log.java': 'package android.util; public class Log { public static int w(String t,String m,Throwable e){return 0;} }',
'android/graphics/Bitmap.java': 'package android.graphics; public class Bitmap {}',
'android/util/LruCache.java': '''package android.util; public class LruCache<K,V> {
 private final java.util.concurrent.ConcurrentHashMap<K,V> map=new java.util.concurrent.ConcurrentHashMap<>();
 public LruCache(int size){} public V get(K key){return map.get(key);} public V put(K key,V value){return map.put(key,value);}
}''',
'android/net/wifi/WifiManager.java': 'package android.net.wifi; public class WifiManager {}',
PKG+'ContractEnvironment.java': '''package dev.hificontrol.n6launcher;
public class ContractEnvironment {
 public static final Thread UI=Thread.currentThread();
 public static void io(){if(Thread.currentThread()==UI)throw new AssertionError("Database/device work on UI thread");}
}''',
PKG+'SavedMusicStore.java': '''package dev.hificontrol.n6launcher;
import java.util.*;import java.util.concurrent.CountDownLatch;
final class SavedMusicStore {
 static final long FAVORITES=0;static final CountDownLatch closed=new CountDownLatch(1);
 static class Track {final String uri,title;Track(String u,String t){uri=u;title=t;}}
 static class Playlist {final long id;Playlist(long id){this.id=id;}}
 static final ArrayList<Track> rows=new ArrayList<>();
 SavedMusicStore(android.content.Context c){}
 ArrayList<Playlist> playlists(){ContractEnvironment.io();return new ArrayList<>();}
 ArrayList<Track> tracks(long id){ContractEnvironment.io();return new ArrayList<>(rows);}
 boolean contains(long id,String u){ContractEnvironment.io();return rows.stream().anyMatch(t->t.uri.equals(u));}
 boolean add(long id,String u,String t){ContractEnvironment.io();if(u.equals("error"))throw new IllegalArgumentException();rows.add(new Track(u,t));return true;}
 void remove(long id,String u){ContractEnvironment.io();rows.removeIf(t->t.uri.equals(u));}
 void close(){ContractEnvironment.io();closed.countDown();}
}''',
PKG+'LibraryStore.java': '''package dev.hificontrol.n6launcher;import java.util.*;
final class LibraryStore {static class Song {} static ArrayList<Song> load(android.content.Context c){ContractEnvironment.io();return new ArrayList<>();}}''',
PKG+'LibraryIndex.java': '''package dev.hificontrol.n6launcher;import java.util.*;
final class LibraryIndex {final ArrayList<LibraryStore.Song> songs;
 LibraryIndex(ArrayList<LibraryStore.Song> songs,Map<String,android.net.Uri> art){this.songs=songs;}
 static Map<String,android.net.Uri> loadAlbumArtUris(android.content.Context c){ContractEnvironment.io();return new HashMap<>();}
}''',
PKG+'LibraryDatabase.java': '''package dev.hificontrol.n6launcher;import java.util.*;
final class LibraryDatabase {
 interface Progress {void scanned(int n);}static LibraryDatabase get(android.content.Context c){return new LibraryDatabase();}
 ArrayList<LibraryStore.Song> load(String source){ContractEnvironment.io();return new ArrayList<>();}
 int scan(android.content.Context c,android.net.Uri tree,Progress p){ContractEnvironment.io();p.scanned(3);return 3;}
 int countMissingQuality(String source){ContractEnvironment.io();return 0;}
 void backfillQuality(android.content.Context c,String s,Progress p)throws InterruptedException{ContractEnvironment.io();}
 void backfillTrackDetails(String source,TrackMetadataStore m){ContractEnvironment.io();}
}''',
PKG+'ArtworkDatabase.java': 'package dev.hificontrol.n6launcher; final class ArtworkDatabase {static ArtworkDatabase get(android.content.Context c){return new ArtworkDatabase();}}',
PKG+'TrackMetadataStore.java': '''package dev.hificontrol.n6launcher;
import java.util.concurrent.atomic.AtomicInteger;
final class TrackMetadataStore {
 static class Track{}static final AtomicInteger active=new AtomicInteger(),max=new AtomicInteger(),processed=new AtomicInteger();
 TrackMetadataStore(android.content.Context c,LibraryDatabase d,ArtworkDatabase a){}
 Track load(android.net.Uri u){ContractEnvironment.io();return new Track();}
 boolean warmMediaStoreTrack(LibraryStore.Song song,android.os.CancellationSignal signal){
 ContractEnvironment.io();signal.throwIfCanceled();int n=active.incrementAndGet();max.accumulateAndGet(n,Math::max);
 try{Thread.sleep(4);signal.throwIfCanceled();processed.incrementAndGet();return true;}
 catch(InterruptedException e){Thread.currentThread().interrupt();throw new android.os.OperationCanceledException();}
 finally{active.decrementAndGet();}}
}''',
PKG+'FileEntry.java': '''package dev.hificontrol.n6launcher;final class FileEntry {
 final String name;final boolean folder;FileEntry(String n,String mime,boolean f,android.net.Uri u){name=n;folder=f;}}''',
PKG+'WifiBridge.java': '''package dev.hificontrol.n6launcher;final class WifiBridge {
 static class Network{String ssid="test";}static class Snapshot{String connected="test";}
 static Snapshot load(android.content.Context c,boolean refresh){ContractEnvironment.io();return new Snapshot();}
 static boolean connect(android.content.Context c,Network n,String p){ContractEnvironment.io();return true;}
 static boolean setEnabled(android.content.Context c,boolean b){ContractEnvironment.io();return true;}}
''',
PKG+'BluetoothBridge.java': '''package dev.hificontrol.n6launcher;final class BluetoothBridge {
 static boolean sinkMode(){ContractEnvironment.io();return false;}
 static boolean sinkMode(boolean sink,boolean enabled){ContractEnvironment.io();return true;}
 static boolean enabled(boolean enabled){ContractEnvironment.io();return true;}}''',
PKG+'UsbMassStorageBridge.java': '''package dev.hificontrol.n6launcher;final class UsbMassStorageBridge {
 static class Result{}static Result execute(android.content.Context c,String a){ContractEnvironment.io();return new Result();}
 static Result executeLegacy(android.content.Context c,String a){return execute(c,a);}}''',
PKG+'RootBridge.java': '''package dev.hificontrol.n6launcher;final class RootBridge {
 static String audio(String s,String v,boolean p){ContractEnvironment.io();return "ok";}}''',
PKG+'WheelIndicator.java': 'package dev.hificontrol.n6launcher;final class WheelIndicator{static int readMode(){ContractEnvironment.io();return 0;}}',
}
OUT.mkdir(parents=True,exist_ok=True)
for name,body in stubs.items():
 p=OUT/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body)
classes=OUT/'classes';classes.mkdir(exist_ok=True)
actual=['NavigationState','SavedMusicRepository','MediaLibraryCoordinator','DeviceSettingsController','CoverPreviewLoader']
cmd=['javac','-encoding','UTF-8','-d',str(classes)]+[str(p) for p in (OUT/'src').rglob('*.java')]+[str(SRC/(n+'.java')) for n in actual]+[str(ROOT/'tools/tests/ComponentContracts.java')]
subprocess.run(cmd,check=True,timeout=30)
subprocess.run(['java','-cp',str(classes),'dev.hificontrol.n6launcher.ComponentContracts'],check=True,timeout=30)
result={'host_contracts':'passed','actual_classes':actual,'android_io':'test doubles','device_test':False,'sqlite_and_decoder_tested':False}
(OUT/'result.json').write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps(result))
