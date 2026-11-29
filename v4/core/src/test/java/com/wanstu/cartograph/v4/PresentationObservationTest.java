package com.wanstu.cartograph.v4;
import java.util.*;
import java.util.concurrent.*;
import java.nio.file.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;
public final class PresentationObservationTest{
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args)throws Exception{
        var feed=new PresentationChanges();
        Key a=new Key(10,0,0),b=new Key(10,-1,-1);
        var wanted=List.of(a,b);
        var work=new HashMap<Key,CompletableFuture<MapPresentationClient.Observation>>();
        var client=MapPresentationClient.stamped(feed,k->{var f=new CompletableFuture<MapPresentationClient.Observation>();work.put(k,f);return f;},8,2);
        client.tick(wanted);
        feed.changed(List.of(a));client.tick(wanted); // queued read has not executed
        feed.published(new RegionShard.Id(1,1));
        work.get(a).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(a,1),feed.sequence()));
        work.get(b).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(b,1),0));
        client.tick(wanted);
        check(client.metrics().requests()==2&&client.metrics().accepted()==2&&client.metrics().discarded()==0,"pre-read changes accepted; unrelated old read accepted");
        for(int i=0;i<1000;i++){
            feed.changed(List.of(a));client.tick(wanted);
            feed.changed(List.of(a));client.tick(wanted);
            feed.published(new RegionShard.Id(2,2));
            work.get(a).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(a,i+2),feed.sequence()));
            client.tick(wanted);
            check(client.get(a)!=null&&client.get(b)!=null,"progress during repeated pre-read changes");
        }
        check(client.metrics().requests()==1002&&client.metrics().discarded()==0,"1000 refreshes without needless retry");
        feed.changed(List.of(a));client.tick(wanted);
        work.get(a).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(a,2000),feed.sequence()));
        feed.changed(List.of(a));client.tick(wanted);
        check(client.get(a)==null&&client.metrics().discarded()==1,"post-read update rejected");
        var old=feed.sequence();for(int i=0;i<9000;i++)feed.changed(List.of(b));
        work.get(a).complete(new MapPresentationClient.Observation(MapPresentationTest.raster(a,2001),old));
        client.tick(wanted);check(client.get(a)==null&&client.metrics().discarded()==2,"overflow rejects unprovable observation");
        work.get(a).cancel(false);client.tick(wanted);check(client.metrics().failures()==1,"cancelled read not a render exception");
        client.close();

        Path root=Files.createTempDirectory("cv4-observation-");
        try{
            var f=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
            var columns=new RegionPageStore.Entry[256];Arrays.fill(columns,RegionPageStore.Entry.leaf(f,72,70,0,100,200,300));
            var io=new WorldIoService(root,1,16);
            try{
                var key=new Key(0,0,0);String dim="minecraft:overworld";
                var journal=io.presentationChanges(dim);long before=journal.sequence();
                var write=io.write(dim,0,0,columns);
                var read=io.rasterObservation(dim,key);
                write.get(15,TimeUnit.SECONDS);
                var obs=read.get(15,TimeUnit.SECONDS);
                check(obs.sequence()>before&&obs.raster().surface(0)==72&&!journal.since(obs.sequence()).affects(key),"IO-owner read stamped after queued write");
                Arrays.fill(columns,RegionPageStore.Entry.leaf(f,80,78,0,100,200,300));
                io.write(dim,0,0,columns).get(15,TimeUnit.SECONDS);
                check(journal.since(obs.sequence()).affects(key),"later durable write invalidates observation");
            }finally{io.close(15,TimeUnit.SECONDS);}
        }finally{ScaleTest.delete(root);}
        System.out.println("PASS: stamped queued reads, 1000 coarse refreshes without stale retry, post-read/overflow rejection, cancellation, real IO-owner stamping");
    }
}
