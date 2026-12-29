package quasar;

/** Flight through the hollow diameter, followed by inertial movement without a second attractor. */
final class Passage {
    static final int TICKS=52;
    static final double START_Z=64.5, FEET=108.88;
    static double speed(int t,double z){
        double u=Math.clamp(t/(double)TICKS,0,1);
        return Math.clamp(.18+1.88*u*u,0,Math.max(0,114-z));
    }
    private double vx,vy,vz;
    record Drift(double x,double y,double z){}
    Drift glide(double yaw,int forward,int left,int up,boolean fast){
        double r=Math.toRadians(yaw),s=Math.sin(r),c=Math.cos(r);
        double f=(fast?.39:.29)/Math.max(1,Math.sqrt(forward*forward+left*left+up*up));
        vx+=(f*(left*c-forward*s)-vx)*.14;
        vy+=(up*f-vy)*.14;
        vz+=(f*(forward*c+left*s)-vz)*.14;
        return new Drift(vx,vy,vz);
    }
}
