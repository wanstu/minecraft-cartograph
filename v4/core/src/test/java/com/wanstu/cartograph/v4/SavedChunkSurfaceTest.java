package com.wanstu.cartograph.v4;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class SavedChunkSurfaceTest{
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);}
    static void tag(DataOutputStream out,int type,String name)throws IOException{out.writeByte(type);out.writeUTF(name);}
    static void str(DataOutputStream out,String name,String value)throws IOException{tag(out,8,name);out.writeUTF(value);}
    static void integer(DataOutputStream out,String name,int value)throws IOException{tag(out,3,name);out.writeInt(value);}
    static long[] pack(int width,int size,java.util.function.IntUnaryOperator values){
        int per=64/width;long[] words=new long[(size+per-1)/per];
        for(int i=0;i<size;i++)words[i/per]|=(long)values.applyAsInt(i)<<((i%per)*width);
        return words;
    }
    static void longs(DataOutputStream out,String name,long[] values)throws IOException{
        tag(out,12,name);out.writeInt(values.length);for(long v:values)out.writeLong(v);
    }
    static void end(DataOutputStream out)throws IOException{out.writeByte(0);}
    static byte[] fixture()throws IOException{return fixture("minecraft:full",-2,3);}
    static byte[] fixture(String status)throws IOException{return fixture(status,-2,3);}
    static byte[] fixture(String status,int x,int z)throws IOException{
        return fixture(status,x,z,false);
    }
    static byte[] fixture(String status,int x,int z,boolean uniform)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)){
            tag(out,10,"");
            integer(out,"DataVersion",3955);integer(out,"xPos",x);integer(out,"zPos",z);str(out,"Status",status);
            // Unknown fields and nested structures must be safely skipped.
            tag(out,10,"Ignored");tag(out,9,"list");out.writeByte(10);out.writeInt(1);str(out,"dummy","test");end(out);end(out);
            tag(out,10,"Heightmaps");
            longs(out,"WORLD_SURFACE",pack(5,256,i->i==255?0:4));
            longs(out,"OCEAN_FLOOR",pack(5,256,i->i==255?0:2));
            longs(out,"MOTION_BLOCKING_NO_LEAVES",pack(5,256,i->i==255?0:3));
            end(out);
            tag(out,9,"sections");out.writeByte(10);out.writeInt(1);
            tag(out,1,"Y");out.writeByte(-1);
            tag(out,10,"block_states");
            tag(out,9,"palette");out.writeByte(10);out.writeInt(2);
            str(out,"Name","minecraft:grass_block");
            tag(out,10,"Properties");str(out,"snowy","false");end(out);end(out);
            str(out,"Name","test:ordered");
            tag(out,10,"Properties");str(out,"z","2");str(out,"a","1");end(out);end(out);
            longs(out,"data",pack(4,4096,i->uniform?0:i&1));end(out);
            tag(out,10,"biomes");tag(out,9,"palette");out.writeByte(8);out.writeInt(2);out.writeUTF("minecraft:plains");out.writeUTF("minecraft:river");
            longs(out,"data",pack(1,64,i->uniform?0:i&1));end(out);end(out);end(out);
        }
        return bytes.toByteArray();
    }
    static byte[] withStarts(byte[] base,int x,int z)throws IOException{
        var bytes=new ByteArrayOutputStream();bytes.write(base,0,base.length-1);
        try(var out=new DataOutputStream(bytes)){
            tag(out,10,"structures");tag(out,10,"starts");
            tag(out,10,"minecraft:village_plains");
            str(out,"id","minecraft:village_plains");integer(out,"ChunkX",x);integer(out,"ChunkZ",z);
            tag(out,9,"Children");out.writeByte(10);out.writeInt(2);
            str(out,"id","ignored_piece");tag(out,11,"BB");out.writeInt(6);for(int v:new int[]{-40,64,48,-20,75,60})out.writeInt(v);end(out);
            str(out,"id","ignored_piece");tag(out,11,"BB");out.writeInt(6);for(int v:new int[]{-22,60,60,-10,72,80})out.writeInt(v);end(out);end(out);
            tag(out,10,"minecraft:stronghold");str(out,"id","INVALID");end(out);
            end(out);tag(out,10,"References");longs(out,"minecraft:monument",new long[]{42});end(out);end(out);end(out);
        }
        return bytes.toByteArray();
    }
    public static void main(String[] args)throws Exception{
        var snapshotColumns=new SavedChunkSurface.Column[256];
        var immutableColumn=new SavedChunkSurface.Column("test:block","test:biome",12,11,10);
        snapshotColumns[0]=immutableColumn;
        var immutableSnapshot=new SavedChunkSurface.Snapshot(0,0,1,snapshotColumns);
        snapshotColumns[0]=null;
        var exposed=immutableSnapshot.columns();exposed[0]=null;
        check(immutableSnapshot.column(0)==immutableColumn,"snapshot single-column accessor remains encapsulated");
        byte[] bytes=fixture();
        check(SavedChunkSurface.decode(withStarts(bytes,-2,3),-2,3,-16,16).starts().equals(List.of(new StructureIndex.Start("minecraft:village_plains",-2,3,-25,64,true))),"real start only, references and invalid excluded");
        try{SavedChunkSurface.decode(withStarts(bytes,-1,3),-2,3,-16,16);throw new AssertionError("mismatched start");}catch(IOException expected){}
        // Selected compound keys must still reject malformed modified UTF,
        // even if the key would otherwise be ignored.
        var malformedKey=new ByteArrayOutputStream();
        malformedKey.write(bytes,0,bytes.length-1);
        try(var out=new DataOutputStream(malformedKey)){
            out.writeByte(1);out.writeShort(1);out.writeByte(0xff);out.writeByte(0);out.writeByte(0);
        }
        try{SavedChunkSurface.decode(malformedKey.toByteArray(),-2,3,-16,16);throw new AssertionError("malformed ignored key");}catch(IOException expected){}
        // DataInputStream accepts two-byte modified UTF for ASCII characters.
        // An alternate encoding of a selected key must not bypass duplicate checking.
        var duplicateKey=new ByteArrayOutputStream();
        duplicateKey.write(bytes,0,bytes.length-1);
        try(var out=new DataOutputStream(duplicateKey)){
            out.writeByte(3);out.writeShort(5);out.writeByte(0xc1);out.writeByte(0xb8);out.writeBytes("Pos");out.writeInt(-2);out.writeByte(0);
        }
        try{SavedChunkSurface.decode(duplicateKey.toByteArray(),-2,3,-16,16);throw new AssertionError("alternate encoding duplicate key");}catch(IOException expected){}
        // Duplicate section header fields must still be rejected after removing maps.
        byte[] sectionY={1,0,1,89,(byte)-1};
        int yAt=-1;
        for(int i=0;i<=bytes.length-sectionY.length;i++){
            if(Arrays.equals(bytes,i,i+sectionY.length,sectionY,0,sectionY.length)){yAt=i;break;}
        }
        check(yAt>=0,"section Y fixture");
        var duplicateY=new ByteArrayOutputStream();
        duplicateY.write(bytes,0,yAt);duplicateY.write(sectionY);duplicateY.write(bytes,yAt,bytes.length-yAt);
        try{SavedChunkSurface.decode(duplicateY.toByteArray(),-2,3,-16,16);throw new AssertionError("duplicate section Y");}catch(IOException expected){}
        var missingY=new ByteArrayOutputStream();
        missingY.write(bytes,0,yAt);missingY.write(bytes,yAt+sectionY.length,bytes.length-yAt-sectionY.length);
        try{SavedChunkSurface.decode(missingY.toByteArray(),-2,3,-16,16);throw new AssertionError("missing section Y");}catch(IOException expected){}
        var padded=new byte[bytes.length+19];System.arraycopy(bytes,0,padded,11,bytes.length);
        check(SavedChunkSurface.decode(padded,11,bytes.length,-2,3,-16,16).column(0)
            .equals(SavedChunkSurface.decode(bytes,-2,3,-16,16).column(0)),"decode immutable byte slice without copying");
        try(var decoder=new AnvilRegionReader.Decoder()){
            var identity=new AnvilRegionReader.SavedChunk(-2,3,2,1,0);
            var compressed=new ByteArrayOutputStream();
            try(var z=new java.util.zip.DeflaterOutputStream(compressed)){z.write(bytes);}
            var first=decoder.inflateSurface(identity,compressed.toByteArray(),0,compressed.size(),-16,16);
            try{decoder.inflateSurface(identity,new byte[]{0,1,2},0,3,-16,16);throw new AssertionError("invalid zlib accepted");}catch(IOException expected){}
            var again=decoder.inflateSurface(identity,compressed.toByteArray(),0,compressed.size(),-16,16);
            check(Arrays.equals(first.columns(),again.columns())&&Arrays.equals(first.columns(),SavedChunkSurface.decode(bytes,-2,3,-16,16).columns()),"direct zlib parity, scratch lifetime and failure recovery");
            var gzip=new ByteArrayOutputStream();
            try(var z=new java.util.zip.GZIPOutputStream(gzip)){z.write(bytes);}
            check(Arrays.equals(first.columns(),decoder.decodeSurface(identity,1,gzip.toByteArray(),0,gzip.size(),-16,16).columns()),"gzip surface parity");
            check(Arrays.equals(first.columns(),decoder.decodeSurface(identity,3,padded,11,bytes.length,-16,16).columns()),"raw slice surface parity");
        }
        var s=SavedChunkSurface.decode(bytes,-2,3,-16,16);
        var flat=SavedChunkSurface.decode(fixture("minecraft:full",-2,3,true),-2,3,-16,16);
        check(flat.column(0)==flat.column(1)&&flat.column(0)==flat.column(254)&&flat.column(255)==null,"immutable identical column reuse preserves unknown coverage");
        check(s.column(0)!=s.column(1),"distinct material facts must not alias");
        var c=s.columns();
        check(c[0].material().equals("minecraft:grass_block[snowy=false]")&&c[0].biome().equals("minecraft:plains"),"first palette");
        check(c[1].material().equals("test:ordered[a=1,z=2]")&&c[4].biome().equals("minecraft:river"),"state properties and biome indices");
        check(c[0].surfaceY()==-13&&c[0].reliefY()==-14&&c[0].oceanFloorY()==-15&&c[255]==null,"heightmaps and unknown");
        c[0]=null;check(s.columns()[0]!=null,"immutable snapshot");
        try{SavedChunkSurface.decode(bytes,-1,3,-16,16);throw new AssertionError("wrong coords");}catch(IOException expected){}
        try{SavedChunkSurface.decode(Arrays.copyOf(bytes,bytes.length-1),-2,3,-16,16);throw new AssertionError("truncated");}catch(IOException expected){}
        try{SavedChunkSurface.decode(fixture("minecraft:noise"),-2,3,-16,16);throw new AssertionError("protochunk");}catch(SavedChunkSurface.NotFullyGeneratedException expected){}
        var extra=new ByteArrayOutputStream();extra.write(bytes,0,bytes.length-1);
        try(var out=new DataOutputStream(extra)){
            for(int type=1;type<=6;type++){
                tag(out,9,"ignored"+type);out.writeByte(type);out.writeInt(1024);
                int width=switch(type){case 1->1;case 2->2;case 3,5->4;default->8;};
                out.write(new byte[1024*width]);
            }
            end(out);
        }
        check(Arrays.equals(s.columns(),SavedChunkSurface.decode(extra.toByteArray(),-2,3,-16,16).columns()),"bulk skip primitive lists parity");
        var broken=new ByteArrayOutputStream();broken.write(bytes,0,bytes.length-1);
        try(var out=new DataOutputStream(broken)){
            tag(out,9,"truncated");out.writeByte(4);out.writeInt(16);out.write(new byte[16]);end(out);
        }
        try{SavedChunkSurface.decode(broken.toByteArray(),-2,3,-16,16);throw new AssertionError("truncated primitive list");}catch(IOException expected){}
        var excessive=new ByteArrayOutputStream();excessive.write(bytes,0,bytes.length-1);
        try(var out=new DataOutputStream(excessive)){
            tag(out,9,"excessive");out.writeByte(1);out.writeInt(1000000);out.write(new byte[1000000]);end(out);
        }
        try{SavedChunkSurface.decode(excessive.toByteArray(),-2,3,-16,16);throw new AssertionError("bulk list exceeds node budget");}catch(IOException expected){}
        // Replace a known ASCII palette property with modified UTF-8 data.
        // This exercises the non-ASCII fallback without changing the fixture schema.
        var utfBytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(utfBytes)){out.writeUTF("snowy");out.writeUTF("雪"+(char)0+"😀");}
        var oldBytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(oldBytes)){out.writeUTF("snowy");out.writeUTF("false");}
        byte[] old=oldBytes.toByteArray();
        int offset=-1;
        for(int i=0;i<=bytes.length-old.length;i++)if(Arrays.equals(bytes,i,i+old.length,old,0,old.length)){offset=i;break;}
        check(offset>=0,"UTF fixture offset");
        var unicode=new ByteArrayOutputStream();
        unicode.write(bytes,0,offset);unicode.write(utfBytes.toByteArray());unicode.write(bytes,offset+old.length,bytes.length-offset-old.length);
        check(SavedChunkSurface.decode(unicode.toByteArray(),-2,3,-16,16).columns()[0].material().equals("minecraft:grass_block[snowy=雪"+(char)0+"😀]"),"modified UTF8 NUL and surrogate pair");
        byte[] malformed=unicode.toByteArray();
        malformed[offset+2+5+2]=(byte)0xff;
        try{SavedChunkSurface.decode(malformed,-2,3,-16,16);throw new AssertionError("malformed UTF accepted");}catch(UTFDataFormatException expected){}
        System.out.println("PASS: actual NBT schema, packed height/state/biome indices, canonical properties, unknown columns, bounds and malformed rejection");
    }
}
