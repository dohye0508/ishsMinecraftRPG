package quasar;

import static java.lang.Math.*;
import static quasar.TesseractScene.*;
import static quasar.GravityField.*;

public final class TesseractTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        var black=new Scene();
        var grid=new TesseractScene();
        int count=0;
        for(int x=-EXTENT;x<EXTENT;x++)for(int y=-64-DECK;y<320-DECK;y++)for(int z=-EXTENT;z<EXTENT;z++)
            if(grid.get(x,y,z)!=0)count++;
        for(int z=GATE;z<=34;z++)for(int x=-1;x<=1;x++){
            check(grid.get(x,-1,z)!=0,"Floor "+x+" "+z);
            for(int y=0;y<3;y++)check(grid.get(x,y,z)==0,"Blocked lane "+x+" "+y+" "+z);
        }
        for(int x=-34;x<=34;x++)for(int z=-1;z<=1;z++)
            for(int y=0;y<3;y++)check(grid.get(x,y,z)==0,"Crossing blocked "+x+" "+y+" "+z);
        for(int z=64;z<=117;z++)for(int x=-1;x<=1;x++)for(int y=108;y<=111;y++)
            check(black.get(x,y,z)==0,"Inside shell blocked "+x+" "+y+" "+z);
        var motion=new Motion(false);
        double pos=53.75;
        int dive=0;
        for(int t=0;t<90;t++){
            var step=motion.advance(X,109.6,pos,0,0,0,0,false);
            if(step.phase()==Phase.DIVE){dive=t;break;}
            if(t==0)check(step.phase()==Phase.WARNING,"Shortcut is not outside");
            for(int y=109;y<=111;y++)check(black.get(0,y,(int)floor(pos+.3))==0,"Unsafe shortcut");
            pos+=step.vz();
        }
        check(dive>CAPTURE_TICKS && dive<40,"Shortcut did not dive");
        pos=Passage.START_Z;
        double speed=0;
        for(int t=0;t<Passage.TICKS;t++){
            double s=Passage.speed(t,pos);check(s>speed && s<2.1,"Acceleration");
            pos+=s;speed=s;
        }
        check(pos>103 && pos<114,"Interior exit");
        int[] incidence=new int[16];
        for(var edge:Hypercube.edges()){
            check(Integer.bitCount(edge[0]^edge[1])==1 && edge[1]>edge[0],"Not a 4-cube edge");
            incidence[edge[0]]++;incidence[edge[1]]++;
        }
        for(int d:incidence)check(d==4,"Vertex degree");
        for(int t=0;t<5000;t+=3)for(var v:Hypercube.frame(t))
            check(hypot(v.x(),hypot(v.y(),v.z()))<12,"Projection outside frame");
        double x=CX+.5,y=DECK,z=CENTER_Z+ENTRY+.5;
        check(!exit(x,y,z) && region(x,z) && !outside(x,y,z),"Unsafe landing");
        Passage path=new Passage();
        for(int t=0;t<80 && !exit(x,y,z);t++)z+=path.glide(0,-1,0,0,false).z();
        check(exit(x,y,z),"Return gate");
        check(outside(x+EXTENT,y,z) && !region(.5,90.5),"Boundary or overlap");
        System.out.printf("PASS: %,d lattice blocks, shortcut to dive in %d ticks, tunnel to z=%.2f, 16 vertices / 32 edges, clear glass cross, blue exit.%n",count,dive,pos);
    }
}
