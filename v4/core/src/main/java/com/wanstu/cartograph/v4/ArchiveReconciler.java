package com.wanstu.cartograph.v4;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;
import static com.wanstu.cartograph.v4.ActiveChunkScheduler.Position;

/** Bounded saved-world reconciliation, run exclusively by the world IO owner. */
final class ArchiveReconciler implements AutoCloseable {
    record Progress(long decoded,long unchanged,long committed,long deferred,long sourceErrors,boolean discovered,int pending,int waitingActive,String lastSourceError,long protectedConflicts,String lastConflict,long sourceChanges,int waitingProto,long protoDecoded,long protoReused){}
    private record Candidate(Path file,int rx,int rz,int x,int z,SavedDirtyIndex.Work work){}
    private record Ready(Candidate candidate,byte[] hash,Entry[] columns,boolean alreadyMatches,List<StructureIndex.Start> starts){}
    private record Prepared(Candidate candidate,byte[] hash,AnvilRegionReader.Encoded encoded){}
    private record Decoded(Entry[] columns,List<StructureIndex.Start> starts,Exception error){}
    private static final int PREPARED_BYTES=8*1024*1024;
    private static final class Batch{
        final List<Prepared> prepared=new ArrayList<>();
        long prepareNanos,decodeStart;
        final List<SavedDirtyIndex.Work> ack=new ArrayList<>(),retry=new ArrayList<>();
        final Set<Position> newRetry=new LinkedHashSet<>();
        final LiveArchiveGate gate;
        final Map<Path,AnvilRegionReader.SourceStamp> sourceStamps=new HashMap<>();
        final Set<Path> invalidatedSources=new HashSet<>();
        final Decoded[] results;
        final List<CompletableFuture<Void>> jobs=new ArrayList<>();
        Batch(LiveArchiveGate gate,int max){this.gate=gate;results=new Decoded[max];}
        boolean done(){return jobs.stream().allMatch(CompletableFuture::isDone);}
        void release(){for(var p:prepared)gate.end(p.candidate.x,p.candidate.z);}
    }
    record FocusTiming(long batches,long chunks,long prepareNanos,long decodeWaitNanos,long finishNanos){}
    private FocusTiming focusTiming=new FocusTiming(0,0,0,0,0);
    FocusTiming focusTiming(){return focusTiming;}
    private Batch pending;
    private boolean pendingFocused;
    private ArchiveFocus focusTarget;
    private boolean focusPublished;
    private ArchiveFocus.Cursor focusCursor;
    private final ArrayDeque<Position> focusBuffer=new ArrayDeque<>();

    /** Bounded viewport priority, independent of the authoritative discovery cursor. */
    private void resetFocus(ArchiveFocus target)throws IOException{
        if(focusCursor!=null)focusCursor.close();
        focusCursor=null;focusTarget=null;focusBuffer.clear();focusPublished=false;
        focusCursor=new ArchiveFocus.Cursor(target,regions);focusTarget=target;
    }
    boolean focusExhausted(ArchiveFocus target){
        return target.equals(focusTarget)&&focusCursor!=null&&focusCursor.exhausted()&&focusBuffer.isEmpty();
    }
    CompletableFuture<Void> startFocused(WorldGeography world,SavedDirtyIndex dirty,LiveArchiveGate gate,
            ArchiveFocus target,Executor executor,int continuationLimit)throws IOException{
        if(pending!=null)return null;
        if(!target.equals(focusTarget))resetFocus(target);
        int limit=focusPublished?continuationLimit:32;
        if(limit<32||limit>128)throw new IllegalArgumentException("Focus batch limit");
        if(focusBuffer.isEmpty())focusBuffer.addAll(focusCursor.next(128));
        var candidates=new ArrayList<Candidate>(limit);
        var absent=new HashSet<Path>();
        // Cached and absent positions do not waste a decode batch.
        while(candidates.size()<limit&&!focusBuffer.isEmpty()){
            var pos=focusBuffer.removeFirst();
            if(world.hasCompleteChunk(pos.x(),pos.z()))continue;
            int rx=Math.floorDiv(pos.x(),32),rz=Math.floorDiv(pos.z(),32);
            Path file=regions.resolve("r."+rx+"."+rz+".mca");
            if(absent.contains(file))continue;
            if(Files.notExists(file)){absent.add(file);continue;}
            candidates.add(new Candidate(file,rx,rz,pos.x(),pos.z(),null));
        }
        if(candidates.isEmpty())return null;
        long started=System.nanoTime();
        Batch batch=prepare(world,dirty,gate,limit,candidates);
        batch.prepareNanos=System.nanoTime()-started;
        if(batch.prepared.isEmpty()){finish(world,dirty,batch);return null;}
        batch.decodeStart=System.nanoTime();
        startDecode(batch,executor,true);
        return decodeReady();
    }
    void finishFocused(WorldGeography world,SavedDirtyIndex dirty)throws IOException{
        if(pending!=null&&pendingFocused&&pending.done()){
            Batch batch=pending;pending=null;pendingFocused=false;finishMeasuredFocus(world,dirty,batch);
        }
    }
    private Progress finishMeasuredFocus(WorldGeography world,SavedDirtyIndex dirty,Batch batch)throws IOException{
        long started=System.nanoTime(),before=committed;
        var result=finish(world,dirty,batch);
        if(committed>before)focusPublished=true;
        var t=focusTiming;
        focusTiming=new FocusTiming(t.batches()+1,t.chunks()+committed-before,t.prepareNanos()+batch.prepareNanos,
            t.decodeWaitNanos()+Math.max(0,started-batch.decodeStart),t.finishNanos()+System.nanoTime()-started);
        if(Boolean.getBoolean("cartograph.v4.focusTiming"))
            System.getLogger(ArchiveReconciler.class.getName()).log(System.Logger.Level.INFO,
                "V4 focus timing batches="+focusTiming.batches()+" chunks="+focusTiming.chunks()+
                " prepareMs="+focusTiming.prepareNanos()/1_000_000+" decodeWaitMs="+focusTiming.decodeWaitNanos()/1_000_000+
                " finishMs="+focusTiming.finishNanos()/1_000_000);
        return result;
    }
    /** Completion signal only: workers never touch world state or schedule writes. */
    CompletableFuture<Void> decodeReady(){
        return pending==null?CompletableFuture.completedFuture(null):
            CompletableFuture.allOf(pending.jobs.toArray(CompletableFuture[]::new)).handle((v,e)->null);
    }
    boolean decodePending(){return pending!=null;}
    private final Path regions;
    private final int minY,height;
    private final OfflineRegionBackfill.Mapper mapper;
    private final SourceFingerprints fingerprints;
    private final ArchiveResumeHint resumeHint;
    private final StructureIndex structures;
    private final Runnable structureChanged;
    private SavedArchiveCursor cursor;
    private boolean discovered,resumeCleared;
    private boolean singleDirtyTurn=true;
    private static final int MAX_FAILED_REGIONS=256;
    private final Set<Path> failedRegions=new LinkedHashSet<>();
    private boolean rescan=true;
    private int sinceFlush;
    private long decoded,unchanged,committed,deferred,errors;
    private String lastSourceError="",lastConflict="";
    private long protectedConflicts,sourceChanges,protoDecoded,protoReused;
    // Cache only a proven negative classification of the exact encoded
    // payload. Read and hash again at each eligibility check; no metadata-only
    // skip, durable acknowledgement, or assumption that a chunk stays proto.
    // Separate, decoder-version and height scoped derived index. Revision 1
    // denotes only a verified negative classification, not geographic coverage.
    private SourceFingerprints persistedProto;
    private static final long PROTO_CLASSIFICATION=1;
    private int protoSinceFlush;
    private boolean protoCacheFailed;
    private void disableProtoCache(IOException error){
        if(!protoCacheFailed)System.getLogger(ArchiveReconciler.class.getName()).log(
            System.Logger.Level.WARNING,"Derived proto index unavailable; retaining normal verification",error);
        protoCacheFailed=true;persistedProto=null;
    }
    private boolean knownProto(Position p,byte[] hash){
        if(Arrays.equals(protoHashes.get(p),hash))return true;
        if(persistedProto!=null)try{
            if(persistedProto.matches(p.x(),p.z(),PROTO_CLASSIFICATION,hash)){
                rememberProtoMemory(p,hash);return true;
            }
        }catch(IOException error){disableProtoCache(error);}
        return false;
    }
    private void flushProto(){
        if(persistedProto!=null)try{persistedProto.flush();protoSinceFlush=0;}
        catch(IOException error){disableProtoCache(error);}
    }
    private static final int MAX_PROTO_HASHES=4096;
    private final LinkedHashMap<Position,byte[]> protoHashes=new LinkedHashMap<>(16,.75f,true);
    private void rememberProto(Position p,byte[] hash){
        rememberProtoMemory(p,hash);
        if(persistedProto!=null)try{
            persistedProto.record(p.x(),p.z(),PROTO_CLASSIFICATION,hash);
            if(++protoSinceFlush>=128)flushProto();
        }catch(IOException error){disableProtoCache(error);}
    }
    private void rememberProtoMemory(Position p,byte[] hash){
        protoHashes.put(p,hash);
        while(protoHashes.size()>MAX_PROTO_HASHES)protoHashes.remove(protoHashes.keySet().iterator().next());
    }
    private static final long CHANGE_COOLDOWN=TimeUnit.MILLISECONDS.toNanos(250);
    private final java.util.function.LongSupplier clock;
    // Session-local, bounded. Skips never acknowledge work; the durable dirty
    // index remains the authority for retry after concurrent region writes.
    private final LinkedHashMap<Path,Long> changedUntil=new LinkedHashMap<>(16,.75f,true);
    private boolean cooling(Path path){
        Long until=changedUntil.get(path);
        if(until==null)return false;
        if(clock.getAsLong()-until<0)return true;
        changedUntil.remove(path);return false;
    }
    private void sourceChanged(Path path){
        sourceChanges++;
        changedUntil.put(path,clock.getAsLong()+CHANGE_COOLDOWN);
        while(changedUntil.size()>MAX_FAILED_REGIONS){var it=changedUntil.keySet().iterator();it.next();it.remove();}
    }
    // Negative comparisons are session-local and bounded. They never acknowledge dirty work.
    private record Conflict(byte[] hash,long pageRevision,long structureRevision,String reason){}
    private final LinkedHashMap<Position,Conflict> conflicts=new LinkedHashMap<>(16,.75f,true);
    private static final int MAX_CONFLICTS=512;
    private void rememberConflict(Position position,Conflict conflict){
        conflicts.put(position,conflict);
        while(conflicts.size()>MAX_CONFLICTS){var it=conflicts.keySet().iterator();it.next();it.remove();}
    }
    static String describe(String where,Throwable error){
        String message=(where+": "+error.getClass().getSimpleName()+": "+Objects.toString(error.getMessage(),"")).replace('\n',' ').replace('\r',' ');
        return message.substring(0,Math.min(240,message.length()));
    }
    private void sourceError(String where,Throwable error){errors++;lastSourceError=describe(where,error);}
    ArchiveReconciler(Path regions,Path index,int minY,int height,OfflineRegionBackfill.Mapper mapper)throws IOException{
        this(regions,index,minY,height,mapper,null,()->{});
    }
    ArchiveReconciler(Path regions,Path index,int minY,int height,OfflineRegionBackfill.Mapper mapper,StructureIndex structures,Runnable structureChanged)throws IOException{
        this(regions,index,minY,height,mapper,structures,structureChanged,System::nanoTime);
    }
    ArchiveReconciler(Path regions,Path index,int minY,int height,OfflineRegionBackfill.Mapper mapper,StructureIndex structures,Runnable structureChanged,java.util.function.LongSupplier clock)throws IOException{
        this(regions,index,minY,height,mapper,structures,structureChanged,clock,new SourceFingerprints(index));
    }
    /** Runtime shares the same owner-confined fingerprint index with live writes. */
    ArchiveReconciler(Path regions,Path index,int minY,int height,OfflineRegionBackfill.Mapper mapper,StructureIndex structures,Runnable structureChanged,java.util.function.LongSupplier clock,SourceFingerprints fingerprints)throws IOException{
        this.clock=Objects.requireNonNull(clock);
        this.regions=regions;this.minY=minY;this.height=height;this.mapper=Objects.requireNonNull(mapper);this.structures=structures;this.structureChanged=structureChanged;
        this.fingerprints=Objects.requireNonNull(fingerprints);resumeHint=new ArchiveResumeHint(index);
        try{persistedProto=new SourceFingerprints(index.resolve("proto-status-v1-"+minY+"-"+height));}
        catch(IOException error){disableProtoCache(error);}
    }
    Progress progress(SavedDirtyIndex dirty){return new Progress(decoded,unchanged,committed,deferred,errors,discovered&&pending==null,dirty.size(),dirty.waitingActive(),lastSourceError,protectedConflicts,lastConflict,sourceChanges,dirty.waitingProto(),protoDecoded,protoReused);}
    private Candidate dirty(SavedDirtyIndex.Work w){
        int x=w.position().x(),z=w.position().z(),rx=Math.floorDiv(x,32),rz=Math.floorDiv(z,32);
        return new Candidate(regions.resolve("r."+rx+"."+rz+".mca"),rx,rz,x,z,w);
    }
    /** Synchronous reference path for tests and offline tooling. */
    Progress step(WorldGeography world,SavedDirtyIndex dirty,LiveArchiveGate gate,int max)throws IOException{
        Batch batch=prepare(world,dirty,gate,max);
        decodeRange(batch,0,1);
        return finish(world,dirty,batch);
    }
    /** Poll-only asynchronous decode. World and dirty state remain IO-owner confined. */
    Progress stepAsync(WorldGeography world,SavedDirtyIndex dirty,LiveArchiveGate gate,int max,Executor executor)throws IOException{
        if(pending!=null){
            if(!pending.done())return progress(dirty);
            Batch batch=pending;boolean focused=pendingFocused;pending=null;pendingFocused=false;
            return focused?finishMeasuredFocus(world,dirty,batch):finish(world,dirty,batch);
        }
        Batch batch=prepare(world,dirty,gate,max);
        if(batch.prepared.isEmpty())return finish(world,dirty,batch);
        startDecode(batch,executor,false);
        return progress(dirty);
    }
    private void startDecode(Batch batch,Executor executor,boolean focused){
        pending=batch;pendingFocused=focused;
        int workers=Math.min(2,batch.prepared.size());
        for(int i=0;i<workers;i++){
            final int lane=i;
            try{batch.jobs.add(CompletableFuture.runAsync(()->decodeRange(batch,lane,workers),executor));}
            catch(RejectedExecutionException ex){
                for(int j=lane;j<batch.prepared.size();j+=workers)batch.results[j]=new Decoded(null,null,ex);
            }
        }
    }
    private void decodeRange(Batch batch,int lane,int stride){
        try(var decoder=new AnvilRegionReader.Decoder()){
            for(int i=lane;i<batch.prepared.size();i+=stride){
                var p=batch.prepared.get(i);
                try{
                    var source=decoder.decodeSurface(p.encoded,minY,height);
                    var mapped=mapper.map(source);
                    if(mapped==null)throw new IOException("Unmapped saved chunk");
                    batch.results[i]=new Decoded(mapped.toEntries(),source.starts(),null);
                }
                catch(IOException|RuntimeException ex){batch.results[i]=new Decoded(null,null,ex);}
            }
        }
    }
    private Batch prepare(WorldGeography world,SavedDirtyIndex dirty,LiveArchiveGate gate,int max)throws IOException{
        return prepare(world,dirty,gate,max,null);
    }
    private Batch prepare(WorldGeography world,SavedDirtyIndex dirty,LiveArchiveGate gate,int max,List<Candidate> focused)throws IOException{
        if(max<1||max>(focused==null?32:128))throw new IllegalArgumentException("Archive budget");
        for(var p:gate.drainWakeups(max))dirty.wake(p);
        dirty.wakeProto(clock.getAsLong(),max);
        List<Candidate> candidates=new ArrayList<>();
        if(focused!=null)candidates.addAll(focused);
        else{
        // Reserve capacity for initial discovery even with a permanently deferred dirty item.
        int dirtyBudget=discovered?max:Math.max(1,max/4);
        // Under high server pressure max can be one. Alternate rather than
        // letting a permanently conflicting dirty handoff starve discovery.
        if(!discovered&&max==1){
            dirtyBudget=singleDirtyTurn?1:0;
            singleDirtyTurn=!singleDirtyTurn;
        }
        for(var w:dirty.peek(dirtyBudget))candidates.add(dirty(w));
        if(!discovered&&candidates.size()<max){
            try{
                if(cursor==null){
                    if(rescan){
                        // Only known absence counts as empty; inaccessible sources remain retryable.
                        if(Files.notExists(regions))discovered=true;
                        else cursor=new SavedArchiveCursor(regions,resumeHint.snapshot());
                    }else cursor=new SavedArchiveCursor(failedRegions);
                    failedRegions.clear();rescan=false;
                }
                if(cursor!=null){
                    var step=cursor.step(2,max-candidates.size());
                    resumeHint.enumerated(step.enumeratedRegions());
                    errors+=step.failedRegions().size();
                    if(!step.failedRegions().isEmpty())lastSourceError=cursor.lastFailure();
                    for(Path path:step.failedRegions()){
                        if(failedRegions.size()<MAX_FAILED_REGIONS)failedRegions.add(path);
                        else rescan=true; // bounded memory; overflow requires a fresh pass
                    }
                    for(var c:step.candidates())candidates.add(new Candidate(c.path(),c.regionX(),c.regionZ(),c.chunk().x(),c.chunk().z(),null));
                    if(step.exhausted()){
                        cursor.close();cursor=null;
                        discovered=!rescan&&failedRegions.isEmpty();
                    }
                }
            }catch(IOException e){
                // Source discovery failures must not poison the geography IO owner.
                sourceError("region discovery",e);rescan=true;
                if(cursor!=null){try{cursor.close();}catch(IOException ignored){}cursor=null;}
                // Still process the durable dirty candidates already selected.
            }
        }
        }
        Batch batch=new Batch(gate,max);
        Set<Position> seen=new HashSet<>();
        var ack=batch.ack;var retry=batch.retry;var newRetry=batch.newRetry;
        long preparedBytes=0;
        // Reuse a read-only channel within this bounded turn. Each candidate still
        // checks its current Anvil identity before and after reading.
        Map<Path,AnvilRegionReader> readers=new HashMap<>();
        Set<Path> changedThisTurn=batch.invalidatedSources;
        try{
            for(Candidate c:candidates){
                if(!seen.add(new Position(c.x,c.z)))continue;
                if(c.work!=null&&gate.parkIfActive(c.work.position())){dirty.park(c.work);deferred++;continue;}
                if(changedThisTurn.contains(c.file)||cooling(c.file)){
                    deferred++;if(c.work!=null)retry.add(c.work);else newRetry.add(new Position(c.x,c.z));continue;
                }
                if(!(focused==null?gate.begin(c.x,c.z):gate.beginCold(c.x,c.z))){
                    deferred++;
                    if(c.work!=null){if(gate.parkIfActive(c.work.position()))dirty.park(c.work);else retry.add(c.work);}
                    continue;
                }
                boolean retained=false;
                try{
                    AnvilRegionReader.Encoded encoded;
                    try{
                        var reader=readers.get(c.file);
                        if(reader==null){reader=new AnvilRegionReader(c.file,c.rx,c.rz);readers.put(c.file,reader);batch.sourceStamps.put(c.file,reader.stamp());}
                        var identity=reader.identity(c.x,c.z);
                        if(identity==null){deferred++;if(c.work!=null)retry.add(c.work);continue;}
                        encoded=reader.encoded(identity);
                        if(!reader.isCurrent())throw new AnvilRegionReader.SourceChangedException("Region changed while reading batch");
                    }catch(AnvilRegionReader.SourceChangedException e){
                        if(changedThisTurn.add(c.file))sourceChanged(c.file);
                        deferred++;if(c.work!=null)retry.add(c.work);else newRetry.add(new Position(c.x,c.z));continue;
                    }catch(IOException e){sourceError("region read "+c.x+","+c.z,e);if(c.work!=null)retry.add(c.work);else newRetry.add(new Position(c.x,c.z));continue;}
                    byte[] hash=encoded.fingerprint();
                    var pos=new Position(c.x,c.z);
                    if(knownProto(pos,hash)&&gate.valid(c.x,c.z)){
                        protoReused++;deferred++;
                        if(c.work!=null&&!dirty.waitProto(c.work,clock.getAsLong()))retry.add(c.work);
                        continue;
                    }
                    protoHashes.remove(pos);
                    long revision=world.chunkPageRevision(c.x,c.z);
                    long structureRevision=structures==null?0:structures.revision();
                    Position position=new Position(c.x,c.z);
                    Conflict prior=conflicts.get(position);
                    if(prior!=null&&gate.protectedLive(c.x,c.z)&&gate.valid(c.x,c.z)
                            &&prior.pageRevision==revision&&prior.structureRevision==structureRevision&&Arrays.equals(prior.hash,hash)){
                        lastConflict=prior.reason;deferred++;
                        if(c.work!=null)retry.add(c.work);else newRetry.add(position);
                        continue;
                    }
                    conflicts.remove(position);
                    // A terrain revision alone cannot prove the saved structure starts
                    // still agree after a structure-only live commit. Verify the exact
                    // saved facts whenever this session owns the live chunk.
                    if(!gate.protectedLive(c.x,c.z)&&fingerprints.matches(c.x,c.z,revision,hash)&&gate.valid(c.x,c.z)){
                        unchanged++;if(c.work!=null)ack.add(c.work);continue;
                    }
                    if(!batch.prepared.isEmpty()&&preparedBytes+encoded.byteLength()>PREPARED_BYTES){
                        deferred++;if(c.work!=null)retry.add(c.work);else newRetry.add(position);continue;
                    }
                    preparedBytes+=encoded.byteLength();
                    batch.prepared.add(new Prepared(c,hash,encoded));
                    retained=true;
                }finally{if(!retained)gate.end(c.x,c.z);}
            }
            // Resolve skipped candidates before yielding to another IO operation.
            settle(dirty,batch);
            return batch;
        }catch(IOException|RuntimeException ex){batch.release();throw ex;}
        finally{for(var reader:readers.values())try{reader.close();}catch(IOException ex){sourceError("region reader close",ex);}}
    }
    private void settle(SavedDirtyIndex dirty,Batch batch)throws IOException{
        if(!batch.newRetry.isEmpty())dirty.markMissing(batch.newRetry);
        dirty.acknowledgeBatch(batch.ack);
        for(var w:batch.retry)dirty.rotate(w);
        batch.newRetry.clear();batch.ack.clear();batch.retry.clear();
    }
    private Progress finish(WorldGeography world,SavedDirtyIndex dirty,Batch batch)throws IOException{
        var gate=batch.gate;var ack=batch.ack;var retry=batch.retry;var newRetry=batch.newRetry;
        Map<RegionShard.Id,List<Ready>> batches=new LinkedHashMap<>();
        try{
            Set<Path> changed=new HashSet<>(batch.invalidatedSources);
            for(var item:batch.sourceStamps.entrySet())try{
                if(!item.getValue().isCurrent()){
                    if(changed.add(item.getKey()))sourceChanged(item.getKey());
                }
            }catch(IOException e){changed.add(item.getKey());sourceError("region validation",e);}
            for(int i=0;i<batch.prepared.size();i++){
                var p=batch.prepared.get(i);Candidate c=p.candidate;byte[] hash=p.hash;
                var position=new Position(c.x,c.z);
                if(changed.contains(c.file)||!gate.valid(c.x,c.z)){deferred++;if(c.work!=null)retry.add(c.work);else newRetry.add(position);continue;}
                var result=batch.results[i];
                Entry[] columns;List<StructureIndex.Start> starts;
                try{
                    if(result==null)throw new IOException("Archive decode worker did not complete");
                    if(result.error instanceof IOException ex)throw ex;
                    if(result.error instanceof RuntimeException ex)throw ex;
                    columns=result.columns;starts=result.starts;decoded++;
                }catch(SavedChunkSurface.NotFullyGeneratedException ex){
                    deferred++;protoDecoded++;
                    rememberProto(position,hash);
                    // A discovery-only protochunk is not collectable. A durable
                    // handoff, however, must remain outstanding until verified.
                    if(c.work!=null&&!dirty.waitProto(c.work,clock.getAsLong()))retry.add(c.work);
                    continue;
                }catch(IOException|RuntimeException ex){
                    sourceError("chunk decode "+c.x+","+c.z,ex);if(c.work!=null)retry.add(c.work);else newRetry.add(position);continue;
                }
                if(!gate.valid(c.x,c.z)){deferred++;if(c.work!=null)retry.add(c.work);else newRetry.add(position);continue;}
                // A live write may have committed between decode submission and poll.
                long revision=world.chunkPageRevision(c.x,c.z);
                long structureRevision=structures==null?0:structures.revision();
                boolean equal=world.matchesChunk(c.x,c.z,columns);
                boolean sameStarts=true;
                if(structures!=null&&gate.protectedLive(c.x,c.z))try{sameStarts=structures.matches(c.x,c.z,starts);}
                catch(IOException ex){sourceError("structure match "+c.x+","+c.z,ex);if(c.work!=null)retry.add(c.work);else newRetry.add(position);continue;}
                if(gate.protectedLive(c.x,c.z)&&(!equal||!sameStarts)){
                    protectedConflicts++;
                    lastConflict=c.x+","+c.z+" "+(!equal?"terrain":"")+(!equal&&!sameStarts?"+":"")+(!sameStarts?"structures":"");
                    rememberConflict(position,new Conflict(hash,revision,structureRevision,lastConflict));
                    deferred++;if(c.work!=null)retry.add(c.work);else newRetry.add(position);continue;
                }
                batches.computeIfAbsent(RegionShard.Id.ofChunk(c.x,c.z),k->new ArrayList<>())
                    .add(new Ready(c,hash,columns,equal,starts));
            }
            for(var group:batches.entrySet()){
                List<Ready> accepted=new ArrayList<>();
                List<DiskGeographicPyramid.ChunkSnapshot> writes=new ArrayList<>();
                for(Ready r:group.getValue()){
                    Candidate c=r.candidate;
                    if(!gate.valid(c.x,c.z)){deferred++;if(c.work!=null)retry.add(c.work);else newRetry.add(new Position(c.x,c.z));continue;}
                    accepted.add(r);
                    if(!r.alreadyMatches)writes.add(new DiskGeographicPyramid.ChunkSnapshot(c.x,c.z,r.columns));
                }
                if(!writes.isEmpty()){
                    // The geographic owner is the only writer. Record the exact
                    // L0 pages and chunk quadrants this archive batch can alter.
                    Map<Position,Integer> writtenPages=new LinkedHashMap<>();
                    for(var write:writes){
                        int px=write.x()&~1,pz=write.z()&~1;
                        int bit=1<<((write.x()&1)+2*(write.z()&1));
                        writtenPages.merge(new Position(px,pz),bit,(a,b)->a|b);
                    }
                    Map<Position,Long> before=new HashMap<>();
                    for(var page:writtenPages.keySet())
                        before.put(page,world.chunkPageRevision(page.x(),page.z()));
                    world.publishArchiveBatch(group.getKey(),writes);
                    // Only carry an already valid fingerprint across a proven
                    // untouched quadrant. Live writes and stale revisions keep
                    // the existing conservative invalidation behavior.
                    for(var item:writtenPages.entrySet()){
                        var page=item.getKey();
                        fingerprints.advanceUnchangedPage(page.x(),page.z(),before.get(page),
                            world.chunkPageRevision(page.x(),page.z()),item.getValue());
                    }
                }
                List<Ready> metadata=new ArrayList<>();
                for(Ready r:accepted){
                    Candidate c=r.candidate;
                    if(r.alreadyMatches)unchanged++;else committed++;
                    if(!gate.valid(c.x,c.z)){if(c.work!=null)retry.add(c.work);else newRetry.add(new Position(c.x,c.z));continue;}
                    metadata.add(r);
                }
                if(structures!=null&&!metadata.isEmpty()){
                    List<StructureIndex.ChunkStarts> updates=new ArrayList<>(metadata.size());
                    for(Ready r:metadata){Candidate c=r.candidate;updates.add(new StructureIndex.ChunkStarts(c.x,c.z,r.starts));}
                    long before=structures.revision();
                    try{structures.replaceBatch(updates);}
                    catch(IOException e){
                        sourceError("structure batch",e);
                        for(Ready r:metadata){Candidate c=r.candidate;if(c.work!=null)retry.add(c.work);else newRetry.add(new Position(c.x,c.z));}
                        continue;
                    }finally{if(structures.revision()!=before)structureChanged.run();}
                }
                List<SourceFingerprints.Fact> facts=new ArrayList<>(metadata.size());
                for(Ready r:metadata){
                    Candidate c=r.candidate;
                    if(!gate.valid(c.x,c.z)){if(c.work!=null)retry.add(c.work);else newRetry.add(new Position(c.x,c.z));continue;}
                    facts.add(new SourceFingerprints.Fact(c.x,c.z,world.chunkPageRevision(c.x,c.z),r.hash));
                    if(c.work!=null)ack.add(c.work);
                }
                fingerprints.recordBatch(facts);sinceFlush+=facts.size();
            }
            // Only a durable geographic commit, or an exact matching source, may clear work.
            settle(dirty,batch);
            if(sinceFlush>=128||discovered){fingerprints.flush();sinceFlush=0;}
            if(discovered&&!resumeCleared){resumeHint.clear();resumeCleared=true;}
            return progress(dirty);
        }finally{
            batch.release();
        }
    }
    /** Publish a private cold-shard build through the same owner/index instances
     * as ordinary reconciliation. The discovery cursor remains untouched. */
    int publishBootstrap(WorldGeography world,LiveShardBootstrap bootstrap)throws IOException{
        if(!bootstrap.publish(world))return 0;
        int count=bootstrap.facts().size();
        if(structures!=null){
            List<StructureIndex.ChunkStarts> updates=new ArrayList<>();
            for(var fact:bootstrap.facts())if(bootstrap.valid(fact)){
                var p=fact.position();updates.add(new StructureIndex.ChunkStarts(p.x(),p.z(),fact.starts()));
            }
            long before=structures.revision();
            try{structures.replaceBatch(updates);}
            finally{if(structures.revision()!=before)structureChanged.run();}
        }
        List<SourceFingerprints.Fact> facts=new ArrayList<>();
        for(var fact:bootstrap.facts())if(bootstrap.valid(fact)){
            var p=fact.position();
            facts.add(new SourceFingerprints.Fact(p.x(),p.z(),world.chunkPageRevision(p.x(),p.z()),fact.hash()));
        }
        fingerprints.recordBatch(facts);
        fingerprints.flush();committed+=count;decoded+=count;
        return count;
    }
    @Override public void close()throws IOException{
        if(pending!=null){pending.release();pending.jobs.forEach(f->f.cancel(false));pending=null;}
        try{if(focusCursor!=null)focusCursor.close();}finally{try{if(cursor!=null)cursor.close();}finally{try{fingerprints.flush();}finally{try{resumeHint.flush();}finally{flushProto();}}}}
    }
}
