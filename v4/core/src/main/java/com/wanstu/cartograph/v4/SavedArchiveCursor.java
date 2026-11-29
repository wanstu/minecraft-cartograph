package com.wanstu.cartograph.v4;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Bounded, lazy discovery of already saved chunks. One region header resident at a time. */
public final class SavedArchiveCursor implements AutoCloseable {
    public record Candidate(Path path,int regionX,int regionZ,AnvilRegionReader.SavedChunk chunk){}
    public record Step(List<Candidate> candidates,int regionsOpened,boolean exhausted,List<Path> failedRegions,List<Path> enumeratedRegions){
        public Step{candidates=List.copyOf(candidates);failedRegions=List.copyOf(failedRegions);enumeratedRegions=List.copyOf(enumeratedRegions);}
    }
    private DirectoryStream<Path> directory;
    private Iterator<Path> files;
    private final Path root;
    private final Set<String> previouslyEnumerated;
    private boolean revisit;
    private final Thread owner=Thread.currentThread();
    private Iterator<AnvilRegionReader.SavedChunk> chunks=Collections.emptyIterator();
    private Path current;
    private int rx,rz;
    private boolean exhausted,closed;
    private String lastFailure="";
    String lastFailure(){return lastFailure;}
    public SavedArchiveCursor(Path regionDirectory)throws IOException{
        this(regionDirectory,Set.of());
    }
    SavedArchiveCursor(Path regionDirectory,Set<String> hint)throws IOException{
        root=regionDirectory;previouslyEnumerated=Set.copyOf(hint);
        openPass();
    }
    private void openPass()throws IOException{
        directory=Files.newDirectoryStream(root,"r.*.mca");
        files=directory.iterator();
    }
    /** Retry only failed region headers, without enumerating healthy regions again. */
    SavedArchiveCursor(Collection<Path> retry){
        root=null;previouslyEnumerated=Set.of();directory=null;files=List.copyOf(retry).iterator();
    }
    private void owner(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Archive IO owner");}
    /** At most maxRegions directory entries inspected and maxChunks candidates returned. */
    public Step step(int maxRegions,int maxChunks)throws IOException{
        owner();if(closed)throw new IllegalStateException("Closed archive cursor");
        if(maxRegions<1||maxRegions>32||maxChunks<1||maxChunks>1024)throw new IllegalArgumentException("Discovery budget");
        List<Candidate> result=new ArrayList<>();
        int inspected=0,opened=0;List<Path> failed=new ArrayList<>(),enumerated=new ArrayList<>();
        try{
            while(result.size()<maxChunks){
                if(chunks.hasNext()){result.add(new Candidate(current,rx,rz,chunks.next()));continue;}
                if(current!=null){enumerated.add(current);current=null;}
                if(exhausted||inspected>=maxRegions)break;
                if(!files.hasNext()){
                    if(root!=null&&!previouslyEnumerated.isEmpty()&&!revisit){
                        directory.close();directory=null;revisit=true;openPass();continue;
                    }
                    exhausted=true;break;
                }
                Path next=files.next();inspected++;
                // Hints only reorder the full verification. No saved region is
                // trusted as unchanged simply because discovery visited it.
                if(root!=null&&previouslyEnumerated.contains(next.getFileName().toString())!=revisit)continue;
                String[] parts=next.getFileName().toString().split("\\.");
                if(parts.length!=4||!parts[0].equals("r")||!parts[3].equals("mca"))continue;
                int x,z;
                try{x=Integer.parseInt(parts[1]);z=Integer.parseInt(parts[2]);}
                catch(NumberFormatException e){continue;}
                if(!next.getFileName().toString().equals("r."+x+"."+z+".mca")||x<Integer.MIN_VALUE/32||x>Integer.MAX_VALUE/32||z<Integer.MIN_VALUE/32||z>Integer.MAX_VALUE/32)continue;
                if(Files.isDirectory(next))continue;
                try(var reader=new AnvilRegionReader(next,x,z)){
                    // Morton order groups neighboring 2x2 chunks into the same L0
                    // page and keeps upper LOD updates spatially local.
                    var ordered=new ArrayList<>(reader.discover());
                    ordered.sort(Comparator.comparingInt(SavedArchiveCursor::spatialOrder));
                    chunks=ordered.iterator();
                }catch(IOException e){failed.add(next);lastFailure=ArchiveReconciler.describe(next.getFileName().toString(),e);continue;}
                current=next;rx=x;rz=z;opened++;
            }
        }catch(DirectoryIteratorException e){throw e.getCause();}
        if(current!=null&&!chunks.hasNext()){enumerated.add(current);current=null;}
        return new Step(result,opened,exhausted&&!chunks.hasNext(),failed,enumerated);
    }
    static int spatialOrder(AnvilRegionReader.SavedChunk c){
        int x=Math.floorMod(c.x(),32),z=Math.floorMod(c.z(),32),order=0;
        for(int i=0;i<5;i++)order|=((x>>>i)&1)<<(2*i)|((z>>>i)&1)<<(2*i+1);
        return order;
    }
    @Override public void close()throws IOException{owner();if(!closed){closed=true;if(directory!=null)directory.close();}}
}
