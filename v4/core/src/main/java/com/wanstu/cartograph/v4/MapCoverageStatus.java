package com.wanstu.cartograph.v4;

import java.util.*;
import java.util.function.Predicate;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;

/** Diagnostic counts for the requested view, not an estimate of known cells.
 * A preview may cover only part of a page. Old LOD draws are separate. */
public record MapCoverageStatus(int requested,int exact,int preview,int empty,int unresolved,int heldOther){
    public static MapCoverageStatus count(List<Key> wanted,Set<Key> exactDrawn,Set<Key> previewDrawn,Predicate<Key> knownEmpty){
        Set<Key> requested=new HashSet<>(wanted);
        int exact=0,preview=0,empty=0,unresolved=0,held=0;
        for(Key k:requested){
            if(exactDrawn.contains(k))exact++;
            else if(previewDrawn.contains(k))preview++;
            else if(knownEmpty.test(k))empty++;
            else unresolved++;
        }
        Set<Key> other=new HashSet<>(exactDrawn);other.addAll(previewDrawn);other.removeAll(requested);
        held=other.size();
        return new MapCoverageStatus(requested.size(),exact,preview,empty,unresolved,held);
    }
}
