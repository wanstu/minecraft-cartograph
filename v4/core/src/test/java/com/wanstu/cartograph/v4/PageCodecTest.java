package com.wanstu.cartograph.v4;

import java.io.IOException;
import java.util.Map;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class PageCodecTest {
    private static void check(boolean condition,String label){
        if(!condition)throw new AssertionError(label);
    }
    public static void main(String[] args)throws Exception{
        // Full-width unsigned counters/sums: exact at the width transitions and L10.
        for(int lod=1;lod<=10;lod++){
            long count=1L<<(2*lod);
            long[] hist=new long[FeatureDictionary.Terrain.values().length];
            hist[0]=count;
            var aggregate=new Aggregate(count,count,count,-2147483647L*count,
                2147483647L*count,65535L*count,65534L*count,32768L*count,
                count,65535L*count,Integer.MAX_VALUE,Integer.MAX_VALUE,hist);
            var key=new Key(lod,-3,5);
            var page=new Page(key,7,Map.of(1023,new Entry(aggregate,null)));
            byte[] encoded=RegionPageStore.encode(page);
            check(page.equals(RegionPageStore.decode(encoded,key)),"full LOD "+lod);
            check(java.util.Arrays.equals(encoded,RegionPageStore.encode(page)),"deterministic codec");
            byte[] truncated=java.util.Arrays.copyOf(encoded,encoded.length-1);
            try{RegionPageStore.decode(truncated,key);throw new AssertionError("accepted truncated payload");}
            catch(IOException expected){}
        }
        var feature=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
        var key=new Key(0,0,0);
        var page=new Page(key,1,Map.of(0,Entry.leaf(feature,Integer.MAX_VALUE,Integer.MIN_VALUE,65535,65535,32768,0)));
        check(page.equals(RegionPageStore.decode(RegionPageStore.encode(page),key)),"leaf extremes");
        for(int lod=0;lod<=10;lod++){
            var dense=new java.util.HashMap<Integer,Entry>();
            long capacity=1L<<(2*lod);
            for(int i=0;i<1024;i++){
                int value=(i*131)&65535;
                if(lod==0)dense.put(i,Entry.leaf(feature,i-512,i-513,i%13,value,65535-value,i));
                else{
                    long[] hist=new long[FeatureDictionary.Terrain.values().length];hist[0]=capacity;
                    dense.put(i,new Entry(new Aggregate(capacity,capacity,capacity,
                        (i-512L)*capacity,(i-513L)*capacity,value*capacity,(65535L-value)*capacity,i*capacity,
                        capacity,capacity*6,i-513,i-513,hist),null));
                }
            }
            var denseKey=new Key(lod,-2,3);
            var densePage=new Page(denseKey,9,dense);
            check(densePage.equals(RegionPageStore.decode(RegionPageStore.encode(densePage),denseKey)),"dense page "+lod);
            dense.remove(511);
            var sparsePage=new Page(denseKey,10,dense);
            check(sparsePage.equals(RegionPageStore.decode(RegionPageStore.encode(sparsePage),denseKey)),"sparse transition "+lod);
            // Exact repeated records share immutable objects; changes in any
            // channel and sparse slot identities must remain independent.
            var repeated=new java.util.HashMap<Integer,Entry>();
            Entry first=dense.get(0),other=dense.get(1);
            for(int i=0;i<1024;i++)repeated.put(i,i==512?other:first);
            var repeatedPage=new Page(denseKey,11,repeated);
            var decoded=RegionPageStore.decode(RegionPageStore.encode(repeatedPage),denseKey);
            check(decoded.equals(repeatedPage),"repeated exact page "+lod);
            check(decoded.entryAt(0)==decoded.entryAt(511)&&decoded.entryAt(512)!=decoded.entryAt(511)
                &&decoded.entryAt(513)==decoded.entryAt(1023),"exact immutable record reuse "+lod);
            repeated.remove(256);
            var repeatedSparse=new Page(denseKey,12,repeated);
            decoded=RegionPageStore.decode(RegionPageStore.encode(repeatedSparse),denseKey);
            check(decoded.equals(repeatedSparse)&&decoded.entryAt(256)==null
                &&decoded.entryAt(255)==decoded.entryAt(257),"sparse exact record reuse "+lod);

        }        System.out.println("PASS: exact unsigned widths, all LODs, dense/sparse transitions, extreme leaf, deterministic codec and truncated payload rejection");
    }
}
