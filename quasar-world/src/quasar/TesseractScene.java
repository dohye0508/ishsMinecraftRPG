package quasar;

import static java.lang.Math.*;
import static quasar.Scene.*;

/** Coordinates relative to the walkway, in an unused region of QUASAR's void. */
final class TesseractScene {
    static final int CX=1280, DECK=124, CENTER_Z=256, EXTENT=192, ENTRY=-32, GATE=-39;
    // A single periodic tile, including the interiors. Y=128 is the middle of [-64,320).
    static final int PERIOD=96, HALF=PERIOD/2;
    private final byte[] voxels=new byte[PERIOD*PERIOD*PERIOD];
    private static int index(int x,int y,int z){
        return (floorMod(z+HALF,PERIOD)*PERIOD+floorMod(x+HALF,PERIOD))*PERIOD+floorMod(y-4+HALF,PERIOD);
    }
    int get(int x,int y,int z){return voxels[index(x,y,z)]&255;}
    private void put(int x,int y,int z,int id){voxels[index(x,y,z)]=(byte)id;}
    private void along(int axis,int s,int a,int b,int id){
        switch(axis){
            case 0 -> put(s,a+4,b,id);
            case 1 -> put(b,s+4,a,id);
            case 2 -> put(a,b+4,s,id);
        }
    }
    TesseractScene(){
        // Each axis has its own colour and cadence of luminous timing marks.
        for(int axis=0;axis<3;axis++)for(int a=-48;a<48;a+=24)for(int b=-48;b<48;b+=24){
            if((a==0 && b==0) || (max(abs(a),abs(b))==24 && (a==0||b==0)))continue;
            int light=axis==0?GOLDLIGHT:axis==1?ICE:WHITE;
            int line=axis==0?AMBER:axis==1?SKY:PEARL;
            for(int s=-48;s<48;s++){
                int f=abs(s)%24;
                along(axis,s,a,b,f==0?light:f==1||f==23?GILT:f%6==0?COPPER:TILE);
                along(axis,s,a+(a>0?-1:1),b,f%8==4?light:line);
                if(f==0 || f==12)along(axis,s,a,b+(b>0?-1:1),f==0?light:PATINA);
            }
        }
        // Three nested cubes share eight receding corner rays.
        for(int x:new int[]{-1,1})for(int z:new int[]{-1,1}){
            for(int r:new int[]{14,17,24}){
                for(int axis=0;axis<3;axis++)for(int s=-r;s<=r;s++){
                    int k=r-abs(s);
                    int id=k==0?WHITE:k==1?GOLD:k%7==0?GOLDLIGHT:
                        r==14?AMBER:r==17?SKY:k%2==0?TRIM:PATINA;
                    along(axis,s,x*r,z*r,id);
                    if(r==14 || r==17)along(axis,s,x*(r+1),z*r,k%5==0?(r==14?GOLDLIGHT:ICE):ONYX);
                }
            }
            for(int y:new int[]{-1,1})for(int r=14;r<48;r++){
                put(x*r,4+y*r,z*r,r%8==0?WHITE:r%4==0?GOLD:AMBER);
                put(x*r,4+y*r,z*(r-1),r%6==0?GOLDLIGHT:TRIM);
            }
        }
        // Parallel light filaments beyond the gallery.
        for(int axis=0;axis<3;axis++)for(int side:new int[]{-1,1})
            for(int k=-4;k<=3;k++)for(int d:new int[]{38}){
                for(int s=-48;s<48;s++){
                    int n=floorMod(s+9*k+axis*3,32);
                    if(n<23)along(axis,s,12*k+6,side*d,n==0?WHITE:n==1?ICE:n<5?SKY:n==22?GOLDLIGHT:DUSK);
                }
            }
        // Glass cross and octagonal ring. Leave the lower half visible through the floor.
        for(int x=-40;x<=40;x++)for(int z=-40;z<=40;z++){
            int a=abs(x),b=abs(z),m=max(a,b),n=min(a,b);
            double r=max(m,(a+b)/sqrt(2));
            boolean cross=n<=2 && (m<=34 || (z<0 && a<=2));
            if(!cross && !(r>=14 && r<=17))continue;
            boolean trim=cross?n==2:r<14.9||r>=16.1;
            int id=trim?((a+b)%4==0?GOLDLIGHT:TRIM):
                n==0 && m%8==0?ICE:m<=3?GLASS:SKY;
            put(x,-1,z,id);
            if(trim)put(x,-2,z,(a+b)%8==0?ICE:TILE);
        }
        // Progressively wider shutters match the last frames of the fall.
        for(int k=0;k<3;k++){
            int r=4+k*2,z=-30+4*k;
            for(int s=-r;s<=r;s++)for(int sign:new int[]{-1,1}){
                int id=abs(s)==r?WHITE:s%4==0?GOLDLIGHT:k==1?SKY:AMBER;
                put(s,2+r*sign,z,id);put(r*sign,2+s,z,id);
            }
        }
        for(int x=-3;x<=3;x++)for(int y=-1;y<=6;y++){
            int k=abs(x);
            if(k==3 || y==6)put(x,y,GATE,(k+y)%2==0?CRY:OBSIDIAN);
            else if(k==2 || y==5)put(x,y,GATE,(k+y)%3==0?WHITE:ICE);
            else if(y==-1)put(x,y,GATE,ICE);
            else put(x,y,GATE-1,BLUE);
        }
        for(int z=-37;z<=-33;z++)put(0,-1,z,z%2==0?ICE:BLUE);
        // The rain buckets from the laboratory appear at four corners of the ring.
        for(int side:new int[]{-1,1})for(int other:new int[]{-1,1}){
            int x=side*11,z=other*11;
            put(x,-1,z,GILT);put(x,0,z,BUCKET);
            put(x,4,z,ICE);put(x,9,z,SKY);put(x,13,z,ICE);
        }
        var plan=new RainPlan();
        plan.blocks.forEach((c,id)->put(c.x(),c.y(),c.z(),id));
    }
    static boolean region(double x,double z){return abs(x-CX-.5)<EXTENT && abs(z-CENTER_Z-.5)<EXTENT;}
    static boolean exit(double x,double y,double z){
        return abs(x-CX-.5)<=1.5 && y>=DECK-.25 && y<DECK+4.9 &&
            z>=CENTER_Z+GATE && z<CENTER_Z+GATE+1.7;
    }
    static boolean outside(double x,double y,double z){
        return max(abs(y-DECK-4),max(abs(x-CX-.5),abs(z-CENTER_Z-.5)))>=EXTENT;
    }
}
