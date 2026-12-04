package com.wanstu.cartograph.v4;
import java.util.*;
public final class RegionListQueryTest{
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        var a=NamedRegion.between(UUID.randomUUID(),0,0,5,5,"Zeta","港口",0xffcc55);
        var b=NamedRegion.between(UUID.randomUUID(),0,0,20,20,"Alpha","河流",0x88ccff);
        var c=NamedRegion.between(UUID.randomUUID(),1,1,2,2,"港区","港口",0xffcc55);
        var list=List.of(a,c,b);
        check(RegionListQuery.filter(list," 港口 ",RegionListQuery.Sort.STORED).equals(List.of(a,c)),"Unicode description query");
        check(RegionListQuery.filter(list,"ALPHA",RegionListQuery.Sort.NAME).equals(List.of(b)),"case insensitive name");
        check(RegionListQuery.filter(list,"",RegionListQuery.Sort.AREA).equals(List.of(b,a,c)),"area descending");
        check(RegionListQuery.filter(list,"",RegionListQuery.Sort.STORED).equals(list),"stored order");
        check(RegionListQuery.filter(list,"",RegionListQuery.Sort.NAME).equals(List.of(b,a,c)),"name sorting");
        check(RegionListQuery.filter(list,"not found",RegionListQuery.Sort.NAME).isEmpty(),"no results");
        check(list.equals(List.of(a,c,b)),"source unchanged");
        check(NamedRegion.select(list,1.5,1.5)==c,"smallest overlapping area");
        System.out.println("PASS: Unicode region search, three sorting modes, immutable source and overlap selection");
    }
}
