package quasar;
import static quasar.RainPlan.*;
import static quasar.TesseractScene.*;
import static java.lang.Math.*;
import java.util.*;
public final class RainTest {
    static final Scene scene=new Scene();
    static void ok(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    static int block(RainPlan p,TesseractScene g,int x,int y,int z){
        return p.blocks.getOrDefault(new Cell(x,y,z),g.get(x,y,z));
    }
    static void route(double[] start,double[] finish){
        for(int i=0;i<=500;i++){
            double x=start[0]+(finish[0]-start[0])*i/500.;
            double y=start[1]+(finish[1]-start[1])*i/500.;
            double z=start[2]+(finish[2]-start[2])*i/500.;
            for(int dx=(int)floor(x-.299);dx<=floor(x+.299);dx++)for(int dy=(int)floor(y-1.55);dy<=floor(y+.25);dy++)
              for(int dz=(int)floor(z-.299);dz<=floor(z+.299);dz++){
                int id=scene.get(dx,dy,dz);
                ok(id==0||id==Scene.LIT||id==Scene.DIM,"Route obstruction "+dx+" "+dy+" "+dz+" "+id);
              }
        }
    }
    public static void main(String[] args){
        var plan=new RainPlan();
        var grid=new TesseractScene();
        ok(plan.rooms.size()==25 && plan.rooms.stream().filter(Room::goal).count()==1,"room count");
        ok(plan.rooms.stream().map(Room::moment).distinct().count()==6,"memories");
        for(Cell c:plan.blocks.keySet())ok(grid.get(c.x(),c.y(),c.z())==plan.blocks.get(c),"Lab tile mismatch");
        for(int z=GATE;z<=33;z++)for(int h=0;h<=2;h++)
            ok(block(plan,grid,0,h,z)==0,"Doorway "+z);
        ok(block(plan,grid,BX,0,BZ)==Scene.BUCKET && block(plan,grid,BX-1,0,BZ)==0,"Final bucket");
        for(int x=0;x<=BX;x++)for(int y=0;y<3;y++)ok(grid.get(x,y,FINAL_Z-2)==0,"Aisle to leak");
        for(double v:new double[]{-288.1,-48.01,-48,-47.5,47.99,48,48.15,479.9}){
            double q=v+wrap(v);
            ok(q>=-HALF && q<HALF && wrap(q)==0 && (wrap(v)%PERIOD)==0,"loop");
        }
        for(int x=-48;x<48;x++)for(int z=-48;z<48;z++)for(int y=-48;y<48;y++){
            int id=grid.get(x,y,z);
            ok(id==grid.get(x,y+96,z) && id==grid.get(x-96,y,z) && id==grid.get(x,y,z+96),"seam");
        }
        for(int y:new int[]{-64,319})ok(grid.get(24,y-DECK,24)!=0,"Build height");
        ok(wrap(-48.125)==96 && wrap(48.125)==-96 && wrap(-48)==0,"Boundary offsets");
        double[][] steps={{.5,101.6,4.1},{48.5,161,29.5},{54.5,165,53.5},{54.5,165,140.5},{DROP_X,DROP_Y,DROP_Z},{.5,124.5,125.3}};
        for(int i=1;i<steps.length;i++)route(steps[i-1],steps[i]);
        var core=new QuasarSiege.Core("WIN",131,-43);
        ok(core.hit(false,1000) && core.hp==90 && !core.hit(true,2000),"cooldown");
        ok(core.hit(true,4000) && core.hp==85 && !core.repairable(18999),"bucket lock");
        ok(core.hit(false,4010) && core.hit(false,4020) && core.hp==65 && core.repairable(19000),"no guard during lock");
        System.out.println("PASS: "+plan.rooms.size()+" rooms / "+plan.blocks.size()+" new cells, 6 memories, 1 movable bucket, periodic 96, 3 axes, drop route, lock + reveal.");
    }
}
