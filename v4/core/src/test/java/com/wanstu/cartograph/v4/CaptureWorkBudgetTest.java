package com.wanstu.cartograph.v4;

public final class CaptureWorkBudgetTest {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        var budget=new CaptureWorkBudget();
        check(budget.level()==0&&budget.columns()==256&&budget.archiveBatch()==32&&budget.archivePeriod()==2,"normal");
        budget.sample(48_000_000,0);budget.sample(48_000_000,0);
        check(budget.level()==0,"transient");
        budget.sample(48_000_000,0);
        check(budget.level()==1&&budget.columns()==256&&budget.archiveBatch()==16&&!budget.maintenanceAllowed(),"moderate");
        for(int i=0;i<3;i++)budget.sample(48_000_000,0);
        check(budget.level()==2&&budget.columns()==256&&budget.nanos()==250_000&&budget.archiveBatch()==8,"high load");
        check(budget.archiveDue(2,0)&&!budget.archiveDue(2,1)&&!budget.archiveDue(3,0),"bounded archive progress when idle");
        check(budget.visibilityArchiveBatch(0)==32&&budget.visibilityArchivePressure(0)==0&&budget.visibilityArchiveDue(2,0),"initial coverage independent of slow server tick");
        check(budget.visibilityArchiveBatch(8)==16&&budget.visibilityArchivePressure(8)==1&&budget.visibilityArchiveDue(2,8),"visibility backpressure begins at queue threshold");
        check(!budget.visibilityArchiveDue(2,9)&&budget.visibilityArchivePressure(32)==2&&!budget.visibilityArchiveDue(3,0),"visibility preserves bounded queue and cadence");
        int offered=0;
        for(int tick=1;tick<=200;tick++)if(budget.archiveDue(tick,0))offered+=budget.archiveBatch();
        check(offered==800,"idle IO still receives archive candidates under high server pressure");
        for(int i=0;i<99;i++)budget.sample(20_000_000,0);
        check(budget.level()==2,"hysteresis");
        budget.sample(20_000_000,0);check(budget.level()==1,"partial recovery");
        for(int i=0;i<100;i++)budget.sample(20_000_000,0);
        check(budget.level()==0,"recovery");
        budget.sample(10_000_000,32);check(budget.level()==2,"queue emergency independent of tick load");
        for(int i=0;i<1000;i++)budget.sample(40_000_000,3);
        check(budget.level()==2,"no premature recovery");
        System.out.println("PASS: server tick and queue pressure, bounded live and archive budgets, recovery hysteresis, emergency queue cap");
    }
}
