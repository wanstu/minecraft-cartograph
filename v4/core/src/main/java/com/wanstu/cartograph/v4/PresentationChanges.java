package com.wanstu.cartograph.v4;

import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;

/** Bounded per-dimension invalidation journal. A lagging reader receives a reset, never a false hit. */
public final class PresentationChanges {
    private static final int LIMIT=8192;
    private record Event(long sequence,Key key,RegionShard.Id shard){}
    public record Delta(long sequence,boolean reset,Set<Key> keys,Set<RegionShard.Id> shards){
        public Delta{keys=Set.copyOf(keys);shards=Set.copyOf(shards);}
        /** Coarse ancestors are expanded into keys; fine pages belong to one shard. */
        public boolean affects(Key key){
            return reset||keys.contains(key)||key.lod()<5&&!shards.isEmpty()&&
                shards.contains(new RegionShard.Id(Math.floorDiv(key.x(),1<<(5-key.lod())),
                    Math.floorDiv(key.z(),1<<(5-key.lod()))));
        }
    }
    private final ArrayDeque<Event> events=new ArrayDeque<>();
    private long sequence,floor;
    synchronized void changed(Collection<Key> keys){
        for(Key key:keys){
            append(key,null);
        }
    }
    /** One event for a full newly published shard, independent of chunk count. */
    synchronized void published(RegionShard.Id id){append(null,Objects.requireNonNull(id));}
    private void append(Key key,RegionShard.Id shard){
        long next=sequence=Math.incrementExact(sequence);
        events.addLast(new Event(next,key,shard));
        if(events.size()>LIMIT)floor=events.removeFirst().sequence;
    }
    synchronized void reset(){floor=sequence=Math.incrementExact(sequence);events.clear();}
    public synchronized long sequence(){return sequence;}
    public synchronized Delta since(long previous){
        if(previous<floor||previous>sequence)return new Delta(sequence,true,Set.of(),Set.of());
        if(previous==sequence)return new Delta(sequence,false,Set.of(),Set.of());
        Set<Key> keys=new HashSet<>();
        Set<RegionShard.Id> shards=new HashSet<>();
        for(var it=events.descendingIterator();it.hasNext();){
            var event=it.next();if(event.sequence<=previous)break;
            if(event.key!=null)keys.add(event.key);
            else if(shards.add(event.shard)){
                for(int lod=5;lod<=10;lod++){
                    int divisor=1<<(lod-5);
                    keys.add(new Key(lod,Math.floorDiv(event.shard.x(),divisor),Math.floorDiv(event.shard.z(),divisor)));
                }
            }
        }
        return new Delta(sequence,false,keys,shards);
    }
}
