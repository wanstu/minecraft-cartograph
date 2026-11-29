package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;

public final class SourceFingerprintsBatchTest{
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cv4-fingerprint-batch-");
        try{
            var index=new SourceFingerprints(root);
            var facts=new ArrayList<SourceFingerprints.Fact>();
            for(int i=0;i<100;i++){
                byte[] hash=new byte[32];Arrays.fill(hash,(byte)(i+1));
                facts.add(new SourceFingerprints.Fact(-32+(i%32), -32+(i/32), i+1, hash));
            }
            index.recordBatch(facts);index.flush();
            check(index.flushCount()==1,"one durable regional fingerprint write");
            for(var fact:facts)check(index.matches(fact.x(),fact.z(),fact.revision(),fact.hash()),"fact "+fact.x());
            index.recordBatch(facts);index.flush();
            check(index.flushCount()==1,"identical batch no rewrite");
            byte[] next=new byte[32];Arrays.fill(next,(byte)99);
            index.recordBatch(List.of(new SourceFingerprints.Fact(64,0,200,next)));
            index.flush();check(index.flushCount()==2,"second region one write");
            var reopened=new SourceFingerprints(root);
            for(var fact:facts)check(reopened.matches(fact.x(),fact.z(),fact.revision(),fact.hash()),"restart "+fact.x());
            check(reopened.matches(64,0,200,next),"restart second region");
            // All four quadrants share one durable page revision. A known
            // untouched sibling may advance, while a written or stale one may not.
            byte[] a=new byte[32],b=new byte[32],c=new byte[32];
            Arrays.fill(a,(byte)7);Arrays.fill(b,(byte)8);Arrays.fill(c,(byte)9);
            reopened.recordBatch(List.of(new SourceFingerprints.Fact(-2,-2,300,a),
                new SourceFingerprints.Fact(-1,-2,300,b),new SourceFingerprints.Fact(-2,-1,299,c)));
            reopened.advanceUnchangedPage(-2,-2,300,301,1);
            check(reopened.matches(-1,-2,301,b),"untouched valid sibling advanced");
            check(!reopened.matches(-2,-2,301,a),"written quadrant not advanced");
            check(!reopened.matches(-2,-1,301,c),"stale sibling not advanced");
            check(!reopened.matches(-1,-1,301,a),"absent sibling not invented");
            reopened.flush();
            check(new SourceFingerprints(root).matches(-1,-2,301,b),"durable sibling advance");
            System.out.println("PASS: batch fingerprint update, one atomic write per dirty region, idempotence and durable reopen");
        }finally{ScaleTest.delete(root);}
    }
}
