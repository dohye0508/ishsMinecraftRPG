package quasar;

import static quasar.LabLayout.*;

public final class LabTest {
    static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args){
        check(inside(X,Y,Z));
        check(inside(286.5,-29,110.5)&&inside(281.5,-29,107.5));
        check(!inside(326.5,-9,141.5) && !inside(X,Y-5,Z) && !inside(X,Y+5,Z));
        check(!inside(286,-29,113.1) && !inside(286,-29,105.8));
        check(oldArrival(326.5,-9,141.5) && !oldArrival(X,Y,Z) && oldArrival(327.5,-9,141.5) && !oldArrival(331,-19,122));
        int blocks=0;
        for(int x=270;x<292;x++)for(int z=100;z<118;z++)for(int y=-35;y<=-25;y++)if(desk(x,y,z))blocks++;
        check(blocks==6 && desk(283,-29,110) && !desk(281,-29,109));
        check(LENS_Y+.25< -26 && LENS_Y-.25> -28);
        check(LENS_Z>108 && LENS_Z<111 && Math.hypot(X-SCOPE_X,Z-LENS_Z)<3.0);
        System.out.println("LAB OK | 2F arrival and NPCs | floor and desk bounds | lens reach | old return point");
    }
}
