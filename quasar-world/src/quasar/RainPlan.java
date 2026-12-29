package quasar;

import java.util.*;
import static quasar.TesseractScene.*;
import static quasar.Scene.*;
import static java.lang.Math.*;

/** Repeat the same Earth Science Lab I at different instants. Local (0,0,0) is the walkway centre. */
final class RainPlan {
    static final int FINAL_Z=32, BX=6, BZ=FINAL_Z-1;
    static final double DROP_X=.5,DROP_Y=135.5,DROP_Z=150.5;
    static final String[] TIMES={"폭우 전","첫 빗방울","침수","물 퍼내는 백지훈","렌즈를 닦는 정도윤","방금 전"};
    record Room(int x,int y,int z,int moment){
        boolean goal(){return x==0 && y==0 && z==FINAL_Z;}
    }
    record Cell(int x,int y,int z){}
    final List<Room> rooms=new ArrayList<>();
    final Map<Cell,Integer> blocks=new LinkedHashMap<>();
    RainPlan(){
        int n=0;
        for(int x=-32;x<=32;x+=32)for(int y=-32;y<=32;y+=32)for(int z=-32;z<=32;z+=32){
            if(x==0 && y==0 && z<=0)continue; // Landing and the rotating sculpture.
            Room room=new Room(x,y,z,(n++)%6);
            rooms.add(room);
            build(room);
        }
    }
    private void at(Room r,int x,int h,int z,int id){
        blocks.put(new Cell(r.x+x,r.y+h,r.z+z),id);
    }
    private void build(Room r){
        // Include air. The whole classroom replaces the underlying rays and walls.
        for(int h=-1;h<=3;h++)for(int z=-4;z<=4;z++)for(int x=-9;x<=9;x++){
            int id=LabSnapshot.at(x,h,z);
            boolean aisle=abs(x)<=1 || (r.y==0 && r.z==0 && abs(z)<=1);
            if(aisle && h>=0 && h<=2)id=AIR;
            if(r.moment==2 && !r.goal() && h==-1 && !aisle)id=SKY;
            if(h==3 && abs(x)==9 && abs(z)==4)id=r.goal()?GOLDLIGHT:ICE;
            at(r,x,h,z,id);
        }
        if(r.y!=0 || r.z!=0){
            at(r,3,1,0,ONYX);at(r,3,2,0,QUARTZ);at(r,3,2,1,ICE);
            at(r,BX,0,-1,BUCKET);
            if(r.goal()){
                for(int x:new int[]{-2,2})for(int i=0;i<=3;i++)at(r,x,i,-4,i%2==0?GOLDLIGHT:GOLD);
                at(r,BX,-1,-1,GOLDLIGHT);
                at(r,BX-1,-1,-1,ICE);
            }
        }
    }
    static boolean atBucket(int x,int y,int z){return x==CX+BX && y==DECK && z==CENTER_Z+BZ;}
    static double wrap(double relative){
        return -PERIOD*floor((relative+HALF)/PERIOD);
    }
    static double[] waypoint(double x,double y,double z){
        // Climb over the accretion disk, skirting the luminous jet on the east.
        if(z<40 && (y<151 || x<38))return new double[]{48.5,161,29.5};
        if(z<52 || (z<98 && (x<39 || y<151)))return new double[]{54.5,165,53.5};
        if(z<132)return new double[]{54.5,165,140.5};
        return new double[]{DROP_X,DROP_Y,DROP_Z};
    }
}
