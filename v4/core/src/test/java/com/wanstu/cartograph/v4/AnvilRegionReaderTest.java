package com.wanstu.cartograph.v4;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.*;
import java.util.zip.*;
public final class AnvilRegionReaderTest {
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);}
    static void reject(IO action)throws Exception{try{action.run();throw new AssertionError("accepted invalid region");}catch(IOException expected){}}
    interface IO{void run()throws Exception;}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("cartograph-anvil-");
        try{
            Path path=dir.resolve("r.-1.2.mca");
            byte[] nbt={10,0,0,0};
            ByteArrayOutputStream buffer=new ByteArrayOutputStream();
            try(var z=new DeflaterOutputStream(buffer)){z.write(nbt);}
            byte[] compressed=buffer.toByteArray();
            try(var out=new RandomAccessFile(path.toFile(),"rw")){
                out.setLength(5*4096);
                out.writeInt((2<<8)|1);out.writeInt((3<<8)|1);out.writeInt((4<<8)|1);
                out.seek(4096);out.writeInt(-1);out.writeInt(12);out.writeInt(13);
                out.seek(8192);out.writeInt(compressed.length+1);out.writeByte(2);out.write(compressed);
                out.seek(12288);out.writeInt(nbt.length+1);out.writeByte(3);out.write(nbt);
                out.seek(16384);out.writeInt(1);out.writeByte(128|2);
            }
            Files.write(dir.resolve("c.-30.64.mcc"),compressed);
            try(var cursor=new SavedArchiveCursor(dir)){
                var a=cursor.step(1,1);var b=cursor.step(1,1);var c=cursor.step(1,1);
                check(a.candidates().size()==1&&a.regionsOpened()==1&&b.regionsOpened()==0&&c.regionsOpened()==0,"bounded lazy discovery");
                check(cursor.step(1,1).exhausted(),"archive exhausted");
            }
            try(var region=new AnvilRegionReader(path,-1,2)){
                check(region.isCurrent(),"region source stamp at open");
                var all=region.discover();check(all.size()==3,"discovery");
                check(all.get(0).x()==-32&&all.get(0).z()==64&&all.get(0).timestamp()==4294967295L,"negative region");
                for(var e:all){check(Arrays.equals(region.load(e).nbt(),nbt),"decode");check(Arrays.equals(region.loadFrozen(e).nbt(),nbt),"frozen decode");}
                check(region.identity(-29,64)==null,"unknown");
                var payload=region.encoded(all.getFirst());
                byte[] damaged=payload.bytes();damaged[damaged.length-1]^=1;
                reject(()->region.decode(new AnvilRegionReader.Encoded(payload.identity(),2,damaged)));
                check(Arrays.equals(region.decode(payload).nbt(),nbt),"inflater recovers after corrupt payload");
                var original=region.loadFrozen(all.getFirst());
                region.loadFrozen(all.get(1));
                check(Arrays.equals(original.nbt(),nbt),"returned payload never aliases reusable scratch");
                try(var out=new RandomAccessFile(path.toFile(),"rw")){out.seek(4096);out.writeInt(42);}
                check(!region.isCurrent(),"in-place region mutation detected");
                reject(()->region.load(all.get(0)));
                try(var out=new RandomAccessFile(path.toFile(),"rw")){out.seek(4);out.writeInt((2<<8)|1);}
                reject(region::discover);
            }
            // Exact surface and fingerprint parity for the synchronous cold-shard path.
            Path surfacePath=dir.resolve("r.0.0.mca");
            try(var out=new RandomAccessFile(surfacePath.toFile(),"rw")){
                out.setLength(8192);
                int sector=2;
                for(int i=0;i<4;i++){
                    byte[] raw=SavedChunkSurfaceTest.fixture("minecraft:full",i,0);
                    ByteArrayOutputStream buf=new ByteArrayOutputStream();
                    if(i==0)try(var zip=new GZIPOutputStream(buf)){zip.write(raw);}
                    else if(i==1||i==3)try(var zip=new DeflaterOutputStream(buf)){zip.write(raw);}
                    else buf.write(raw);
                    byte[] payload=buf.toByteArray();
                    int codec=i==0?1:i==2?3:2;
                    int sectors=i==3?1:(payload.length+5+4095)/4096;
                    out.setLength((long)(sector+sectors)*4096);
                    out.seek(i*4L);out.writeInt((sector<<8)|sectors);
                    out.seek((long)sector*4096);
                    if(i==3){out.writeInt(1);out.writeByte(128|codec);Files.write(dir.resolve("c.3.0.mcc"),payload);}
                    else{out.writeInt(payload.length+1);out.writeByte(codec);out.write(payload);}
                    sector+=sectors;
                }
            }
            try(var region=new AnvilRegionReader(surfacePath,0,0)){
                var all=region.discover();
                for(var c:all){
                    var encoded=region.encoded(c);
                    var expected=region.decodeSurface(encoded,-16,16);
                    var actual=region.verifiedSurface(c,-16,16);
                    check(Arrays.equals(expected.columns(),actual.snapshot().columns()),"exact verified columns");
                    check(expected.starts().equals(actual.snapshot().starts()),"exact verified starts");
                    check(Arrays.equals(encoded.fingerprint(),actual.hash()),"exact verified fingerprint");
                }
                try(var out=new RandomAccessFile(surfacePath.toFile(),"rw")){out.seek(4096);out.writeInt(42);}
                reject(()->region.verifiedSurface(all.getFirst(),-16,16));
            }
            // Real open Minecraft files may not pad their final sector until close.
            Path tail=dir.resolve("r.3.4.mca");
            try(var out=new RandomAccessFile(tail.toFile(),"rw")){
                out.setLength(8192);out.seek(0);out.writeInt((2<<8)|1);
                out.seek(8192);out.writeInt(compressed.length+1);out.writeByte(2);out.write(compressed);
            }
            try(var region=new AnvilRegionReader(tail,3,4)){
                var saved=region.discover().getFirst();
                check(Arrays.equals(region.load(saved).nbt(),nbt),"unpadded complete final payload");check(Arrays.equals(region.loadFrozen(saved).nbt(),nbt),"frozen unpadded payload");
                try(var out=new RandomAccessFile(tail.toFile(),"rw")){out.setLength(out.length()-1);}
                reject(region::discover);reject(()->region.load(saved));reject(()->region.loadFrozen(saved));
                try(var out=new RandomAccessFile(tail.toFile(),"rw")){
                    out.seek(0);out.writeInt((2<<8)|2);
                    out.seek(8192);out.writeInt(compressed.length+1);out.writeByte(2);out.write(compressed);
                }
                reject(region::discover); // an entire allocated sector is missing
                try(var out=new RandomAccessFile(tail.toFile(),"rw")){
                    out.seek(0);out.writeInt((2<<8)|1);out.seek(8192);out.writeInt(4096);
                }
                reject(region::discover); // length exceeds allocation
            }
            Files.delete(tail);
            Path atomic=dir.resolve("r.4.5.mca");
            try(var out=new RandomAccessFile(atomic.toFile(),"rw")){
                out.setLength(8192+4096);out.seek(0);out.writeInt((2<<8)|1);
                out.seek(8192);out.writeInt(nbt.length+1);out.writeByte(3);out.write(nbt);
            }
            AnvilRegionReader.SourceStamp stamp;
            try(var region=new AnvilRegionReader(atomic,4,5)){
                check(region.isCurrent(),"atomic source initial stamp");
                stamp=region.stamp();
            }
            // Retain only the immutable stamp, not an open channel: Windows correctly
            // refuses atomic replacement of a file held open without delete sharing.
            Path replacement=dir.resolve("replacement.tmp");Files.copy(atomic,replacement);
            Files.setLastModifiedTime(replacement,FileTime.fromMillis(stamp.modified().toMillis()+5000));
            Files.move(replacement,atomic,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            check(!stamp.isCurrent(),"atomic region replacement detected");            Files.delete(atomic);
            Path empty=Files.createFile(dir.resolve("r.5.5.mca"));
            try(var region=new AnvilRegionReader(empty,5,5)){check(region.discover().isEmpty(),"zero-length placeholder");}
            try(var cursor=new SavedArchiveCursor(List.of(empty))){
                var step=cursor.step(2,4);
                check(step.exhausted()&&step.candidates().isEmpty()&&step.failedRegions().isEmpty(),"empty placeholder does not block discovery");
            }
            // A broken region must not prevent traversal of unrelated valid files.
            Files.write(dir.resolve("r.1.1.mca"),new byte[]{1,2,3});
            try(var cursor=new SavedArchiveCursor(dir)){
                int failures=0;boolean done=false;
                for(int i=0;i<10&&!done;i++){
                    var step=cursor.step(2,4);failures+=step.failedRegions().size();done=step.exhausted();
                }
                check(done&&failures>=1,"corrupt regions reported without starvation");
            }
            System.out.println("PASS: Anvil read-only discovery, negative coords, zlib/raw/external NBT, changed identity and overlapping sector rejection");
        }finally{ScaleTest.delete(dir);}
    }
}
