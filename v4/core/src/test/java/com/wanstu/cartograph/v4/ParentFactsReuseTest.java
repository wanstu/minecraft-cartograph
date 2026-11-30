package com.wanstu.cartograph.v4;

import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class ParentFactsReuseTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static Entry oracle(Entry a,Entry b,Entry c,Entry d){
        var values=new ArrayList<Aggregate>();
        for(Entry e:new Entry[]{a,b,c,d})if(e!=null)values.add(e.stats());
        var result=Aggregate.merge(values);
        return result==null?null:new Entry(result,null);
    }
    public static void main(String[] args){
        var f=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
        var a=Entry.leaf(f,70,68,0,1,2,3);
        var b=Entry.leaf(f,80,78,3,100,200,300);
        var cache=new DiskGeographicPyramid.ParentFacts();
        var flat=cache.merge(a,a,a,a);
        check(flat==cache.merge(a,a,a,a),"identity reuse");
        check(cache.merge(null,null,null,null)==null,"empty group");
        check(Objects.equals(flat,oracle(a,a,a,a)),"flat oracle");
        var pool=new ArrayList<Entry>(Arrays.asList(null,a,b));
        var random=new Random(20261130);
        for(int lod=1;lod<=10;lod++){
            var next=new ArrayList<Entry>();next.add(null);
            for(int i=0;i<2000;i++){
                Entry p=pool.get(random.nextInt(pool.size())),q=pool.get(random.nextInt(pool.size())),
                    r=pool.get(random.nextInt(pool.size())),s=pool.get(random.nextInt(pool.size()));
                Entry actual=cache.merge(p,q,r,s);
                check(Objects.equals(actual,oracle(p,q,r,s)),"exact LOD "+lod+" group "+i);
                next.add(actual);
            }
            pool=next;
        }
        System.out.println("PASS: 20000 exact parent merges L1-L10, repeated immutable identity, sparse coverage and cache collisions");
    }
}
