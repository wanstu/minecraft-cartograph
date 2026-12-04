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
}
