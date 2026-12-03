package com.wanstu.cartograph.v4;

/** Server tick load and geographic queue backpressure; no world access or thread waits. */
public final class CaptureWorkBudget {
    private int level,slow,quiet;
    public int level(){return level;}
    public int columns(){return 256;}
    /** Adaptive per-tick live column cap: fast burst when tick time is healthy, strict throttle under load. */
    public int liveColumns(){return level==0?4096:level==1?1536:512;}
    /** Allow multiple full chunks or many single-column patches within the bounded time slice. */
    public int liveStarts(){return level==0?32:level==1?12:4;}
    public long liveNanos(){return level==0?1_250_000:level==1?600_000:250_000;}
    public long nanos(){return level==0?750_000:level==1?500_000:250_000;}
    public int archiveBatch(){return level==0?32:level==1?16:8;}
    public int archivePeriod(){return 2;}
    // Archive is asynchronous; queue pressure and one in-flight operation bound it independently of the live sampling time budget.
    public boolean archiveDue(long tick,int queued){return queued<=(level==0?8:level==1?2:0)&&Math.floorMod(tick,archivePeriod())==0;}
    /** Initial coverage prioritizes asynchronous archive work, independently of game tick latency.
     * Keep the bounded owner queue as the backpressure signal; live capture budgets are unchanged. */
    public int visibilityArchivePressure(int queued){return queued>=32?2:queued>=8?1:0;}
    public int visibilityArchiveBatch(int queued){return queued>=32?8:queued>=8?16:32;}
    public boolean visibilityArchiveDue(long tick,int queued){return queued<=8&&Math.floorMod(tick,archivePeriod())==0;}
    public boolean maintenanceAllowed(){return level==0;}
    /** Samples measured tick work (not inter-tick sleep), and the bounded world IO queue. */
    public void sample(long tickNanos,int queued){
        if(tickNanos<0||queued<0)throw new IllegalArgumentException("Load sample");
        if(queued>=32){level=2;slow=quiet=0;return;}
        if(tickNanos>=45_000_000||queued>=8){
            quiet=0;if(++slow>=3){level=Math.min(2,level+1);slow=0;}
        }else if(tickNanos<=30_000_000&&queued<=2){
            slow=0;if(++quiet>=100){level=Math.max(0,level-1);quiet=0;}
        }else{slow=quiet=0;}
    }
}
