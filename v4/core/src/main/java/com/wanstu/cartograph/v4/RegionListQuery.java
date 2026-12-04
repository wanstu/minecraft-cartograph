package com.wanstu.cartograph.v4;
import java.util.*;

/** Manager-only search and deterministic sorting; never mutates stored order. */
public final class RegionListQuery {
    public enum Sort { NAME, AREA, STORED }
    private RegionListQuery(){}
    public static List<NamedRegion> filter(List<NamedRegion> source,String search,Sort sort){
        String q=Objects.requireNonNull(search).strip().toLowerCase(Locale.ROOT);
        var result=new ArrayList<NamedRegion>();
        for(var r:source)if(q.isEmpty()||(r.name()+" "+r.description()).toLowerCase(Locale.ROOT).contains(q))result.add(r);
        switch(sort){
            case NAME->result.sort(Comparator.comparing(NamedRegion::name,String.CASE_INSENSITIVE_ORDER).thenComparing(NamedRegion::id));
            case AREA->result.sort(Comparator.comparingLong(NamedRegion::area).reversed().thenComparing(NamedRegion::id));
            case STORED->{ /* Preserve snapshot order (active creation order or trash deletion order). */ }
        }
        return List.copyOf(result);
    }
}
