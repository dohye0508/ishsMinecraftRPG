package quasar;

/** ISHS 2026-12-25, Earth Science Lab I. Player coordinates are at the feet. */
final class LabLayout {
    static final double X=284.5,Y=-29,Z=112.25;
    static final double SCOPE_X=283, SCOPE_Y=-28, SCOPE_Z=109.35;
    static final double SCALE=.36;
    static final double LENS_Y=SCOPE_Y+SCALE*(2.63+3.17*.67);
    static final double LENS_Z=SCOPE_Z+SCALE*3.17*.7424;
    static final double DRIP_X=285.5, DRIP_Z=108.5;

    static boolean inside(double x,double y,double z){
        return x>=272 && x<289 && y>=Y-.12 && y< -26 && z>=106 && z<113;
    }
    static boolean desk(int x,int y,int z){
        return (x==282 || x==283) && y==-29 && z>=108 && z<=110;
    }
    static boolean oldArrival(double x,double y,double z){
        return (x>=314 && x<333 && y>=-14 && y<8 && z>=121 && z<149)
            || (x>=330 && x<333 && z>=121 && z<129 && y> -19 && y< -14);
    }
    private LabLayout(){}
}
