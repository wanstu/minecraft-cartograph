package com.wanstu.cartograph.v4;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;

public final class MapOpeningWarmupTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args){
        var feed=new PresentationChanges();
        var keys=MapViewport.plan(0,0,1,900,540,384).keys();
        var plans=new AtomicInteger();
        var requests=new AtomicInteger();
        var client=MapPresentationClient.stamped(feed,k->{
            requests.incrementAndGet();
            return CompletableFuture.completedFuture(new MapPresentationClient.Observation(
                MapPresentationTest.raster(k,requests.get()),feed.sequence()));
        },512,4);
        var warm=new MapOpeningWarmup();
        for(int i=0;i<50;i++)warm.tick(client,()->{plans.incrementAndGet();return keys;},false);
        check(requests.get()==0&&plans.get()==0,"busy IO does not admit hidden reads");
        for(int i=0;i<40;i++)warm.tick(client,()->{plans.incrementAndGet();return keys;},true);
        check(warm.finished()&&plans.get()==1&&requests.get()<=24,"bounded one-shot plan");
        int before=requests.get();
        for(int i=0;i<80;i++)warm.tick(client,()->keys,true);
        check(requests.get()==before,"no permanent hidden polling");
        Key first=keys.getFirst();
        var prior=client.get(first);check(prior!=null,"first visible page already available");
        client.tick(MapTileCoverage.requests(keys,keys.size()+64,false));
        check(client.get(first)==prior,"real opening reuses warmed page");
        feed.changed(List.of(first));
        client.tick(List.of(first));client.tick(List.of(first));
        check(client.get(first)!=null&&client.get(first)!=prior,"warm cache respects invalidation");
        client.close();
        var pending=new HashMap<Key,CompletableFuture<MapPresentationClient.Observation>>();
        var delayed=MapPresentationClient.stamped(new PresentationChanges(),k->{
            var f=new CompletableFuture<MapPresentationClient.Observation>();pending.put(k,f);return f;
        },512,4);
        var timeout=new MapOpeningWarmup();
        for(int i=0;i<40;i++)timeout.tick(delayed,()->keys,true);
        check(timeout.finished()&&pending.size()==4&&pending.values().stream().allMatch(Future::isCancelled),"deadline releases stalled hidden reads");
        delayed.close();
        var early=new MapOpeningWarmup();
        var handoff=MapPresentationClient.stamped(new PresentationChanges(),k->{
            var f=new CompletableFuture<MapPresentationClient.Observation>();pending.put(k,f);return f;
        },512,4);
        early.tick(handoff,()->keys,true);
        var overlapping=pending.get(first);
        early.opened();handoff.tick(MapTileCoverage.requests(keys,keys.size()+64,false));
        check(overlapping!=null&&!overlapping.isCancelled(),"real open keeps matching in-flight request");
        handoff.close();
        System.out.println("PASS: bounded one-shot prewarm; busy queue skip; resident reuse and invalidation; timeout; opening handoff");
    }
}
