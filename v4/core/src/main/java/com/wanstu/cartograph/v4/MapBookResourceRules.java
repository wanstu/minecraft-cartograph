package com.wanstu.cartograph.v4;

/** Fixed-point resource tuning. Multipliers are expressed in tenths (1..100). */
public record MapBookResourceRules(int baseRefillUnits,int inputTenths,int costTenths,boolean permanent){
    public MapBookResourceRules{
        if(baseRefillUnits<1||baseRefillUnits>10000||inputTenths<1||inputTenths>100||costTenths<1||costTenths>100)
            throw new IllegalArgumentException("Map book resource tuning");
    }
    public int refillTenths(){return baseRefillUnits*inputTenths;}
    public boolean canSpend(int balance,boolean unlocked){return permanent?unlocked:balance>=costTenths;}
    public int charge(){return permanent?0:costTenths;}
    public boolean canRefill(int balance,boolean unlocked){
        return (!permanent||!unlocked)&&balance<=MapBookInk.MAX_TENTHS-refillTenths();
    }
    public static final MapBookResourceRules INK_DEFAULT=new MapBookResourceRules(128,40,1,false);
    public static final MapBookResourceRules PIGMENT_DEFAULT=new MapBookResourceRules(128,40,1,false);
    public static final MapBookResourceRules GLOW_DEFAULT=new MapBookResourceRules(32,40,10,false);
}
