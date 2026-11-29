package com.wanstu.cartograph.v4;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;
public final class PresentationFairnessTest {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        var feed=new PresentationChanges();
        var hot=new Key(10,0,0);var a=new Key(10,1,0);var b=new Key(10,2,0);var speculative=new Key(10,3,0);
        var wanted=List.of(hot,a,b,speculative);var urgent=List.of(hot,a,b);
        var work=new HashMap<Key,CompletableFuture<MapPresentationClient.Observation>>();
        var issued=new ArrayList<Key>();
        var client=MapPresentationClient.stamped(feed,k->{issued.add(k);var f=new CompletableFuture<MapPresentationClient.Observation>();work.put(k,f);return f;},8,1);
        client.tick(wanted,urgent);
        check(issued.equals(List.of(hot)),"first urgent priority");
        work.get(hot).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(hot,1),feed.sequence()));
        feed.changed(List.of(hot));client.tick(wanted,urgent);
        check(issued.equals(List.of(hot,a)),"hot stale read yields to other visible keys");
        work.get(a).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(a,2),feed.sequence()));
        feed.changed(List.of(hot,a));client.tick(wanted,urgent);
        check(issued.equals(List.of(hot,a,b)),"continually invalidated urgent set still progresses");
        work.get(b).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(b,3),feed.sequence()));
        client.tick(wanted,urgent);
        check(issued.equals(List.of(hot,a,b,hot))&&client.get(b)!=null,"oldest eligible retries first, cold visible page reaches cache");
        work.get(hot).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(hot,4),feed.sequence()));
        client.tick(wanted,urgent);
        check(issued.getLast().equals(a)&&client.get(hot)!=null,"second hot key retries before prefetch");
        work.get(a).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(a,5),feed.sequence()));
        client.tick(wanted,urgent);
        check(issued.getLast().equals(speculative)&&client.get(a)!=null,"prefetch after visible coverage");
        work.get(speculative).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(speculative,6),feed.sequence()));
        client.tick(urgent,urgent);
        check(client.metrics().offView()==1&&client.metrics().superseded()==2&&client.metrics().discarded()==3,"exact discard attribution");
        feed.changed(List.of(hot));client.tick(urgent,urgent);
        var old=feed.sequence();work.get(hot).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(hot,7),old));
        feed.reset();client.tick(urgent,urgent);
        check(client.metrics().lostHistory()==1,"history reset separately counted");
        client.close();
        var m=client.metrics();
        check(m.closedDiscarded()==1&&m.discarded()==m.offView()+m.superseded()+m.lostHistory()+m.closedDiscarded(),"complete discard accounting");
        System.out.println("PASS: fair urgent scheduling, no hot-page starvation, prefetch priority, complete discard attribution");
    }
}
