package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32C;

/** Fresh V4 per-world/per-dimension custom markers. Mutations are atomic and revision-checked. */
public final class MarkerStore {
    public static final int MAX_ACTIVE=2048,MAX_TRASH=100,MAX_CUSTOM_CATEGORIES=64;
    private static final int MAGIC=0x4356344d,VERSION=3,MAX_FILE=8*1024*1024;
    public enum Icon { POINT, HOME, FLAG, MINE, PORT, FARM,
        TARGET, STAR, MAP, REGION, NORTH, BOOK, TELEPORT, VILLAGE, CITY, CASTLE, WAREHOUSE, FACTORY, SHOP, TEMPLE, TRAIN, ROAD, BRIDGE, SHIP, PORTAL, ORE, TREE, WATER, OIL, ENERGY, MOUNTAIN, CAVE, CAMP, RUINS, TREASURE, EYE, DANGER, SKULL, SHIELD, QUEST, CHECK }
    /** Built-in category ordinals are persisted and must never be reordered. */
    public enum Category { GENERAL, SETTLEMENT, TRANSPORT, RESOURCE, AGRICULTURE, LANDMARK, DANGER }
    public static final int ALL_CATEGORIES=(1<<Category.values().length)-1;
    public static int bit(Category category){return 1<<category.ordinal();}
    public static String builtinId(Category category){return "builtin:"+Objects.requireNonNull(category).name();}
    public static boolean isBuiltinId(String id){return id!=null&&id.startsWith("builtin:");}

    public record Marker(UUID id,int x,int y,int z,String name,String description,Icon icon,int color,Category category,String customCategoryId){
        public Marker(UUID id,int x,int y,int z,String name,String description,Icon icon,int color,Category category){
            this(id,x,y,z,name,description,icon,color,category,null);
        }
        public Marker(UUID id,int x,int y,int z,String name,String description,Icon icon,int color){
            this(id,x,y,z,name,description,icon,color,Category.GENERAL,null);
        }
        /** Creates a marker in a user-defined category. */
        public Marker(UUID id,int x,int y,int z,String name,String description,Icon icon,int color,String customCategoryId){
            this(id,x,y,z,name,description,icon,color,Category.GENERAL,customCategoryId);
        }
        public Marker{
            Objects.requireNonNull(id);Objects.requireNonNull(icon);Objects.requireNonNull(category);
            name=Objects.requireNonNull(name).strip();description=Objects.requireNonNull(description);
            if(customCategoryId!=null){
                try{if(!UUID.fromString(customCategoryId).toString().equals(customCategoryId))throw new IllegalArgumentException("Category ID");}
                catch(RuntimeException e){throw new IllegalArgumentException("Category ID",e);}
                if(category!=Category.GENERAL)throw new IllegalArgumentException("Custom category must use legacy fallback");
            }
            if(name.isEmpty()||name.length()>80||description.length()>512||
                Math.abs((long)x)>30_000_000||Math.abs((long)z)>30_000_000||Math.abs((long)y)>32768||
                (color&0xff000000)!=0||name.chars().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("Invalid marker");
        }
        public String categoryId(){return customCategoryId==null?builtinId(category):customCategoryId;}
        public boolean customCategory(){return customCategoryId!=null;}
    }
    public record CustomCategory(String id,String name,int color){
        public CustomCategory{
            Objects.requireNonNull(id);name=Objects.requireNonNull(name).strip();
            try{if(!UUID.fromString(id).toString().equals(id))throw new IllegalArgumentException("Category ID");}
            catch(RuntimeException e){throw new IllegalArgumentException("Category ID",e);}
            if(name.isEmpty()||name.length()>32||name.chars().anyMatch(Character::isISOControl)||(color&0xff000000)!=0)
                throw new IllegalArgumentException("Invalid custom category");
        }
        public static CustomCategory create(String name,int color){return new CustomCategory(UUID.randomUUID().toString(),name,color);}
    }
    public record Snapshot(long revision,List<Marker> active,List<Marker> trash,List<CustomCategory> categories){
        public Snapshot(long revision,List<Marker> active,List<Marker> trash){this(revision,active,trash,List.of());}
        public Snapshot{active=List.copyOf(active);trash=List.copyOf(trash);categories=List.copyOf(categories);}
        public CustomCategory category(String id){for(var c:categories)if(c.id().equals(id))return c;return null;}
    }
    public enum Action { UPSERT, DELETE, RESTORE, PURGE }
    public record Change(Action action,UUID id,Marker marker){
        public Change{Objects.requireNonNull(action);Objects.requireNonNull(id);
            if(action==Action.UPSERT?(marker==null||!id.equals(marker.id())):marker!=null)throw new IllegalArgumentException("Change");}
    }
    public enum CategoryAction { CREATE, RENAME, DELETE }
    public record CategoryChange(CategoryAction action,String id,CustomCategory category,String targetId){
        public CategoryChange{
            Objects.requireNonNull(action);Objects.requireNonNull(id);
            if(action==CategoryAction.CREATE&&(category==null||!id.equals(category.id())||targetId!=null))throw new IllegalArgumentException("Create category");
            if(action==CategoryAction.RENAME&&(category==null||!id.equals(category.id())||targetId!=null))throw new IllegalArgumentException("Rename category");
            if(action==CategoryAction.DELETE&&(category!=null||targetId==null))throw new IllegalArgumentException("Delete category");
        }
        public static CategoryChange create(CustomCategory category){return new CategoryChange(CategoryAction.CREATE,category.id(),category,null);}
        public static CategoryChange rename(CustomCategory category){return new CategoryChange(CategoryAction.RENAME,category.id(),category,null);}
        public static CategoryChange delete(String id,String targetId){return new CategoryChange(CategoryAction.DELETE,id,null,targetId);}
    }
    private final Path path;
    public MarkerStore(Path path){this.path=Objects.requireNonNull(path);}
    public Snapshot read()throws IOException{
        if(!Files.exists(path))return new Snapshot(0,List.of(),List.of());
        long size=Files.size(path);
        if(size<24||size>MAX_FILE)throw new IOException("Invalid marker file length");
        byte[] data=Files.readAllBytes(path);CRC32C crc=new CRC32C();crc.update(data,0,data.length-4);
        try(var in=new DataInputStream(new ByteArrayInputStream(data))){
            if(in.readInt()!=MAGIC)throw new IOException("Invalid marker format");
            int version=in.readInt();if(version<1||version>VERSION)throw new IOException("Invalid marker version");
            long revision=in.readLong();if(revision<1)throw new IOException("Marker revision");
            Set<UUID> ids=new HashSet<>();
            var active=readList(in,MAX_ACTIVE,ids,version);var trash=readList(in,MAX_TRASH,ids,version);
            var categories=version>=3?readCategories(in):List.<CustomCategory>of();
            Set<String> categoryIds=new HashSet<>(),categoryNames=new HashSet<>();
            for(var c:categories)if(!categoryIds.add(c.id())||!categoryNames.add(c.name().toLowerCase(Locale.ROOT)))throw new IOException("Duplicate marker category");
            for(var m:concat(active,trash))if(m.customCategory()&&!categoryIds.contains(m.customCategoryId()))throw new IOException("Missing marker category");
            if(in.readInt()!=(int)crc.getValue()||in.available()!=0)throw new IOException("Marker checksum");
            return new Snapshot(revision,active,trash,categories);
        }catch(IllegalArgumentException e){throw new IOException("Invalid marker contents",e);}
    }
    private static List<Marker> readList(DataInputStream in,int max,Set<UUID> ids,int version)throws IOException{
        int n=in.readInt();if(n<0||n>max)throw new IOException("Marker count");
        List<Marker> out=new ArrayList<>(n);
        for(int i=0;i<n;i++){
            var id=new UUID(in.readLong(),in.readLong());
            int x=in.readInt(),y=in.readInt(),z=in.readInt();String name=in.readUTF(),desc=in.readUTF();
            int icon=in.readUnsignedByte(),color=in.readInt();
            if(!ids.add(id)||icon>=Icon.values().length)throw new IOException("Marker identity/icon");
            int category=version>=2?in.readUnsignedByte():0;
            if(category>=Category.values().length)throw new IOException("Marker category");
            String custom=version>=3?in.readUTF():null;if(custom!=null&&custom.isEmpty())custom=null;
            out.add(new Marker(id,x,y,z,name,desc,Icon.values()[icon],color,Category.values()[category],custom));
        }
        return out;
    }
    private static List<CustomCategory> readCategories(DataInputStream in)throws IOException{
        int n=in.readUnsignedByte();if(n>MAX_CUSTOM_CATEGORIES)throw new IOException("Marker category count");
        List<CustomCategory> out=new ArrayList<>(n);
        for(int i=0;i<n;i++)out.add(new CustomCategory(in.readUTF(),in.readUTF(),in.readInt()));
        return out;
    }
    private static List<Marker> concat(List<Marker> a,List<Marker> b){var out=new ArrayList<Marker>(a.size()+b.size());out.addAll(a);out.addAll(b);return out;}
    /** Single IO owner required. A failed mutation never acknowledges an uncommitted snapshot. */
    public Snapshot apply(long expected,Change change)throws IOException{
        Snapshot old=read();
        if(old.revision()!=expected)throw new IllegalStateException("Markers changed; reload and retry");
        List<Marker> active=new ArrayList<>(old.active()),trash=new ArrayList<>(old.trash());
        int a=index(active,change.id()),t=index(trash,change.id());
        switch(change.action()){
            case UPSERT -> {
                if(t>=0)throw new IllegalStateException("Restore deleted marker first");
                if(change.marker().customCategory()&&old.category(change.marker().customCategoryId())==null)throw new IllegalStateException("Marker category not found");
                if(a>=0){if(active.get(a).equals(change.marker()))return old;active.set(a,change.marker());}
                else {if(active.size()>=MAX_ACTIVE)throw new IllegalStateException("Marker limit");active.add(change.marker());}
            }
            case DELETE -> {if(a<0)throw new IllegalStateException("Marker not found");trash.add(0,active.remove(a));if(trash.size()>MAX_TRASH)trash.removeLast();}
            case RESTORE -> {if(t<0||active.size()>=MAX_ACTIVE)throw new IllegalStateException("Cannot restore marker");active.add(trash.remove(t));}
            case PURGE -> {if(t<0)throw new IllegalStateException("Deleted marker not found");trash.remove(t);}
        }
        Snapshot next=new Snapshot(Math.incrementExact(expected),active,trash,old.categories());write(next);return next;
    }
    /** Category definition and every marker migration are committed in one atomic file replacement. */
    public Snapshot applyCategory(long expected,CategoryChange change)throws IOException{
        Snapshot old=read();if(old.revision()!=expected)throw new IllegalStateException("Markers changed; reload and retry");
        List<CustomCategory> categories=new ArrayList<>(old.categories());
        List<Marker> active=new ArrayList<>(old.active()),trash=new ArrayList<>(old.trash());
        int at=-1;for(int i=0;i<categories.size();i++)if(categories.get(i).id().equals(change.id())){at=i;break;}
        switch(change.action()){
            case CREATE -> {
                if(at>=0||categories.size()>=MAX_CUSTOM_CATEGORIES)throw new IllegalStateException("Category limit or duplicate");
                ensureUniqueName(categories,change.category(),null);categories.add(change.category());
            }
            case RENAME -> {
                if(at<0)throw new IllegalStateException("Category not found");
                ensureUniqueName(categories,change.category(),change.id());
                if(categories.get(at).equals(change.category()))return old;
                categories.set(at,change.category());
            }
            case DELETE -> {
                if(at<0)throw new IllegalStateException("Category not found");
                if(change.id().equals(change.targetId()))throw new IllegalStateException("Cannot migrate to same category");
                validateTarget(categories,change.targetId());
                for(int i=0;i<active.size();i++)if(change.id().equals(active.get(i).customCategoryId()))active.set(i,move(active.get(i),change.targetId()));
                for(int i=0;i<trash.size();i++)if(change.id().equals(trash.get(i).customCategoryId()))trash.set(i,move(trash.get(i),change.targetId()));
                categories.remove(at);
            }
        }
        Snapshot next=new Snapshot(Math.incrementExact(expected),active,trash,categories);write(next);return next;
    }
    private static void ensureUniqueName(List<CustomCategory> categories,CustomCategory candidate,String except){
        for(var c:categories)if(!c.id().equals(except)&&c.name().equalsIgnoreCase(candidate.name()))throw new IllegalStateException("Category name already exists");
    }
    private static void validateTarget(List<CustomCategory> categories,String target){
        if(target==null)throw new IllegalArgumentException("Category target");
        if(isBuiltinId(target)){
            try{Category.valueOf(target.substring("builtin:".length()));return;}
            catch(RuntimeException e){throw new IllegalArgumentException("Unknown built-in category",e);}
        }
        for(var c:categories)if(c.id().equals(target))return;
        throw new IllegalStateException("Target category not found");
    }
    private static Marker move(Marker m,String target){
        if(isBuiltinId(target))return new Marker(m.id(),m.x(),m.y(),m.z(),m.name(),m.description(),m.icon(),m.color(),Category.valueOf(target.substring("builtin:".length())));
        return new Marker(m.id(),m.x(),m.y(),m.z(),m.name(),m.description(),m.icon(),m.color(),target);
    }
    private static int index(List<Marker> list,UUID id){for(int i=0;i<list.size();i++)if(list.get(i).id().equals(id))return i;return -1;}
    private void write(Snapshot next)throws IOException{
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)){
            int version=!next.categories().isEmpty()||concat(next.active(),next.trash()).stream().anyMatch(Marker::customCategory)?3:
                java.util.stream.Stream.concat(next.active().stream(),next.trash().stream()).anyMatch(m->m.category()!=Category.GENERAL)?2:1;
            out.writeInt(MAGIC);out.writeInt(version);out.writeLong(next.revision());
            writeList(out,next.active(),version);writeList(out,next.trash(),version);
            if(version>=3){out.writeByte(next.categories().size());for(var c:next.categories()){out.writeUTF(c.id());out.writeUTF(c.name());out.writeInt(c.color());}}
            out.flush();
            byte[] data=bytes.toByteArray();CRC32C crc=new CRC32C();crc.update(data,0,data.length);out.writeInt((int)crc.getValue());
        }
        if(bytes.size()>MAX_FILE)throw new IOException("Marker file too large");
        Path parent=path.toAbsolutePath().getParent();Files.createDirectories(parent);
        Path temp=Files.createTempFile(parent,".markers-",".tmp");
        try{
            try(var out=new FileOutputStream(temp.toFile())){bytes.writeTo(out);out.getChannel().force(true);}
            Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(temp);}
    }
    private static void writeList(DataOutputStream out,List<Marker> list,int version)throws IOException{
        out.writeInt(list.size());
        for(var m:list){
            out.writeLong(m.id().getMostSignificantBits());out.writeLong(m.id().getLeastSignificantBits());
            out.writeInt(m.x());out.writeInt(m.y());out.writeInt(m.z());out.writeUTF(m.name());out.writeUTF(m.description());
            out.writeByte(m.icon().ordinal());out.writeInt(m.color());if(version>=2)out.writeByte(m.category().ordinal());
            if(version>=3)out.writeUTF(m.customCategoryId()==null?"":m.customCategoryId());
        }
    }
}
