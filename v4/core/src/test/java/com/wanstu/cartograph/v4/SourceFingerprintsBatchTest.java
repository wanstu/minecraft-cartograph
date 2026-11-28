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
            System.out.println("PASS: batch fingerprint update, one atomic write per dirty region, idempotence and durable reopen");
        }finally{ScaleTest.delete(root);}
    }
}
