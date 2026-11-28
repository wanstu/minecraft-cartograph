package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class StagedShardTest{
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cartograph-staged-shard-");
        try{
            Path geo=root.resolve("geo");
            var world=new WorldGeography(geo,2,16,8*1024*1024,8*1024*1024);
            var feature=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
            Entry[] data=new Entry[256];Arrays.fill(data,Entry.leaf(feature,64,64,0,1,2,3));
            var packed=FreshRegionBuilder.Columns.fromEntries(data);
            var id=new RegionShard.Id(0,0);
            var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            try(var executor=Executors.newSingleThreadExecutor()){
                var future=executor.submit(()->FreshRegionBuilder.stagePacked(geo,id,(x,z)->{
                    if(x==0&&z==0){
                        entered.countDown();
                        try{if(!release.await(5,TimeUnit.SECONDS))throw new IOException("latch timeout");}
                        catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException(ex);}
                    }
                    return packed;
                }));
                try{
                    check(entered.await(5,TimeUnit.SECONDS),"worker began");
                    check(world.read(new Key(10,0,0)).data().size()==0,"private build not visible");
                    var other=new RegionShard.Id(1,0);
                    world.ensureShard(other);
                    world.updateChunks(other,List.of(new DiskGeographicPyramid.ChunkSnapshot(64,0,data)));
                    check(world.matchesChunk(64,0,data),"live update in other shard while building");
                }finally{release.countDown();}
                try(var stage=future.get(20,TimeUnit.SECONDS)){
                    check(stage.result().chunks()==4096,"full shard 4096 observed chunks");
                    check(world.publishStaged(stage,()->true),"publish complete private shard");
                    check(world.read(new Key(10,0,0)).data().entryAt(0).stats().known()==1048576,"full coverage");
                    check(world.matchesChunk(63,63,data),"last chunk exact");
                    check(!world.publishStaged(stage,()->true),"cannot publish twice");
                }
            }
            var collision=new RegionShard.Id(-1,0);
            try(var stage=FreshRegionBuilder.stagePacked(geo,collision,(x,z)->x==-1&&z==0?packed:null)){
                Entry[] live=data.clone();live[0]=Entry.leaf(feature,100,100,0,1,2,3);
                world.ensureShard(collision);
                world.updateChunks(collision,List.of(new DiskGeographicPyramid.ChunkSnapshot(-1,0,live)));
                check(!world.publishStaged(stage,()->true),"live shard wins");
                check(world.matchesChunk(-1,0,live),"live change preserved");
            }
            var rejected=new RegionShard.Id(2,0);
            try(var stage=FreshRegionBuilder.stagePacked(geo,rejected,(x,z)->x==128&&z==0?packed:null)){
                check(!world.publishStaged(stage,()->false),"invalid source reservation rejects");
                check(!Files.exists(rejected.directory(geo)),"rejected shard absent");
            }
            var gate=new AtomicBoolean(true);
            try(var stage=FreshRegionBuilder.stagePacked(geo,rejected,(x,z)->x==128&&z==0?packed:null)){
                check(!world.publishStaged(stage,()->gate.getAndSet(false)),"second validation catches lost reservation");
            }
            var failed=new RegionShard.Id(3,0);
            try{FreshRegionBuilder.stagePacked(geo,failed,(x,z)->{throw new IOException("test");});throw new AssertionError("failure ignored");}
            catch(IOException expected){}
            try(var files=Files.list(geo)){check(files.noneMatch(p->p.getFileName().toString().startsWith(".archive-stage-")),"no staging debris");}
            var reopened=new WorldGeography(geo,2,16,8*1024*1024,8*1024*1024);
            check(reopened.matchesChunk(63,63,data),"reopen durable");
            check(reopened.read(new Key(10,0,0)).data().entryAt(0).stats().known()==1048576,"reopened full coverage");
            System.out.println("PASS: asynchronous 4096-chunk private build, concurrent live update, collision rejection, source guard, cleanup and durable reopen");
        }finally{ScaleTest.delete(root);}
    }
}
