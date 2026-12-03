package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.*;
import java.util.zip.*;

/** Read-only modern Anvil region access. No Minecraft chunk tickets or world writes. */
public final class AnvilRegionReader implements AutoCloseable {
    public static final int SECTOR=4096, SLOTS=1024, MAX_NBT=32*1024*1024;
    /** A positive observation of source identity change, distinct from unreadable or corrupt data. */
    static final class SourceChangedException extends IOException{
        SourceChangedException(String message){super(message);}
    }
    public record SavedChunk(int x,int z,int sector,int sectors,long timestamp){}
    public record Payload(SavedChunk identity,byte[] nbt){}
    public record Encoded(SavedChunk identity,int codec,byte[] bytes){
        public Encoded{bytes=bytes.clone();}
        @Override public byte[] bytes(){return bytes.clone();}
        int byteLength(){return bytes.length;}
        public byte[] fingerprint(){
            try{var digest=java.security.MessageDigest.getInstance("SHA-256");digest.update((byte)codec);return digest.digest(bytes);}
            catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
        }
        public Payload decode()throws IOException{
            try(InputStream raw=new ByteArrayInputStream(bytes);InputStream decoded=switch(codec){
                case 1 -> new GZIPInputStream(raw,8192);case 2 -> new InflaterInputStream(raw,new Inflater(),8192){@Override public void close()throws IOException{try{super.close();}finally{inf.end();}}};case 3 -> raw;
                default -> throw new IOException("Unsupported Anvil compression "+codec);
            }){return new Payload(identity,limited(decoded,MAX_NBT));}
        }
    }
    private final Path path;
    private final int rx,rz;
    private final FileChannel channel;
    private final Object fileKey;
    private final long openedSize;
    private final FileTime openedModified;
    private final FileTime openedCreated;
    // Reader-owned scratch, confined to one archive worker. Never escapes as payload.
    private final Decoder decoder=new Decoder();
    private byte[] sectorBuffer=new byte[SECTOR];
    private ByteBuffer sectorView=ByteBuffer.wrap(sectorBuffer);
    private final ByteBuffer identityScratch=ByteBuffer.allocate(4),payloadPrefix=ByteBuffer.allocate(5);
    private boolean closed;
    public AnvilRegionReader(Path path,int rx,int rz)throws IOException{
        this.path=path;this.rx=rx;this.rz=rz;
        if(!path.getFileName().toString().equals("r."+rx+"."+rz+".mca"))throw new IllegalArgumentException("Region filename");
        Math.multiplyExact(rx,32);Math.multiplyExact(rz,32);
        var before=Files.readAttributes(path,BasicFileAttributes.class);
        FileChannel opened=FileChannel.open(path,StandardOpenOption.READ);
        BasicFileAttributes after;
        try{
            after=Files.readAttributes(path,BasicFileAttributes.class);
            if(!sameFile(before,after)||opened.size()!=after.size())throw new SourceChangedException("Region changed while opening");
        }catch(IOException|RuntimeException ex){try{opened.close();}catch(IOException close){ex.addSuppressed(close);}throw ex;}
        channel=opened;fileKey=after.fileKey();openedSize=after.size();openedModified=after.lastModifiedTime();openedCreated=after.creationTime();
    }
    /** Detect in-place writes and atomic path replacement while a step reuses this reader. */
    record SourceStamp(Path path,Object fileKey,long size,FileTime modified,FileTime created){
        boolean isCurrent()throws IOException{
            var current=Files.readAttributes(path,BasicFileAttributes.class);
            return Objects.equals(fileKey,current.fileKey())&&size==current.size()&&modified.equals(current.lastModifiedTime())&&created.equals(current.creationTime());
        }
    }
    SourceStamp stamp(){return new SourceStamp(path,fileKey,openedSize,openedModified,openedCreated);}
    public boolean isCurrent()throws IOException{return stamp().isCurrent();}
    private static boolean sameFile(BasicFileAttributes a,BasicFileAttributes b){
        return Objects.equals(a.fileKey(),b.fileKey())&&a.size()==b.size()&&a.lastModifiedTime().equals(b.lastModifiedTime())&&a.creationTime().equals(b.creationTime());
    }
    private void read(ByteBuffer b,long offset)throws IOException{
        while(b.hasRemaining()){
            int n=channel.read(b,offset);
            if(n<=0)throw new EOFException("Incomplete region");
            offset+=n;
        }
        b.flip();
    }
    private SavedChunk entry(int slot,int location,int timestamp,long size)throws IOException{
        if(location==0)return null;
        int sector=location>>>8,sectors=location&255;
        long start=(long)sector*SECTOR,end=(sector+(long)sectors)*SECTOR;
        // Vanilla may leave the final allocated sector unpadded until closing the file.
        // Allow only the missing tail padding, never missing payload bytes or whole sectors.
        if(sector<2||sectors==0||start+5>size||end-size>=SECTOR)
            throw new IOException("Invalid Anvil sector range");
        if(end>size){
            ByteBuffer prefix=ByteBuffer.allocate(5);read(prefix,start);
            int length=prefix.getInt();
            if(length<1||length>sectors*(long)SECTOR-4||start+4L+length>size)
                throw new IOException("Incomplete Anvil tail payload");
        }
        return new SavedChunk(rx*32+slot%32,rz*32+slot/32,sector,sectors,Integer.toUnsignedLong(timestamp));
    }
    /** Frozen import fast path: one header-sized slot table, no per-slot stat calls. */
    SavedChunk[] discoverSlots()throws IOException{
        if(!isCurrent())throw new SourceChangedException("Region changed before discovery");
        // Minecraft can leave empty region placeholders. No allocated chunks
        // exist at this observation; nonempty truncated headers still fail.
        long size=openedSize;
        SavedChunk[] result=new SavedChunk[SLOTS];
        if(size==0)return result;
        ByteBuffer header=ByteBuffer.allocate(8192);read(header,0);
        BitSet occupied=new BitSet();
        for(int i=0;i<SLOTS;i++){
            SavedChunk e=entry(i,header.getInt(i*4),header.getInt(4096+i*4),size);
            if(e==null)continue;
            int overlap=occupied.nextSetBit(e.sector);
            if(overlap>=0&&overlap<e.sector+e.sectors)throw new IOException("Overlapping Anvil chunks");
            occupied.set(e.sector,e.sector+e.sectors);result[i]=e;
        }
        return result;
    }
    public List<SavedChunk> discover()throws IOException{
        SavedChunk[] slots=discoverSlots();
        List<SavedChunk> result=new ArrayList<>();
        for(SavedChunk entry:slots)if(entry!=null)result.add(entry);
        return List.copyOf(result);
    }
    public SavedChunk identity(int x,int z)throws IOException{
        if(Math.floorDiv(x,32)!=rx||Math.floorDiv(z,32)!=rz)throw new IllegalArgumentException("Outside region");
        int slot=Math.floorMod(z,32)*32+Math.floorMod(x,32);
        ByteBuffer b=identityScratch;b.clear();read(b,slot*4L);int location=b.getInt();
        b.clear();read(b,4096L+slot*4L);
        return entry(slot,location,b.getInt(),channel.size());
    }
    /** Caller must arbitrate against live capture; identity alone is not a content version. */
    public Payload load(SavedChunk expected)throws IOException{return decode(encoded(expected));}
    /** Fast frozen path: no redundant identity reads or public encoded-array copy. */
    Payload loadFrozen(SavedChunk expected)throws IOException{
        if(Math.floorDiv(expected.x,32)!=rx||Math.floorDiv(expected.z,32)!=rz)throw new IllegalArgumentException("Outside region");
        long offset=(long)expected.sector*SECTOR;
        int available=(int)Math.min((long)expected.sectors*SECTOR,openedSize-offset);
        if(available<5)throw new IOException("Incomplete region payload");
        if(sectorBuffer.length<available){sectorBuffer=new byte[available];sectorView=ByteBuffer.wrap(sectorBuffer);}
        ByteBuffer data=sectorView;data.clear();data.limit(available);read(data,offset);
        int length=data.getInt(0),compression=data.get(4)&255,codec=compression&127;
        if(length<1||length>available-4)throw new IOException("Invalid chunk length");
        if((compression&128)!=0)return decode(encodedFrozen(expected));
        if(codec==2)return decoder.inflate(expected,sectorBuffer,5,length-1);
        if(codec==3){if(length-1>MAX_NBT)throw new IOException("Chunk NBT exceeds limit");return new Payload(expected,Arrays.copyOfRange(sectorBuffer,5,4+length));}
        return decode(encodedFrozen(expected));
    }
    Payload decode(Encoded encoded)throws IOException{return decoder.decode(encoded);}
    SavedChunkSurface.Snapshot decodeSurface(Encoded encoded,int minY,int height)throws IOException{return decoder.decodeSurface(encoded,minY,height);}
    /** Frozen import fast path: parse directly from the reusable region or inflater buffer. */
    SavedChunkSurface.Snapshot loadFrozenSurface(SavedChunk expected,int minY,int height)throws IOException{
        if(Math.floorDiv(expected.x,32)!=rx||Math.floorDiv(expected.z,32)!=rz)throw new IllegalArgumentException("Outside region");
        long offset=(long)expected.sector*SECTOR;
        int available=(int)Math.min((long)expected.sectors*SECTOR,openedSize-offset);
        if(available<5)throw new IOException("Incomplete region payload");
        if(sectorBuffer.length<available){sectorBuffer=new byte[available];sectorView=ByteBuffer.wrap(sectorBuffer);}
        ByteBuffer data=sectorView;data.clear();data.limit(available);read(data,offset);
        int length=data.getInt(0),compression=data.get(4)&255,codec=compression&127;
        if(length<1||length>available-4)throw new IOException("Invalid chunk length");
        if((compression&128)!=0){
            Encoded external=encodedFrozen(expected);
            return decoder.decodeSurface(expected,external.codec,external.bytes,0,external.bytes.length,minY,height);
        }
        if(codec==2)return decoder.inflateSurface(expected,sectorBuffer,5,length-1,minY,height);
        if(codec==3){
            if(length-1>MAX_NBT)throw new IOException("Chunk NBT exceeds limit");
            return SavedChunkSurface.decode(sectorBuffer,5,length-1,expected.x,expected.z,minY,height);
        }
        Encoded encoded=encodedFrozen(expected);
        return SavedChunkSurface.decode(encoded.decode().nbt(),expected.x,expected.z,minY,height);
    }
    /** Same source-identity and content fingerprint semantics as encoded(), but for
     * a synchronous reader-owned decode avoid copying the compressed payload.
     * External chunks retain the established verified path. The caller still
     * validates the region stamp and live reservation before publication. */
    record SurfaceFact(SavedChunkSurface.Snapshot snapshot,byte[] hash){}
    SurfaceFact verifiedSurface(SavedChunk expected,int minY,int height)throws IOException{
        if(!expected.equals(identity(expected.x,expected.z)))throw new SourceChangedException("Region identity changed");
        long offset=(long)expected.sector*SECTOR;
        ByteBuffer prefix=payloadPrefix;prefix.clear();read(prefix,offset);
        int length=prefix.getInt(),compression=prefix.get()&255,codec=compression&127;
        if(length<1||length>expected.sectors*(long)SECTOR-4||offset+4L+length>channel.size())
            throw new IOException("Invalid chunk length");
        if((compression&128)!=0){
            Encoded encoded=encoded(expected);
            return new SurfaceFact(decodeSurface(encoded,minY,height),encoded.fingerprint());
        }
        if(codec<1||codec>3)throw new IOException("Unsupported Anvil compression "+codec);
        if(sectorBuffer.length<length-1){sectorBuffer=new byte[length-1];sectorView=ByteBuffer.wrap(sectorBuffer);}
        ByteBuffer data=sectorView;data.clear();data.limit(length-1);read(data,offset+5);
        byte[] hash;
        try{
            var digest=java.security.MessageDigest.getInstance("SHA-256");
            digest.update((byte)codec);digest.update(sectorBuffer,0,length-1);hash=digest.digest();
        }catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
        var snapshot=decoder.decodeSurface(expected,codec,sectorBuffer,0,length-1,minY,height);
        if(!expected.equals(identity(expected.x,expected.z)))throw new SourceChangedException("Region changed while reading");
        return new SurfaceFact(snapshot,hash);
    }
    /** Worker-confined reusable decoder. Does not own a region file or access world state. */
    static final class Decoder implements AutoCloseable{
        private Inflater inflater;
        private byte[] inflateBuffer=new byte[65536];
        Payload decode(Encoded encoded)throws IOException{
            return encoded.codec==2?inflate(encoded.identity,encoded.bytes,0,encoded.bytes.length):encoded.decode();
        }
        SavedChunkSurface.Snapshot decodeSurface(Encoded encoded,int minY,int height)throws IOException{
            return decodeSurface(encoded.identity,encoded.codec,encoded.bytes,0,encoded.bytes.length,minY,height);
        }
        SavedChunkSurface.Snapshot decodeSurface(SavedChunk identity,int codec,byte[] input,int offset,int length,int minY,int height)throws IOException{
            if(codec==2)return inflateSurface(identity,input,offset,length,minY,height);
            if(codec==3)return SavedChunkSurface.decode(input,offset,length,identity.x,identity.z,minY,height);
            return SavedChunkSurface.decode(new Encoded(identity,codec,Arrays.copyOfRange(input,offset,offset+length)).decode().nbt(),
                identity.x,identity.z,minY,height);
        }
        SavedChunkSurface.Snapshot inflateSurface(SavedChunk identity,byte[] input,int offset,int length,int minY,int height)throws IOException{
            try{
                int used=inflateIntoScratch(input,offset,length);
                return SavedChunkSurface.decode(inflateBuffer,0,used,identity.x,identity.z,minY,height);
            }finally{releaseScratch();}
        }
        private Payload inflate(SavedChunk identity,byte[] input,int offset,int length)throws IOException{
            try{
                int used=inflateIntoScratch(input,offset,length);
                return new Payload(identity,Arrays.copyOf(inflateBuffer,used));
            }finally{releaseScratch();}
        }
        private int inflateIntoScratch(byte[] input,int offset,int length)throws IOException{
            if(inflater==null)inflater=new Inflater();
            inflater.reset();inflater.setInput(input,offset,length);
            int used=0;
            try{
                while(!inflater.finished()){
                    if(used==inflateBuffer.length){
                        if(used==MAX_NBT){
                            byte[] extra=new byte[1];int n=inflater.inflate(extra);
                            if(n!=0||!inflater.finished())throw new IOException("Chunk NBT exceeds limit");
                            break;
                        }
                        inflateBuffer=Arrays.copyOf(inflateBuffer,Math.min(MAX_NBT,inflateBuffer.length*2));
                    }
                    int n=inflater.inflate(inflateBuffer,used,inflateBuffer.length-used);used+=n;
                    if(n==0&&!inflater.finished())throw new IOException("Incomplete or unsupported zlib stream");
                }
                return used;
            }catch(DataFormatException ex){throw new IOException("Invalid zlib stream",ex);}
        }
        private void releaseScratch(){
            if(inflater!=null)inflater.reset();
            if(inflateBuffer.length>1024*1024)inflateBuffer=new byte[65536];
        }
        @Override public void close(){if(inflater!=null){inflater.end();inflater=null;}}
    }
    public Encoded encoded(SavedChunk expected)throws IOException{return encoded(expected,true);}
    /** Only for a frozen independent save copy or a stopped server's immutable archive.
     * The candidate must originate from this reader's discover() result. */
    Encoded encodedFrozen(SavedChunk expected)throws IOException{
        if(Math.floorDiv(expected.x,32)!=rx||Math.floorDiv(expected.z,32)!=rz)throw new IllegalArgumentException("Outside region");
        return encoded(expected,false);
    }
    private Encoded encoded(SavedChunk expected,boolean verify)throws IOException{
        if(verify&&!expected.equals(identity(expected.x,expected.z)))throw new SourceChangedException("Region identity changed");
        long offset=(long)expected.sector*SECTOR;
        ByteBuffer h=ByteBuffer.allocate(5);read(h,offset);
        int length=h.getInt(),compression=h.get()&255;
        if(length<1||length>expected.sectors*(long)SECTOR-4)throw new IOException("Invalid chunk length");
        boolean external=(compression&128)!=0;
        int codec=compression&127;
        byte[] compressed;
        if(external){
            if(length!=1)throw new IOException("Invalid external chunk marker");
            Path ext=path.resolveSibling("c."+expected.x+"."+expected.z+".mcc");
            try(InputStream input=Files.newInputStream(ext)){compressed=limited(input,MAX_NBT);}
        }else{
            ByteBuffer data=ByteBuffer.allocate(length-1);read(data,offset+5);compressed=data.array();
        }
        if(verify&&!expected.equals(identity(expected.x,expected.z)))throw new SourceChangedException("Region changed while reading");
        if(codec<1||codec>3)throw new IOException("Unsupported Anvil compression "+codec);
        return new Encoded(expected,codec,compressed);
    }
    private static byte[] limited(InputStream input,int limit)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192];int n;
        while((n=input.read(buffer))!=-1){
            if(n>limit-out.size())throw new IOException("Chunk NBT exceeds limit");
            out.write(buffer,0,n);
        }
        return out.toByteArray();
    }
    @Override public void close()throws IOException{if(!closed){closed=true;try{channel.close();}finally{decoder.close();}}}
}
