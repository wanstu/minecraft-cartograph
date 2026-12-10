package com.wanstu.cartograph.v4;
import java.util.*;
import com.wanstu.cartograph.v4.MarkerStore.*;
public final class MarkerListQueryTest {
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args){
        var a=new Marker(new UUID(0,1),10,64,-20,"中央车站","Rail hub",Icon.TRAIN,0xffffff,Category.TRANSPORT);
        var b=new Marker(new UUID(0,2),-5,70,1,"Alpha","北部矿区",Icon.MINE,0xffffff,Category.RESOURCE);
        var c=new Marker(new UUID(0,3),1,64,1,"Harbor","Port",Icon.PORT,0xffffff,Category.TRANSPORT);
        var src=List.of(a,b,c);
        check(MarkerListQuery.filter(src,null,"",MarkerListQuery.Sort.STORED,0,0).equals(src),"stored");
        check(MarkerListQuery.filter(src,null,"rail HUB",MarkerListQuery.Sort.STORED,0,0).equals(List.of(a)),"description case");
        check(MarkerListQuery.filter(src,null,"矿区",MarkerListQuery.Sort.STORED,0,0).equals(List.of(b)),"CJK");
        check(MarkerListQuery.filter(src,null,"-5 70 1",MarkerListQuery.Sort.STORED,0,0).equals(List.of(b)),"coordinates");
        check(MarkerListQuery.filter(src,null,"10, 64, -20",MarkerListQuery.Sort.STORED,0,0).equals(List.of(a)),"comma coordinates");
        check(MarkerListQuery.filter(src,MarkerStore.builtinId(Category.TRANSPORT),"harbor",MarkerListQuery.Sort.NAME,0,0).equals(List.of(c)),"combined");
        check(MarkerListQuery.filter(src,MarkerStore.builtinId(Category.RESOURCE),"harbor",MarkerListQuery.Sort.NAME,0,0).isEmpty(),"category mismatch");
        check(MarkerListQuery.filter(src,null,"",MarkerListQuery.Sort.NAME,0,0).equals(List.of(b,c,a)),"name");
        check(MarkerListQuery.filter(src,null,"",MarkerListQuery.Sort.DISTANCE,0,0).equals(List.of(c,b,a)),"distance");
        check(MarkerListQuery.filter(src,null,"",MarkerListQuery.Sort.DISTANCE,10,-20).getFirst().equals(a),"distance origin");
        check(src.equals(List.of(a,b,c)),"unchanged source");
        System.out.println("PASS marker query and sort (11 checks)");
    }
}
