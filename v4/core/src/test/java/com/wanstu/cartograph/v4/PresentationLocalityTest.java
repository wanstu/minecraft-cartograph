package com.wanstu.cartograph.v4;
import java.util.*;
import java.util.concurrent.*;
import java.nio.file.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;
public final class PresentationLocalityTest {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args)throws Exception{
        var feed=new PresentationChanges();
        var local=new Key(0,-33,-1);var remote=new Key(0,100,100);
        var coarse=new Key(10,-1,-1);var otherCoarse=new Key(10,0,-1);
        var inFlight=new Key(4,-3,-1);
        var futures=new HashMap<Key,CompletableFuture<MapRaster>>();
        var c=new MapPresentationClient(feed,k->{var f=new CompletableFuture<MapRaster>();futures.put(k,f);return f;},8,5);
        var wanted=List.of(local,remote,coarse,otherCoarse,inFlight);
        c.tick(wanted);
        for(var k:wanted)if(!k.equals(inFlight))futures.get(k).complete(MapPresentationTest.raster(k,1));
        c.tick(wanted);
        var retained=c.get(remote);var retainedCoarse=c.get(otherCoarse);
        var prior=feed.sequence();
        feed.published(new RegionShard.Id(-2,-1));
        var delta=feed.since(prior);
        check(!delta.reset()&&delta.shards().size()==1&&delta.keys().size()==6,"bounded single shard event");
        for(int lod=0;lod<=10;lod++){
            int pageBlocks=32<<lod;
            int x=Math.floorDiv(-2048,pageBlocks),z=Math.floorDiv(-1024,pageBlocks);
            check(delta.affects(new Key(lod,x,z)),"negative shard overlap "+lod);
            check(!delta.affects(new Key(lod,1,1)),"remote unaffected "+lod);
        }
        futures.get(inFlight).complete(MapPresentationTest.raster(inFlight,1));
        c.tick(wanted);
        check(c.get(local)==null&&c.get(coarse)==null&&c.get(inFlight)==null,"affected resident and stale in-flight invalidated");
        check(c.get(remote)==retained&&c.get(otherCoarse)==retainedCoarse,"remote cached identities survive");
        for(var k:List.of(local,coarse,inFlight))futures.get(k).complete(MapPresentationTest.raster(k,2));
        c.tick(wanted);
        check(c.get(inFlight).generation()==2&&c.get(local).generation()==2,"new generation accepted");
        long requestCount=c.metrics().requests();
        for(int i=0;i<1000;i++){
            feed.published(new RegionShard.Id(1000+i,1000));
            c.tick(wanted);
        }
        check(c.metrics().requests()==requestCount&&c.get(remote)==retained,"1000 distant publications zero reloads");
        feed.reset();c.tick(wanted);check(c.get(remote)==null,"explicit reset remains conservative");
        c.close();

        var root=Files.createTempDirectory("cv4-locality-");
        try{
            var f=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
            var a=RegionPageStore.Entry.leaf(f,70,68,0,100,200,300);
            var b=RegionPageStore.Entry.leaf(f,71,69,0,100,200,300);
            var first=new RegionPageStore.Entry[256];Arrays.fill(first,a);
            var changed=new RegionPageStore.Entry[256];Arrays.fill(changed,b);
            var id=new RegionShard.Id(0,0);var world=new WorldGeography(root,2,32,8L*1024*1024,2L*1024*1024,feed);
            var packed=FreshRegionBuilder.Columns.fromEntries(first);
            world.buildFresh(id,(x,z)->(x==0||x==4)&&z==0?packed:null);
            var unchangedKey=new Key(0,2,0);
            var unchanged=world.read(unchangedKey);
            prior=feed.sequence();
            int writes=world.updateChunks(id,List.of(new DiskGeographicPyramid.ChunkSnapshot(0,0,changed),new DiskGeographicPyramid.ChunkSnapshot(4,0,first)));
            delta=feed.since(prior);
            check(writes>0&&delta.keys().size()==writes&&!delta.affects(unchangedKey),"only durable changed pages emitted");
            check(world.read(unchangedKey)==unchanged,"unchanged chunk in mixed batch keeps render token");
        }finally{ScaleTest.delete(root);}
        System.out.println("PASS: local fresh publication at all 11 LODs, stale completion rejection, 1000 distant publications zero reloads, exact mixed-batch invalidation");
    }
}
