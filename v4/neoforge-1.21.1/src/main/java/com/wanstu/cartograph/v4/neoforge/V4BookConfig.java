package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.MapBookResourceRules;
import net.neoforged.neoforge.common.ModConfigSpec;

/** World-specific NeoForge server configuration, synchronized by the loader. */
final class V4BookConfig {
    static final ModConfigSpec SPEC;
    private record Values(MapBookResourceRules defaults,ModConfigSpec.IntValue input,ModConfigSpec.IntValue cost,ModConfigSpec.BooleanValue permanent){
        MapBookResourceRules rules(){
            return SPEC.isLoaded()?new MapBookResourceRules(defaults.baseRefillUnits(),input.get(),cost.get(),permanent.get()):defaults;
        }
    }
    private static final Values INK,PIGMENT,GLOW;
    static {
        var b=new ModConfigSpec.Builder();
        INK=section(b,"ink",MapBookResourceRules.INK_DEFAULT);
        PIGMENT=section(b,"pigment",MapBookResourceRules.PIGMENT_DEFAULT);
        GLOW=section(b,"glow",MapBookResourceRules.GLOW_DEFAULT);
        SPEC=b.build();
    }
    private static Values section(ModConfigSpec.Builder b,String name,MapBookResourceRules defaults){
        b.push(name);
        var input=b.comment("Input multiplier in tenths: 1 = 0.1x, 40 = 4x, 100 = 10x.")
            .defineInRange("inputMultiplierTenths",defaults.inputTenths(),1,100);
        var cost=b.comment("Consumption multiplier in tenths: 1 = 0.1 unit, 10 = 1 unit, 100 = 10 units per new chunk or marker.")
            .defineInRange("consumptionMultiplierTenths",defaults.costTenths(),1,100);
        var permanent=b.comment("Unlimited use after first material input. Existing paid coverage is never revoked.").define("permanent",false);
        b.pop();return new Values(defaults,input,cost,permanent);
    }
    static MapBookResourceRules ink(){return INK.rules();}
    static MapBookResourceRules pigment(){return PIGMENT.rules();}
    static MapBookResourceRules glow(){return GLOW.rules();}
    record Snapshot(MapBookResourceRules ink,MapBookResourceRules pigment,MapBookResourceRules glow){}
    static Snapshot snapshot(){return new Snapshot(ink(),pigment(),glow());}
    private static void set(Values values,MapBookResourceRules rules){
        if(values.defaults().baseRefillUnits()!=rules.baseRefillUnits())throw new IllegalArgumentException("Invalid refill base");
        values.input().set(rules.inputTenths());values.cost().set(rules.costTenths());values.permanent().set(rules.permanent());
    }
    private static void set(Snapshot rules){set(INK,rules.ink());set(PIGMENT,rules.pigment());set(GLOW,rules.glow());}
    static java.util.concurrent.CompletableFuture<Snapshot> update(net.minecraft.server.MinecraftServer server,java.util.UUID owner,Snapshot expected,Snapshot next){
        var result=new java.util.concurrent.CompletableFuture<Snapshot>();
        if(server==null){result.completeExceptionally(new IllegalStateException("No integrated server"));return result;}
        server.execute(()->{
            var player=server.getPlayerList().getPlayer(owner);
            if(player==null||server.isDedicatedServer()||!server.isSingleplayerOwner(player.getGameProfile())||
                CartographV4Dev.localPresentation(server)==null||!SPEC.isLoaded()){
                result.completeExceptionally(new IllegalStateException("World owner only"));return;
            }
            var before=snapshot();
            if(!before.equals(expected)){result.completeExceptionally(new IllegalStateException("Configuration changed"));return;}
            try{set(next);SPEC.save();result.complete(snapshot());}
            catch(RuntimeException ex){
                try{set(before);SPEC.save();}catch(RuntimeException restore){ex.addSuppressed(restore);}
                result.completeExceptionally(ex);
            }
        });
        return result;
    }
}
