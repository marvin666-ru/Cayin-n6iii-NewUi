package dev.hificontrol.n6launcher;

import android.content.Context;
import android.os.Handler;
import android.graphics.Bitmap;
import android.util.LruCache;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import static dev.hificontrol.n6launcher.NavigationState.*;

/** Tests ownership, ordering, cancellation and navigation without emulating SQLite or codecs. */
public final class ComponentContracts {
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static void await(BooleanSupplier done) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
        while (!done.getAsBoolean() && System.nanoTime()<deadline) { Handler.drain();Thread.sleep(2); }
        Handler.drain();require(done.getAsBoolean(),"Contract deadline");
    }
    private static LibraryIndex songs(int size) {
        ArrayList<LibraryStore.Song> rows=new ArrayList<>();
        for(int i=0;i<size;i++)rows.add(new LibraryStore.Song());
        return new LibraryIndex(rows,new HashMap<>());
    }
    private static void navigation() {
        NavigationState state=new NavigationState();require(state.page()==COLLECTION,"Default route");
        state.show(LIBRARY);state.rememberPlayerReturn(918);state.show(HOME);
        state.rememberPlayerReturn(0);state.show(QUEUE);state.rememberPlayerReturn(0);
        require(state.playerReturn().page()==LIBRARY && state.playerReturn().scroll()==918,"Player return overwritten");
        state.show(QUICK);state.pushSettingsParent();state.show(AUDIO);state.pushSettingsParent();state.show(PEQ);
        require(state.popSettingsParent()==AUDIO && state.popSettingsParent()==QUICK,"Settings order");
        state.beginMenu(APPS);state.show(APPS);require(state.isMenuDestination(),"Menu return");
        state.resetTransient();require(!state.isMenuDestination()&&!state.hasSettingsParent(),"Intent reset");
        require(state.playerReturn().scroll()==918,"Intent reset lost player return");
        require(NavigationState.entryPage("wifi",false,false)==WIFI,"Wi-Fi deep link");
        require(NavigationState.entryPage("bluetooth",false,false)==BLUETOOTH,"BT deep link");
        require(NavigationState.entryPage("peq",false,false)==PEQ,"PEQ deep link");
        require(NavigationState.entryPage(null,true,false)==APPS,"Apps entry");
        require(NavigationState.entryPage(null,false,true)==HOME,"Player entry");
        require(NavigationState.entryPage(null,false,false)==COLLECTION,"Home entry");
        System.out.println("PASS navigation: nested settings, menu, deep links, player return/scroll");
    }
    private static void saved() throws Exception {
        AtomicInteger updates=new AtomicInteger(),errors=new AtomicInteger(),done=new AtomicInteger();
        SavedMusicRepository repo=new SavedMusicRepository(new Context(),new Handler(),()->{
            require(Thread.currentThread()==ContractEnvironment.UI,"Snapshot delivered off UI");updates.incrementAndGet();
        },e->errors.incrementAndGet());
        await(repo::ready);
        for(int i=0;i<2;i++)repo.write(store->{
            if(store.contains(0,"same"))store.remove(0,"same");else store.add(0,"same","track");return null;
        },v->done.incrementAndGet(),e->errors.incrementAndGet());
        await(()->done.get()==2);require(!repo.contains(0,"same"),"Two ordered toggles did not cancel");
        repo.write(store->store.add(0,"error","bad"),v->{throw new AssertionError("Failure reported as success");},e->errors.incrementAndGet());
        repo.write(store->store.add(0,"valid","good"),v->done.incrementAndGet(),e->errors.incrementAndGet());
        await(()->done.get()==3);require(errors.get()==1&&repo.contains(0,"valid"),"Worker did not recover from failure");
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        repo.write(store->{entered.countDown();try{release.await();}catch(InterruptedException e){throw new AssertionError(e);}return store.add(0,"late","late");},
                v->{throw new AssertionError("Callback after repository close");},e->{throw new AssertionError(e);});
        require(entered.await(2,TimeUnit.SECONDS),"Write did not start");int before=updates.get();repo.close();release.countDown();
        require(SavedMusicStore.closed.await(2,TimeUnit.SECONDS),"Database was not closed after accepted write");
        Handler.drain();require(updates.get()==before,"Closed repository published snapshot");
        SavedMusicRepository reopened=new SavedMusicRepository(new Context(),new Handler(),()->{},error->{throw new AssertionError(error);});
        await(reopened::ready);require(reopened.contains(0,"late"),"Recreated screen missed accepted write");reopened.close();
        System.out.println("PASS saved music: off-UI IO, ordered writes, errors, close/drain, no late UI results");
    }
    private static void library() throws Exception {
        MediaLibraryCoordinator coordinator=new MediaLibraryCoordinator(new Context(),new Handler());
        AtomicInteger loaded=new AtomicInteger(),oldCallbacks=new AtomicInteger(),newCount=new AtomicInteger();
        coordinator.load(null,value->loaded.incrementAndGet(),error->{throw new AssertionError(error);});
        await(()->loaded.get()==1);
        coordinator.fill(songs(20),new MediaLibraryCoordinator.FillListener(){
            public void progress(int count,boolean finished){oldCallbacks.incrementAndGet();}
            public void metadataChanged(){oldCallbacks.incrementAndGet();}
        });
        // Keep UI callbacks queued until the old run is finished, then supersede it.
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
        while(TrackMetadataStore.processed.get()<20&&System.nanoTime()<deadline)Thread.sleep(2);
        require(TrackMetadataStore.processed.get()==20,"Old fill incomplete");
        coordinator.fill(songs(4),new MediaLibraryCoordinator.FillListener(){
            public void progress(int count,boolean finished){if(finished)newCount.set(count);}
            public void metadataChanged(){}
        });
        await(()->newCount.get()==4);
        require(oldCallbacks.get()==0,"Superseded fill delivered a stale result");
        require(TrackMetadataStore.max.get()<=4,"Too many scan workers");
        coordinator.load(null,value->{throw new AssertionError("Load callback after close");},error->{throw new AssertionError(error);});
        coordinator.close();Thread.sleep(20);Handler.drain();
        System.out.println("PASS library: off-UI reads, four-worker limit, generation cancellation, close guard");
    }
    private static void device() throws Exception {
        DeviceSettingsController controller=new DeviceSettingsController(new Context(),new Handler());
        AtomicInteger done=new AtomicInteger();controller.wifiEnabled(true,ok->{require(ok,"Wi-Fi result");done.incrementAndGet();});
        controller.audio("gain","low",false,result->{require(result.equals("ok"),"Audio result");done.incrementAndGet();});
        await(()->done.get()==2);
        CountDownLatch entered=new CountDownLatch(1);
        controller.execute(()->{entered.countDown();try{Thread.sleep(1000);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
        require(entered.await(2,TimeUnit.SECONDS),"Device worker did not start");
        controller.wifiEnabled(false,ok->{throw new AssertionError("Device callback after close");});
        controller.close();Thread.sleep(20);Handler.drain();
        System.out.println("PASS device: serialized off-UI operations and close suppresses queued results");
    }
    private static void previews() throws Exception {
        CountDownLatch entered=new CountDownLatch(2),release=new CountDownLatch(1);
        AtomicInteger delivered=new AtomicInteger(),active=new AtomicInteger(),max=new AtomicInteger();
        CoverPreviewLoader loader=new CoverPreviewLoader(new Handler(),new LruCache<>(10),new LruCache<>(10),key->false,(key,b)->{});
        List<CoverPreviewLoader.Source> targets=new ArrayList<>(),nearby=new ArrayList<>();
        for(int i=0;i<2;i++)targets.add(new CoverPreviewLoader.Source("target"+i,()->{
            int n=active.incrementAndGet();max.accumulateAndGet(n,Math::max);entered.countDown();
            try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}finally{active.decrementAndGet();}return new Bitmap();}));
        for(int i=0;i<20;i++)nearby.add(new CoverPreviewLoader.Source("warm"+i,Bitmap::new));
        loader.prepare(targets,nearby);require(entered.await(2,TimeUnit.SECONDS),"Preview workers did not start");
        java.lang.reflect.Field jobs=CoverPreviewLoader.class.getDeclaredField("jobs");jobs.setAccessible(true);
        require(((java.util.Map<?,?>)jobs.get(loader)).size()<=CoverPreviewLoader.MAX_JOBS,"Preview queue unbounded");
        require(loader.request(new CoverPreviewLoader.Source("visible",Bitmap::new),bitmap->delivered.incrementAndGet(),()->true),"Visible work could not replace speculative work");
        release.countDown();await(()->delivered.get()==1);require(max.get()<=2,"Preview worker limit");
        loader.close();require(!loader.request(new CoverPreviewLoader.Source("closed",Bitmap::new),b->{throw new AssertionError();},()->true),"Closed loader accepted work");
        Thread.sleep(20);Handler.drain();System.out.println("PASS previews: bounded queue, visible admission, worker limit and close");
    }
    public static void main(String[] args) throws Exception {
        require(Thread.currentThread()==ContractEnvironment.UI,"Test UI setup");
        navigation();saved();library();device();previews();
    }
}
