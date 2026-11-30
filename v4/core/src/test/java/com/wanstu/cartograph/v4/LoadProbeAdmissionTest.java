package com.wanstu.cartograph.v4;
import java.util.*;
import static com.wanstu.cartograph.v4.CapturePump.*;
import static com.wanstu.cartograph.v4.ActiveChunkScheduler.*;
public final class LoadProbeAdmissionTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args){
        var s=new ActiveChunkScheduler(t->null,12000,20,8);
        var q=new ArrayDeque<LoadProbe>();
        // Most probes go stale before the IO owner can accept them.
        for(int i=0;i<4000;i++){
            var p=s.loadedForProbe(i,0,false);
            q.add(p);
            s.unloaded(i,0);
        }
        for(int i=0;i<64;i++)q.add(s.loadedForProbe(i,1,false));
        int discarded=0,batches=0,admitted=0;
        while(!q.isEmpty()){
            int before=q.size();
            var batch=s.takeCurrentLoadProbes(q,128,64);
            check(before-q.size()<=128,"bounded scanning");
            discarded+=before-q.size()-batch.size();
            if(!batch.isEmpty())batches++;
            for(var p:batch){check(p.position().z()==1,"obsolete probe admitted");check(s.deferCachedLoad(p),"eligible probe rejected");admitted++;}
        }
        check(discarded==4000&&admitted==64&&batches==1,"discard and admission counts");
        check(s.metrics().inactivePending()==4000&&s.metrics().pendingCacheReviews()==64,"no durable work dropped");
        var fresh=new ActiveChunkScheduler(t->null,12000,20,8);
        var saved=fresh.loadedForProbe(0,0,false);fresh.savedObserved(0,0);
        var changed=fresh.loadedForProbe(1,0,false);fresh.surfaceChanged(1,0,7);
        var paused=fresh.loadedForProbe(2,0,false);fresh.pause(2,0);
        var reserved=fresh.loadedForProbe(-1,0,false);var mutation=fresh.poll();fresh.finish(mutation,Outcome.COMMITTED);var ticket=fresh.poll();
        check(ticket.chunkX()==-1,"reserved expected chunk");
        var stale=fresh.loadedForProbe(3,0,false);fresh.unloaded(3,0);fresh.loadedForProbe(3,0,false);
        var valid=fresh.loadedForProbe(4,0,false);
        q.addAll(List.of(saved,changed,paused,reserved,stale,valid));
        check(fresh.takeCurrentLoadProbes(q,128,64).equals(List.of(valid)),"all invalidation paths");
        fresh.finish(ticket,Outcome.COMMITTED);
        check(!fresh.deferCachedLoad(reserved),"finished capture cannot be deferred");
        System.out.println("PASS: 4000 obsolete probes filtered before IO; 64 valid probes retained; bounded scan, mutation/save/pause/reservation/reload safety");
    }
}
