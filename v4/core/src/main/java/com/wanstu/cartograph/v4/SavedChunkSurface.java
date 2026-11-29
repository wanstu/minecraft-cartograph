package com.wanstu.cartograph.v4;

import java.io.*;
import java.util.*;

/** Bounded decoder of modern 1.21.x chunk NBT, without Minecraft classes. */
public final class SavedChunkSurface {
    private SavedChunkSurface(){}
    /** Normal protochunk state; not a corrupt or fully generated map source. */
    public static final class NotFullyGeneratedException extends IOException{
        public NotFullyGeneratedException(String status){super("Chunk not fully generated: "+status);}
    }
    public record Column(String material,String biome,int surfaceY,int reliefY,int oceanFloorY){}
    public record Snapshot(int x,int z,int dataVersion,Column[] columns,List<StructureIndex.Start> starts){
        public Snapshot(int x,int z,int dataVersion,Column[] columns){this(x,z,dataVersion,columns,List.of());}
        public Snapshot{columns=columns.clone();starts=List.copyOf(starts);}
        @Override public Column[] columns(){return columns.clone();}
        /** Read one immutable column without cloning the complete 256-entry array. */
        public Column column(int index){return columns[index];}
    }
    private static final int LIMIT=32*1024*1024, MAX_DEPTH=64, MAX_NODES=1_000_000;
    private static final String[] ROOT={"DataVersion","xPos","zPos","Status","Heightmaps","sections","structures"};
    private static final String[] HEIGHTS={"WORLD_SURFACE","OCEAN_FLOOR","MOTION_BLOCKING_NO_LEAVES"};
    private static final String[] SECTION={"Y","block_states","biomes"};
    private static final String[] PALETTE={"palette","data"}, STARTS={"starts"}, START={"id","ChunkX","ChunkZ","Children"}, PIECE={"BB"};
    private record Bits(long[] data,int bits,int size){
        Bits{
            if(bits<1||bits>32||size<1||data.length!=(size+64/bits-1)/(64/bits))
                throw new IllegalArgumentException("Packed array length");
        }
        int at(int i){
            if(i<0||i>=size)throw new IllegalArgumentException("Packed index");
            int per=64/bits;return (int)((data[i/per]>>>((i%per)*bits))&((1L<<bits)-1));
        }
    }
    /** Raw NBT compound span; unused underground palettes need no object tree. */
    private record Slice(int offset,int length){}
    /** Only three fields are retained per vertical section. The palette
     * payloads are still validated/skipped before the surface is selected. */
    private record SectionHeader(Object y,Object block,Object biome){}
    private static Map<String,Object> paletteCompound(Object value,byte[] nbt)throws IOException{
        if(value==null)return null;
        if(!(value instanceof Slice slice))throw new IOException("Expected palette compound");
        var in=new Cursor(nbt,slice.offset,slice.length);
        var result=new Reader(in,slice.length).compound(0,PALETTE);
        if(in.available()!=0)throw new IOException("Palette trailing data");
        return result;
    }
    private record Section(String[] states,Bits stateIndices,String[] biomes,Bits biomeIndices){
        String state(int x,int y,int z)throws IOException{
            if(states==null)return "minecraft:air";
            int index=stateIndices==null?0:stateIndices.at(((y&15)*16+z)*16+x);
            if(index<0||index>=states.length)throw new IOException("Block palette index");
            return states[index];
        }
        String biome(int x,int y,int z)throws IOException{
            if(biomes==null)return null;
            int index=biomeIndices==null?0:biomeIndices.at((((y&15)>>2)*4+(z>>2))*4+(x>>2));
            if(index<0||index>=biomes.length)throw new IOException("Biome palette index");
            return biomes[index];
        }
    }
    public static Snapshot decode(byte[] nbt,int expectedX,int expectedZ,int minY,int height)throws IOException{
        return decode(nbt,0,nbt.length,expectedX,expectedZ,minY,height);
    }
    /** Parses an immutable caller-owned byte slice without copying it first. */
    static Snapshot decode(byte[] nbt,int offset,int length,int expectedX,int expectedZ,int minY,int height)throws IOException{
        if(length>LIMIT||height<16||height>4096||height%16!=0||minY%16!=0)
            throw new IOException("Chunk bounds");
        try{
            Objects.checkFromIndexSize(offset,length,nbt.length);
            var in=new Cursor(nbt,offset,length);
            int maxY=Math.addExact(minY,height);
            Reader reader=new Reader(in,Math.addExact(offset,length));
            if(in.readUnsignedByte()!=10)throw new IOException("NBT root");
            in.readUTF();
            Map<String,Object> root=reader.compound(0,ROOT);
            if(in.available()!=0)throw new IOException("NBT trailing data");
            if(number(root,"xPos")!=expectedX||number(root,"zPos")!=expectedZ)throw new IOException("Chunk coordinate mismatch");
            int version=number(root,"DataVersion");
            if(version<3953||version>3955)throw new IOException("Unsupported 1.21/1.21.1 chunk DataVersion "+version);
            Object status=root.get("Status");
            if(!(status instanceof String statusKey))throw new IOException("Missing chunk generation status");
            if(!"minecraft:full".equals(statusKey)&&!"full".equals(statusKey))throw new NotFullyGeneratedException(statusKey);
            Map<String,Object> hm=compound(root.get("Heightmaps"));
            int width=32-Integer.numberOfLeadingZeros(height);
            Bits surface=new Bits(longs(hm,"WORLD_SURFACE"),width,256);
            Bits relief=new Bits(longs(hm,"MOTION_BLOCKING_NO_LEAVES"),width,256);
            Bits floor=new Bits(longs(hm,"OCEAN_FLOOR"),width,256);
            int sectionCount=height/16,baseSection=Math.floorDiv(minY,16);
            boolean[] needed=new boolean[sectionCount],seen=new boolean[sectionCount];
            int[] tops=new int[256];
            for(int i=0;i<256;i++){
                int top=surface.at(i);tops[i]=top;
                if(top<0||top>height)throw new IOException("Heightmap range");
                if(top>0)needed[(top-1)>>>4]=true;
            }
            Section[] sections=new Section[sectionCount];
            for(Object o:list(root.get("sections"))){
                if(!(o instanceof SectionHeader s)||!(s.y instanceof Number y))throw new IOException("Missing numeric Y");
                int sy=y.intValue();
                if(sy<baseSection||sy>=Math.floorDiv(maxY,16))continue;
                int slot=sy-baseSection;
                if(seen[slot])throw new IOException("Duplicate section");
                seen[slot]=true;
                if(!needed[slot])continue;
                Map<String,Object> block=paletteCompound(s.block,nbt),biome=paletteCompound(s.biome,nbt);
                String[] states=null,biomes=null;Bits si=null,bi=null;
                if(block!=null){
                    List<?> palette=list(block.get("palette"));
                    if(palette.isEmpty()||palette.size()>4096)throw new IOException("Block palette size");
                    states=new String[palette.size()];
                    for(int i=0;i<states.length;i++)states[i]=stateKey(compound(palette.get(i)));
                    if(states.length>1)si=new Bits(longs(block,"data"),Math.max(4,bits(states.length)),4096);
                }
                if(biome!=null){
                    List<?> palette=list(biome.get("palette"));
                    if(palette.isEmpty()||palette.size()>64)throw new IOException("Biome palette size");
                    biomes=new String[palette.size()];
                    for(int i=0;i<biomes.length;i++){
                        if(!(palette.get(i) instanceof String key))throw new IOException("Biome key");
                        biomes[i]=key;
                    }
                    if(biomes.length>1)bi=new Bits(longs(biome,"data"),bits(biomes.length),64);
                }
                sections[slot]=new Section(states,si,biomes,bi);
            }
            Column[] columns=new Column[256];
            Column previous=null;
            for(int i=0;i<256;i++){
                int top=tops[i],r=relief.at(i),f=floor.at(i);
                if(top<0||top>height||r<0||r>height||f<0||f>height)throw new IOException("Heightmap range");
                if(top==0)continue;
                int y=minY+top-1,x=i&15,z=i>>>4;
                Section s=sections[(top-1)>>>4];
                if(s==null||s.states==null)throw new IOException("Missing surface block section");
                String state=s.state(x,y,z);
                String biome=s.biome(x,y,z);
                if(biome==null)throw new IOException("Missing surface biome");
                int reliefY=r==0?GeographicPyramid.UNKNOWN_HEIGHT:minY+r-1;
                int floorY=f==0?GeographicPyramid.UNKNOWN_HEIGHT:minY+f-1;
                // Adjacent identical immutable facts may share one object. Use
                // palette identity as a cheap conservative test, not an estimate.
                if(previous==null||previous.surfaceY()!=y||previous.reliefY()!=reliefY||
                    previous.oceanFloorY()!=floorY||previous.material()!=state||previous.biome()!=biome)
                    previous=new Column(state,biome,y,reliefY,floorY);
                columns[i]=previous;
            }
            return new Snapshot(expectedX,expectedZ,version,columns,starts(root,expectedX,expectedZ));
        }catch(IllegalArgumentException|ArithmeticException e){throw new IOException("Invalid chunk NBT",e);}
    }
    private static List<StructureIndex.Start> starts(Map<String,Object> root,int x,int z)throws IOException{
        var structures=optionalCompound(root.get("structures"));
        if(structures==null)return List.of();
        var starts=optionalCompound(structures.get("starts"));
        if(starts==null)return List.of();
        if(starts.size()>128)throw new IOException("Structure start count");
        List<StructureIndex.Start> out=new ArrayList<>();
        for(var entry:starts.entrySet()){
            var start=compound(entry.getValue());
            if(!(start.get("id") instanceof String id))throw new IOException("Structure start id");
            if(id.equals("INVALID")||id.equals("minecraft:empty"))continue;
            if(number(start,"ChunkX")!=x||number(start,"ChunkZ")!=z)throw new IOException("Structure start coordinates");
            try{
                var footprint=new StructureIndex.Footprint();
                if(start.get("Children") instanceof List<?> pieces){
                    for(Object piece:pieces){
                        Object box=compound(piece).get("BB");
                        if(box instanceof int[] bb&&bb.length==6&&bb[1]<=bb[4])
                            footprint.add(bb[0],bb[2],bb[3],bb[5]);
                        else footprint.invalidate();
                    }
                }
                out.add(footprint.finish(entry.getKey(),x,z));
            }
            catch(IllegalArgumentException ex){throw new IOException("Structure key",ex);}
        }
        return List.copyOf(out);
    }
    private static int bits(int n){return 32-Integer.numberOfLeadingZeros(n-1);}
    private static int number(Map<String,Object> m,String k)throws IOException{
        if(m.get(k) instanceof Number n)return n.intValue();
        throw new IOException("Missing numeric "+k);
    }
    private static long[] longs(Map<String,Object> m,String k)throws IOException{
        if(m.get(k) instanceof long[] v)return v;
        throw new IOException("Missing long array "+k);
    }
    @SuppressWarnings("unchecked")
    private static Map<String,Object> compound(Object o)throws IOException{
        if(o instanceof Map<?,?> m)return (Map<String,Object>)m;
        throw new IOException("Missing NBT compound");
    }
    private static Map<String,Object> optionalCompound(Object o)throws IOException{return o==null?null:compound(o);}
    private static List<?> list(Object o)throws IOException{
        if(o instanceof List<?> l)return l;
        throw new IOException("Missing NBT list");
    }
    private static String stateKey(Map<String,Object> state)throws IOException{
        if(!(state.get("Name") instanceof String name)||name.isBlank())throw new IOException("Block state name");
        var properties=optionalCompound(state.get("Properties"));
        if(properties==null||properties.isEmpty())return name;
        StringJoiner out=new StringJoiner(",",name+"[","]");
        for(var e:new TreeMap<>(properties).entrySet()){
            if(!(e.getValue() instanceof String value))throw new IOException("State property");
            out.add(e.getKey()+"="+value);
        }
        return out.toString();
    }
    /** Bounds-checked view over the original NBT array. Slice offsets stay relative
     * to their enclosing reader, and no mutable backing data escapes the decoder. */
    private static final class Cursor{
        final byte[] data;final int end;int pos;
        Cursor(byte[] data,int offset,int length){
            Objects.checkFromIndexSize(offset,length,data.length);
            this.data=data;pos=offset;end=offset+length;
        }
        int available(){return end-pos;}
        private void require(int n)throws EOFException{
            if(n<0||n>end-pos)throw new EOFException("Incomplete NBT");
        }
        int readUnsignedByte()throws IOException{require(1);return data[pos++]&255;}
        byte readByte()throws IOException{return (byte)readUnsignedByte();}
        int readUnsignedShort()throws IOException{
            require(2);int v=((data[pos]&255)<<8)|(data[pos+1]&255);pos+=2;return v;
        }
        short readShort()throws IOException{return (short)readUnsignedShort();}
        int readInt()throws IOException{
            require(4);int p=pos;pos+=4;
            return (data[p]&255)<<24|(data[p+1]&255)<<16|(data[p+2]&255)<<8|(data[p+3]&255);
        }
        long readLong()throws IOException{
            require(8);return ((long)readInt()<<32)|Integer.toUnsignedLong(readInt());
        }
        float readFloat()throws IOException{return Float.intBitsToFloat(readInt());}
        double readDouble()throws IOException{return Double.longBitsToDouble(readLong());}
        void skipNBytes(long n)throws IOException{
            if(n<0||n>available())throw new EOFException("Incomplete NBT skip");
            pos+=(int)n;
        }
        void readFully(byte[] target)throws IOException{
            require(target.length);System.arraycopy(data,pos,target,0,target.length);pos+=target.length;
        }
        long[] readLongs(int n)throws IOException{
            int bytes=Math.multiplyExact(n,8);require(bytes);long[] out=new long[n];
            java.nio.ByteBuffer.wrap(data,pos,bytes).asLongBuffer().get(out);pos+=bytes;return out;
        }
        String readUTF()throws IOException{return readSelectedUTF(null);}
        /** Known field names reuse canonical strings. Unknown ASCII names need
         * no allocation; non-ASCII still undergoes JDK modified-UTF validation. */
        String readSelectedUTF(String[] selected)throws IOException{
            int n=readUnsignedShort();require(n);int start=pos;pos+=n;
            if(selected!=null){
                for(String key:selected){
                    if(key.length()!=n)continue;
                    int i=0;
                    while(i<n&&(data[start+i]&255)==key.charAt(i))i++;
                    if(i==n)return key;
                }
            }
            boolean ascii=true;
            for(int i=start;i<pos;i++)if(data[i]<0){ascii=false;break;}
            if(ascii)return selected==null?new String(data,start,n,java.nio.charset.StandardCharsets.ISO_8859_1):null;
            // Java modified UTF-8, including encoded NUL and surrogate pairs.
            try(var in=new DataInputStream(new ByteArrayInputStream(data,start-2,n+2))){
                String key=in.readUTF();
                if(selected==null)return key;
                for(String candidate:selected)if(candidate.equals(key))return candidate;
                return null;
            }
        }
    }
    private static final class Reader{
        final Cursor in;final int length;int nodes;
        Reader(Cursor in,int length){this.in=in;this.length=length;}
        private void visit(int depth)throws IOException{
            if(depth>MAX_DEPTH||++nodes>MAX_NODES)throw new IOException("NBT complexity limit");
        }
        private int count(int size)throws IOException{
            int n=in.readInt();if(n<0||n>LIMIT/size||n>(in.available()/size))throw new IOException("NBT array bounds");return n;
        }
        Map<String,Object> compound(int depth,String[] keep)throws IOException{
            visit(depth);Map<String,Object> m=new HashMap<>();
            while(true){
                int type=in.readUnsignedByte();if(type==0)return m;
                String key=in.readSelectedUTF(keep);
                if(key==null){skip(type,depth+1);continue;}
                Object value;
                if(depth==0&&key.equals("Heightmaps")&&type==10)value=compound(depth+1,HEIGHTS);
                else if(depth==0&&key.equals("sections")&&type==9)value=sections(depth+1);
                else if(depth==0&&key.equals("structures")&&type==10)value=compound(depth+1,STARTS);
                else if(depth==1&&key.equals("starts")&&type==10)value=structureStarts(depth+1);
                else if(depth==3&&key.equals("Children")&&type==9)value=structurePieces(depth+1);
                else value=value(type,depth+1);
                if(m.put(key,value)!=null)throw new IOException("Duplicate NBT key");
            }
        }
        private Map<String,Object> structureStarts(int depth)throws IOException{
            visit(depth);Map<String,Object> out=new HashMap<>();
            while(true){
                int type=in.readUnsignedByte();if(type==0)return out;
                String key=in.readUTF();
                if(type!=10||out.size()>=128||out.put(key,compound(depth+1,START))!=null)
                    throw new IOException("Structure start compound");
            }
        }
        private List<?> structurePieces(int depth)throws IOException{
            visit(depth);int type=in.readUnsignedByte(),n=count(1);
            if(n>MAX_NODES||(type==0&&n!=0))throw new IOException("Structure piece list");
            if(type!=10||n>4096){for(int i=0;i<n;i++)skip(type,depth+1);return List.of();}
            List<Object> pieces=new ArrayList<>(n);
            for(int i=0;i<n;i++)pieces.add(compound(depth+1,PIECE));
            return pieces;
        }
        private List<?> sections(int depth)throws IOException{
            visit(depth);int type=in.readUnsignedByte(),n=count(1);
            if(type!=10||n>512)throw new IOException("Section list");
            List<SectionHeader> l=new ArrayList<>(n);
            for(int i=0;i<n;i++)l.add(sectionHeader(depth+1));
            return l;
        }
        private SectionHeader sectionHeader(int depth)throws IOException{
            visit(depth);Object y=null,block=null,biome=null;int seen=0;
            while(true){
                int type=in.readUnsignedByte();if(type==0)return new SectionHeader(y,block,biome);
                String key=in.readSelectedUTF(SECTION);
                if(key==null){skip(type,depth+1);continue;}
                int field=switch(key){case "Y"->1;case "block_states"->2;case "biomes"->4;default->throw new AssertionError(key);};
                Object item;
                if(field!=1&&type==10){
                    int start=length-in.available();
                    skip(type,depth+1);item=new Slice(start,length-in.available()-start);
                }else item=value(type,depth+1);
                if((seen&field)!=0)throw new IOException("Duplicate NBT key");
                seen|=field;
                switch(field){case 1->y=item;case 2->block=item;case 4->biome=item;default->throw new AssertionError(field);}
            }
        }
        private Object value(int type,int depth)throws IOException{
            visit(depth);
            return switch(type){
                case 1 -> in.readByte();case 2 -> in.readShort();case 3 -> in.readInt();case 4 -> in.readLong();
                case 5 -> in.readFloat();case 6 -> in.readDouble();
                case 7 -> {byte[] b=new byte[count(1)];in.readFully(b);yield b;}
                case 8 -> in.readUTF();
                case 9 -> {
                    int t=in.readUnsignedByte(),n=count(1);
                    if(n>MAX_NODES||(t==0&&n!=0))throw new IOException("NBT list size");
                    List<Object> l=new ArrayList<>(n);
                    for(int i=0;i<n;i++)l.add(value(t,depth+1));yield l;
                }
                case 10 -> compound(depth+1,null);
                case 11 -> {int[] a=new int[count(4)];for(int i=0;i<a.length;i++)a[i]=in.readInt();yield a;}
                case 12 -> in.readLongs(count(8));
                default -> throw new IOException("Invalid NBT type "+type);
            };
        }
        private void skip(int type,int depth)throws IOException{
            visit(depth);
            switch(type){
                case 1 -> in.skipNBytes(1);case 2 -> in.skipNBytes(2);
                case 3,5 -> in.skipNBytes(4);case 4,6 -> in.skipNBytes(8);
                case 7 -> in.skipNBytes(count(1));case 8 -> in.skipNBytes(in.readUnsignedShort());
                case 9 -> {
                    int t=in.readUnsignedByte(),n=count(1);
                    if(n>MAX_NODES||(t==0&&n!=0))throw new IOException("NBT list size");
                    int width=switch(t){case 1->1;case 2->2;case 3,5->4;case 4,6->8;default->0;};
                    if(width!=0&&n!=0){
                        // Preserve exactly the scalar visit/depth budget while
                        // skipping contiguous primitive lists in one operation.
                        if(depth+1>MAX_DEPTH||n>MAX_NODES-nodes)throw new IOException("NBT complexity limit");
                        nodes+=n;
                        in.skipNBytes((long)n*width);
                    }else for(int i=0;i<n;i++)skip(t,depth+1);
                }
                case 10 -> {while(true){int t=in.readUnsignedByte();if(t==0)break;in.skipNBytes(in.readUnsignedShort());skip(t,depth+1);}}
                case 11 -> in.skipNBytes((long)count(4)*4);case 12 -> in.skipNBytes((long)count(8)*8);
                default -> throw new IOException("Invalid NBT type "+type);
            }
        }
    }
}
