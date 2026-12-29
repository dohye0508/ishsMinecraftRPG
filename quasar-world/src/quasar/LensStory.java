package quasar;

/** A character checkpoint counts successful wipes. Only the visual timeline is transient. */
final class LensStory {
    static final int IDLE=-1, TOTAL=3, REVERSE=14, GLITCH=26, UNKNOWN=36, CROSS=96;
    enum Use { TALK, WIPE, RESUME, TRAVEL }
    static Use use(int wipes,boolean cleared){
        if(wipes==IDLE)return cleared?Use.TRAVEL:Use.TALK;
        return wipes==TOTAL?Use.RESUME:Use.WIPE;
    }
    static String name(int ticks){
        if(ticks<GLITCH)return "렌즈 닦기";
        if(ticks<GLITCH+4)return "렌즈 닦?";
        if(ticks<UNKNOWN)return "렌? ??";
        return "???";
    }
    record Supplies(int paper,int wet){
        int slots(){return (paper>0?1:0)+(wet>0?1:0);}
    }
    static Supplies supplies(int wipes){
        if(wipes==IDLE)return new Supplies(0,0);
        if(wipes<0 || wipes>TOTAL)throw new IllegalArgumentException("Invalid wipe count");
        return new Supplies(TOTAL-wipes,wipes);
    }
    static double radius(int t){
        double s=Math.clamp((t-UNKNOWN)/48.0,0,1);
        double rush=Math.clamp((t-82)/12.0,0,1);
        return .035+.31*s*s*(3-2*s)+2.8*rush*rush*rush;
    }
    // A held right click can send several interaction packets for the same stroke.
    private int next;
    private int start=-1;
    boolean accept(int now){
        if(start>=0 || now<next)return false;
        next=now+12;
        return true;
    }
    void start(int now){if(start<0)start=now;}
    boolean playing(){return start>=0;}
    int elapsed(int now){return playing()?now-start:-1;}
    void interrupt(){start=-1;}
}
