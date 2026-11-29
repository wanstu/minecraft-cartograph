package com.wanstu.cartograph.v4;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;
public final class PresentationCoalescingTest{
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static MapPresentationClient.Observation observed(PresentationChanges feed,Key key,long generation){
        return new MapPresentationClient.Observation(MapPresentationTest.raster(key,generation),feed.sequence());
    }
    static long burst(int lod){
        var feed=new PresentationChanges();var clock=new AtomicLong();
        var key=new Key(lod,0,0);var plan=List.of(key);
        var futures=new ArrayDeque<CompletableFuture<MapPresentationClient.Observation>>();
        var client=MapPresentationClient.stamped(feed,k->{var f=new CompletableFuture<MapPresentationClient.Observation>();futures.add(f);return f;},8,1,clock::get);
        client.tick(plan);
        for(int i=1;i<=100;i++){
            clock.set(i*100_000_000L);
            if(!futures.isEmpty())futures.remove().complete(observed(feed,key,i));
            feed.changed(plan);
            client.tick(plan);
            check(client.get(key)==null,"never accept superseded observation");
        }
        long requests=client.metrics().requests();
        // Changes stop; a fixed cooldown must expire, then a fresh read arrives.
        for(int i=101;i<=110&&client.get(key)==null;i++){
            clock.set(i*100_000_000L);
            if(!futures.isEmpty())futures.remove().complete(observed(feed,key,i));
            client.tick(plan);
        }
        check(client.get(key)!=null&&client.metrics().coolingPages()==0,"settled page recovers within ten ticks");
        client.close();
        return requests;
    }
    public static void main(String[] args){
        long near=burst(6),far=burst(10);
        check(near==101&&far<25,"coarse burst coalescing without slowing fine pages: "+near+"/"+far);
        var feed=new PresentationChanges();var clock=new AtomicLong();
        var hot=new Key(10,0,0);var cold=new Key(10,1,0);var plan=List.of(hot,cold);
        var work=new HashMap<Key,CompletableFuture<MapPresentationClient.Observation>>();
        var client=MapPresentationClient.stamped(feed,k->{var f=new CompletableFuture<MapPresentationClient.Observation>();work.put(k,f);return f;},4,1,clock::get);
        client.tick(plan);
        work.get(hot).complete(observed(feed,hot,1));feed.changed(List.of(hot));client.tick(plan);
        work.get(cold).complete(observed(feed,cold,2));client.tick(plan);
        check(client.get(cold)!=null,"other visible page not starved");
        work.get(hot).complete(observed(feed,hot,3));feed.changed(List.of(hot));client.tick(plan);
        check(client.metrics().pending()==0&&client.metrics().coolingPages()==1,"two misses trigger fixed delay");
        for(int i=1;i<8;i++){clock.set(i*100_000_000L);feed.changed(List.of(hot));client.tick(plan);check(client.metrics().pending()==0,"no retry before fixed deadline");}
        clock.set(750_000_000L);client.tick(plan);
        check(client.metrics().pending()==1,"continued updates do not extend deadline");
        work.get(hot).complete(observed(feed,hot,4));client.tick(plan);
        check(client.get(hot)!=null&&client.get(cold)!=null&&client.metrics().coalescedRetries()==1,"fresh accepted and cooldown cleared");
        client.close();
        System.out.println("PASS: deterministic 100-update burst, fine requests="+near+", coarse requests="+far+"; fixed deadline, fresh recovery and cold-page progress");
    }
}
