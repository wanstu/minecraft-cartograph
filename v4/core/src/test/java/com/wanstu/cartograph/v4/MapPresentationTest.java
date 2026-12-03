package com.wanstu.cartograph.v4;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;
public final class MapPresentationTest {
    static void check(boolean value,String msg){if(!value)throw new AssertionError(msg);}
    static MapRaster raster(Key key,long generation){
        var feature=new FeatureDictionary.Feature("minecraft:grass_block","minecraft:plains",FeatureDictionary.Terrain.GRASS);
        var leaf=Entry.leaf(feature,72,70,0,65535,0,0);
        Entry sample=key.lod()==0?leaf:new Entry(leaf.stats(),null);
        return MapRaster.build(new WorldGeography.RenderPage(generation,new Page(key,generation,Map.of(0,sample))));
    }
    public static void main(String[] args){
        var plan=MapViewport.plan(-17,-35,0.25,1920,1080,384);
        check(plan.keys().size()<=384&&plan.keys().stream().anyMatch(k->k.x()<0&&k.z()<0),"negative world view");
        var a=new Key(0,-1,0);var b=new Key(0,0,0);var c=new Key(0,1,0);
        var feed=new PresentationChanges();
        Map<Key,CompletableFuture<MapRaster>> work=new HashMap<>();
        var client=new MapPresentationClient(feed,k->{var f=new CompletableFuture<MapRaster>();work.put(k,f);return f;},8,2);
        client.tick(List.of(a,b,c));check(client.metrics().pending()==2,"bounded requests");
        work.get(a).complete(raster(a,1));work.get(b).complete(raster(b,2));
        client.tick(List.of(a,b,c));check(client.get(a)!=null&&client.get(b)!=null,"nonblocking arrivals");
        var first=client.get(a);long requests=client.metrics().requests();
        check(first.argb(MapRaster.Style.SATELLITE_MODERN,0)==0xffff0000,"linear RGB");
        check(first.argb(MapRaster.Style.HAND_MODERN,0)!=first.argb(MapRaster.Style.SATELLITE_MODERN,0),"independent hand presentation");
        check(first.coverage(1)==0&&first.argb(MapRaster.Style.HAND_ANCIENT,1)==0&&Float.isNaN(first.surface(1)),"unknown transparent");
        check(first.surface(0)==72&&first.ground(0)==70,"height channels");
        check(raster(new Key(3,0,0),1).coverage(0)==4,"partial coverage");
        for(int lod=0;lod<=10;lod++){
            var sparse=raster(new Key(lod,-1,0),1);
            int actual=(int)Math.max(1,(255+(1L<<(2*lod))/2)/(1L<<(2*lod)));
            check(sparse.coverage(0)==actual,"overview preserves true coverage");
            for(var style:MapRaster.Style.values()){
                check((sparse.argb(style,0)>>>24)==(lod>=7?Math.max(96,actual):actual),"visible sparse overview");
                check(sparse.argb(style,1)==0&&sparse.coverage(1)==0,"overview never colors unknown cells");
            }
            check(sparse.completeSurface(0)==(lod==0),"overview never promotes completeness");
        }
        for(int i=0;i<1000;i++)client.tick(List.of(a,b));
        check(client.get(a)==first&&client.metrics().requests()==requests,"warm idle no requests");
        // C was off-view and its obsolete observation was cancelled. Reenter
        // before the mutation to exercise stale-response rejection separately.
        client.tick(List.of(a,b,c));
        feed.changed(List.of(c));
        work.get(c).complete(raster(c,3));
        client.tick(List.of(a,b,c));check(client.get(c)==null&&client.get(a)==first,"stale in-flight rejected");
        work.get(c).complete(raster(c,4));client.tick(List.of(a,b,c));check(client.get(c).generation()==4,"fresh response");
        feed.changed(List.of(b));client.tick(List.of(a,b,c));check(client.get(b)==null&&client.get(a)==first,"local invalidation");
        work.get(b).complete(raster(b,5));client.tick(List.of(a,b,c));
        client.tick(List.of(c));client.tick(List.of(a,b,c));check(client.get(a)==first,"pan away and back reuse");
        long before=feed.sequence();for(int i=0;i<9000;i++)feed.changed(List.of(c));
        check(feed.since(before).reset(),"bounded journal overflow resets");
        client.tick(List.of(a));check(client.get(a)==null,"reset evicts stale cache");
        var small=new MapPresentationClient(new PresentationChanges(),k->CompletableFuture.completedFuture(raster(k,k.x()+10)),2,1);
        small.tick(List.of(a));small.tick(List.of(a));small.tick(List.of(b));small.tick(List.of(b));
        for(int i=0;i<1000;i++){check(small.get(a)!=null,"inspection");}
        small.tick(List.of(b,c));small.tick(List.of(b,c));
        check(small.get(a)==null&&small.get(b)!=null&&small.get(c)!=null,"inspection never promotes offscreen CPU page");
        // A fully resident stable plan can skip all LRU touches and request scans.
        var stableFeed=new PresentationChanges();
        var stable=new MapPresentationClient(stableFeed,k->CompletableFuture.completedFuture(raster(k,k.x()+20)),3,2);
        var mutable=new ArrayList<>(List.of(a,b));
        var urgent=new ArrayList<>(List.of(a));
        stable.tick(mutable,urgent);stable.tick(mutable,urgent);
        long stableRequests=stable.metrics().requests(), skipped=stable.settledFrames();
        for(int i=0;i<1000;i++)stable.tick(mutable,urgent);
        check(stable.settledFrames()-skipped==1000&&stable.metrics().requests()==stableRequests,"settled frames skip repeated residency scans");
        // A mutated caller list must be treated as a new plan even with identical object identity.
        mutable.set(1,c);stable.tick(mutable,urgent);
        check(stable.metrics().pending()==1,"in-place plan mutation discovered");
        stable.tick(mutable,urgent);
        check(stable.get(c)!=null,"mutated plan loaded");
        urgent.set(0,b);
        try{stable.tick(mutable,urgent);throw new AssertionError("mutated invalid urgent");}
        catch(IllegalArgumentException expected){}
        urgent.set(0,a);
        stable.tick(mutable,urgent);
        // A real geographic invalidation must resume asynchronous work immediately.
        stableFeed.changed(List.of(c));stable.tick(mutable,urgent);
        check(stable.get(c)==null&&stable.metrics().pending()==1,"settled invalidation resumes request");
        stable.tick(mutable,urgent);check(stable.get(c)!=null,"settled refresh accepted");
        stable.close();
        System.out.println("PASS: 1000 settled frames skip residency scans; mutable plans and invalidation verified");
        // Camera jumps preempt obsolete incomplete reads immediately. A shared
        // requested page stays in flight, and the new view starts in this frame.
        var panFeed=new PresentationChanges();
        Map<Key,CompletableFuture<MapPresentationClient.Observation>> panWork=new HashMap<>();
        var pan=MapPresentationClient.stamped(panFeed,k->{
            var f=new CompletableFuture<MapPresentationClient.Observation>();panWork.put(k,f);return f;
        },8,2);
        pan.tick(List.of(a,b));
        var oldA=panWork.get(a);var sharedB=panWork.get(b);
        pan.tick(List.of(b,c));
        check(oldA.isCancelled()&&!sharedB.isCancelled()&&panWork.containsKey(c)&&pan.metrics().pending()==2,
            "new view immediately replaces obsolete read and retains overlapping request");
        check(pan.metrics().offView()==1&&pan.metrics().discarded()==1,"off-view cancellation counted");
        sharedB.complete(new MapPresentationClient.Observation(raster(b,7),0));
        panWork.get(c).complete(new MapPresentationClient.Observation(raster(c,8),0));
        pan.tick(List.of(b,c));
        check(pan.get(b).generation()==7&&pan.get(c).generation()==8,"new view correct");
        var keepB=pan.get(b);pan.tick(List.of(a,b));
        check(panWork.get(a)!=oldA&&pan.get(b)==keepB,"return requests cancelled page only");
        panWork.get(a).complete(new MapPresentationClient.Observation(raster(a,9),0));
        pan.tick(List.of(a,b));check(pan.get(a).generation()==9,"return completes");
        pan.close();
        // Hidden maps retain valid observations but cancel unfinished read work.
        var hiddenFeed=new PresentationChanges();
        Map<Key,CompletableFuture<MapPresentationClient.Observation>> hiddenWork=new HashMap<>();
        var hidden=MapPresentationClient.stamped(hiddenFeed,k->{
            var f=new CompletableFuture<MapPresentationClient.Observation>();hiddenWork.put(k,f);return f;
        },4,2);
        hidden.tick(List.of(a,b,c));
        hiddenWork.get(a).complete(new MapPresentationClient.Observation(raster(a,1),0));
        hidden.tick(List.of(a,b,c));
        var saved=hidden.get(a);
        var obsolete=hiddenWork.get(b);
        hiddenWork.get(c).complete(new MapPresentationClient.Observation(raster(c,2),0));
        hidden.suspend();hidden.suspend();
        check(obsolete.isCancelled()&&hidden.metrics().pending()==1&&hidden.get(a)==saved,"hidden retains cache and completed observation only");
        long hiddenRequests=hidden.metrics().requests();
        hiddenFeed.changed(List.of(c));
        hidden.tick(List.of(a,b,c));
        check(hidden.get(a)==saved&&hidden.get(c)==null&&hidden.metrics().requests()==hiddenRequests+2,"resume refreshes cancelled and stale reads");
        hiddenWork.get(b).complete(new MapPresentationClient.Observation(raster(b,3),hiddenFeed.sequence()));
        hiddenWork.get(c).complete(new MapPresentationClient.Observation(raster(c,4),hiddenFeed.sequence()));
        hidden.tick(List.of(a,b,c));
        check(hidden.get(b)!=null&&hidden.get(c).generation()==4,"resume completes");
        hidden.suspend();hidden.tick(List.of(a,b,c));
        check(hidden.metrics().requests()==hiddenRequests+2&&hidden.get(a)==saved,"warm reopening no reread");
        hidden.close();
        // Repeated session close must drop resident data and pending references
        // even if an asynchronous read completes after release.
        for(int i=0;i<1000;i++){
            var late=new CompletableFuture<MapRaster>();
            var closing=new MapPresentationClient(new PresentationChanges(),k->k.equals(a)?CompletableFuture.completedFuture(raster(a,1)):late,2,2);
            closing.tick(List.of(a,b));closing.tick(List.of(a,b));
            check(closing.metrics().resident()==1&&closing.metrics().pending()==1,"close fixture");
            closing.close();closing.close();
            check(closing.metrics().resident()==0&&closing.metrics().pending()==0&&closing.get(a)==null,"released presentation");
            late.complete(raster(b,2));
            check(closing.get(b)==null&&closing.metrics().resident()==0,"late result not retained");
            try{closing.tick(List.of(a));throw new AssertionError("closed presentation reused");}catch(IllegalStateException expected){}
        }
        var water=new FeatureDictionary.Feature("minecraft:water[level=0]","minecraft:ocean",FeatureDictionary.Terrain.WATER);
        var shallow=Entry.leaf(water,62,61,1,20000,30000,65535);
        var deep=Entry.leaf(water,62,42,20,20000,30000,65535);
        var wet=MapRaster.build(new WorldGeography.RenderPage(20,new Page(a,20,Map.of(0,shallow,1,deep))));
        for(var style:MapRaster.Style.values()){
            check((wet.argb(style,1)&255)<(wet.argb(style,0)&255),"observed water depth darker in every style");
            check(wet.coverage(0)==255&&wet.coverage(1)==255,"depth does not change coverage");
        }
        System.out.println("PASS: bounded view, independent palettes/height/coverage, async cap, 1000 idle frames no requests, stale completion, local invalidation, pan reuse and journal overflow");
    }
}
