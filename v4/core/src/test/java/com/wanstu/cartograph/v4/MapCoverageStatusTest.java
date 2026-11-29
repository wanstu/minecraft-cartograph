package com.wanstu.cartograph.v4;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;
public final class MapCoverageStatusTest{
    public static void main(String[] args){
        Key a=new Key(2,0,0),b=new Key(2,1,0),c=new Key(2,2,0),d=new Key(2,3,0),old=new Key(3,0,0);
        var status=MapCoverageStatus.count(List.of(a,b,c,d),Set.of(a,old),Set.of(a,b,old),Set.of(c)::contains);
        if(!status.equals(new MapCoverageStatus(4,1,1,1,1,1)))throw new AssertionError(status);
        var empty=MapCoverageStatus.count(List.of(a,a,b),Set.of(),Set.of(),Set.of(a,b)::contains);
        if(!empty.equals(new MapCoverageStatus(2,0,0,2,0,0)))throw new AssertionError(empty);
        var noAtlas=MapCoverageStatus.count(List.of(a,b),Set.of(),Set.of(),k->false);
        if(noAtlas.unresolved()!=2||noAtlas.exact()!=0)throw new AssertionError(noAtlas);
        System.out.println("PASS: exact/partial preview/known empty/unresolved partition and held old-plan distinction");
    }
}
