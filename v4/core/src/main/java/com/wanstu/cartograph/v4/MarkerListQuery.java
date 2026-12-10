package com.wanstu.cartograph.v4;

import java.util.*;
import com.wanstu.cartograph.v4.MarkerStore.Marker;

/** Pure list filtering; never changes the stored marker order. */
public final class MarkerListQuery {
    public enum Sort { STORED, NAME, DISTANCE }
    private MarkerListQuery(){}
    public static List<Marker> filter(List<Marker> source,String category,String query,Sort sort,double x,double z){
        String needle=query.strip().toLowerCase(Locale.ROOT);
        var result=new ArrayList<Marker>();
        for(var marker:source){
            if(category!=null&&!category.equals(marker.categoryId()))continue;
            if(!needle.isEmpty()&&!marker.name().toLowerCase(Locale.ROOT).contains(needle)&&
                !marker.description().toLowerCase(Locale.ROOT).contains(needle)&&
                !(marker.x()+", "+marker.y()+", "+marker.z()).contains(needle)&&
                !(marker.x()+" "+marker.y()+" "+marker.z()).contains(needle))continue;
            result.add(marker);
        }
        switch(sort){
            case NAME->result.sort(Comparator.comparing(Marker::name,String.CASE_INSENSITIVE_ORDER).thenComparing(Marker::id));
            case DISTANCE->result.sort(Comparator.comparingDouble((Marker m)->Math.hypot(m.x()-x,m.z()-z)).thenComparing(Marker::id));
            case STORED->{}
        }
        return List.copyOf(result);
    }
}
