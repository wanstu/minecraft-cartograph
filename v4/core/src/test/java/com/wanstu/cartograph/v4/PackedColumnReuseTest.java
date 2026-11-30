package com.wanstu.cartograph.v4;

import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Entry;

public final class PackedColumnReuseTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        var feature=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
        Entry first=Entry.leaf(feature,70,68,0,1,2,3);
        Entry[] expected=new Entry[256];
        Arrays.fill(expected,first);
        expected[8]=null;
        expected[17]=Entry.leaf(feature,71,68,0,1,2,3);
        expected[33]=Entry.leaf(feature,70,69,0,1,2,3);
        expected[49]=Entry.leaf(feature,70,68,1,1,2,3);
        expected[65]=Entry.leaf(feature,70,68,0,4,2,3);
        expected[81]=Entry.leaf(feature,70,68,0,1,4,3);
        expected[97]=Entry.leaf(feature,70,68,0,1,2,4);
        expected[113]=Entry.leaf(new FeatureDictionary.Feature("minecraft:andesite","minecraft:plains",FeatureDictionary.Terrain.ROCK),70,68,0,1,2,3);
        expected[129]=Entry.leaf(new FeatureDictionary.Feature("minecraft:stone","minecraft:forest",FeatureDictionary.Terrain.ROCK),70,68,0,1,2,3);
        expected[145]=Entry.leaf(new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.GRASS),70,68,0,1,2,3);
        var packed=FreshRegionBuilder.Columns.fromEntries(expected);
        Entry[] decoded=packed.toEntries();
        check(Arrays.equals(expected,decoded),"all channels exact");
        check(decoded[0]==decoded[7]&&decoded[8]==null&&decoded[7]==decoded[9],"identical fact reused across sparse gap");
        for(int i=17;i<=145;i+=16)check(decoded[i]!=decoded[i-1]&&decoded[i]!=decoded[i+1],"difference in channel at "+i);
        Set<Entry> unique=Collections.newSetFromMap(new IdentityHashMap<>());
        for(var entry:decoded)if(entry!=null)unique.add(entry);
        check(unique.size()==19,"only new exact runs allocate: "+unique.size());
        decoded[0]=null;
        check(Arrays.equals(expected,packed.toEntries()),"returned arrays independent");
        System.out.println("PASS: exact packed-column conversion; 255 nonempty columns, 19 immutable entries, all channels and nulls preserved");
    }
}
