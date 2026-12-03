package com.wanstu.cartograph.v4;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;
public final class MapCursorProbeTest {
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    public static void main(String[] args){
        var changes=new PresentationChanges();
        var requests=new ArrayList<Key>();
        var futures=new ArrayList<CompletableFuture<MapCursorProbe.Observation>>();
        var probe=new MapCursorProbe(changes,k->{requests.add(k);var f=new CompletableFuture<MapCursorProbe.Observation>();futures.add(f);return f;});
        var feature=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
        var e=Entry.leaf(feature,77,77,0,100,100,100);
        probe.update(-1,-1,0);probe.update(-2,-1,100_000_000);probe.update(-1,-1,200_000_000);
        check(requests.isEmpty(),"movement causes no IO");
        probe.update(-1,-1,500_000_000);
        check(requests.equals(List.of(new Key(0,-1,-1))),"single negative leaf read");
        futures.getFirst().complete(new MapCursorProbe.Observation(new Page(requests.getFirst(),1,Map.of(1023,e)),changes.sequence()));
        var d=probe.update(-1,-1,600_000_000);
        check(d!=null&&d.height()==77&&d.biome().equals("minecraft:plains"),"observed exact data");
        check(probe.update(-2,-1,610_000_000)==null&&requests.size()==1,"unknown neighbor is not guessed");
        changes.changed(List.of(requests.getFirst()));
        check(probe.update(-1,-1,1_700_000_000)==null,"changed page invalidated");
        probe.update(-1,-1,2_010_000_000);check(requests.size()==2,"bounded refresh");
        probe.update(32,32,2_020_000_000);check(futures.get(1).isCancelled(),"old page cancelled");
        probe.update(32,32,2_330_000_000L);check(requests.size()==3,"new page requested");
        probe.clear();check(futures.get(2).isCancelled(),"leave map cancels read");
        System.out.println("PASS: stationary dwell, negative coordinates, exact biome/height, unknown, invalidation, one in-flight cancellation");
    }
}
