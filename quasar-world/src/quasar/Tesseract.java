package quasar;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.util.Vector;
import static quasar.TesseractScene.*;

final class Tesseract {
    private final World world;
    private final QuasarWorld plugin;
    private final List<LightFrame> sculptures=new ArrayList<>();
    private final List<Chunk> tickets=new ArrayList<>();
    private final int[][] edges=Hypercube.edges();
    private final Particle.DustOptions water=new Particle.DustOptions(Color.fromRGB(96,196,255),1.25f);
    private long time;
    Tesseract(World world,QuasarWorld plugin){
        this.world=world;this.plugin=plugin;
        for(int y:new int[]{-PERIOD,0,PERIOD})
            sculptures.add(new LightFrame(plugin,new Location(world,CX+.5,DECK+4.5+y,CENTER_Z+.5)));
    }
    static Location entry(World world){return new Location(world,CX+.5,DECK,CENTER_Z+ENTRY+.5,0,-5);}
    private void hold(int x,int z){
        if(world.addPluginChunkTicket(x>>4,z>>4,plugin))tickets.add(world.getChunkAt(x>>4,z>>4));
    }
    void install(){
        hold(CX,CENTER_Z);
        hold(CX,CENTER_Z+ENTRY);
        hold(CX,CENTER_Z+GATE);
        for(int z=GATE;z<=0;z++)for(int x=-1;x<=1;x++)for(int h=0;h<=2;h++){
            if(!world.getBlockAt(CX+x,DECK+h,CENTER_Z+z).isEmpty() ||
               !world.getBlockAt(CX+x,DECK-1,CENTER_Z+z).getType().isSolid())
                throw new IllegalStateException("Tesseract lane blocked: "+x+" "+h+" "+z);
        }
        for(int z=64;z<=117;z++)for(int y=108;y<=111;y++)for(int x=-1;x<=1;x++)
            if(!world.getBlockAt(x,y,z).isEmpty())throw new IllegalStateException("Blocked interior at "+z);
        HorizonDive.verify(plugin,world);
        for(int y:new int[]{world.getMinHeight(),world.getMaxHeight()-1}){
            if(world.getBlockAt(CX+24,y,CENTER_Z+24).isEmpty())
                throw new IllegalStateException("Missing full-height lattice at "+y);
        }
        plugin.getLogger().info("LATTICE | Y "+world.getMinHeight()+".."+(world.getMaxHeight()-1)+" | period "+PERIOD);
        for(var sculpture:sculptures){
        for(int[] edge:edges){
            Material mat=edge[1]-edge[0]==8?Material.PEARLESCENT_FROGLIGHT:
                edge[0]<8?Material.OCHRE_FROGLIGHT:Material.SEA_LANTERN;
            sculpture.add(mat,null,3);
        }
        for(int i=0;i<16;i++)sculpture.add(i<8?Material.GOLD_BLOCK:Material.DIAMOND_BLOCK,null,3);
        }
        render(0);
        for(var sculpture:sculptures)sculpture.verify(48,true);
        plugin.getLogger().info("TESSERACT READY | 16 vertices, 32 edges | 54 private beams checked | interior 64..117 | landing "+
            CX+" "+DECK+" "+(CENTER_Z+ENTRY)+" | blue exit "+(CENTER_Z+GATE));
    }
    private void render(long ticks){
        var points=Hypercube.frame(ticks);
        Vector[] xyz=new Vector[16];
        for(int i=0;i<16;i++){
            var v=points[i];
            xyz[i]=new Vector(v.x(),v.y(),v.z());
            for(var sculpture:sculptures)sculpture.beam(32+i,xyz[i].clone().subtract(new Vector(0,0,.26)),
                xyz[i].clone().add(new Vector(0,0,.26)),.52);
        }
        for(int i=0;i<edges.length;i++){
            int[] edge=edges[i];
            for(var sculpture:sculptures)sculpture.beam(i,xyz[edge[0]],xyz[edge[1]],edge[1]-edge[0]==8?.095:.18);
        }
    }
    void tick(){
        List<Player> viewers=new ArrayList<>();
        for(Player p:world.getPlayers()){
            var l=p.getLocation();
            if(region(l.getX(),l.getZ()) && !plugin.inScene(p))viewers.add(p);
        }
        if(viewers.isEmpty())return;
        time++;
        if(time%3==0)render(time);
        if(time%2!=0)return;
        for(Player viewer:viewers){
        for(int x:new int[]{-11,11})for(int z:new int[]{-11,11})for(int i=0;i<5;i++){
            double rise=((time+i*15)%76)/76.;
            double a=rise*7+x+z;
            viewer.spawnParticle(Particle.DUST,CX+x+.5+.21*Math.cos(a),DECK+1.05+rise*3,
                CENTER_Z+z+.5+.21*Math.sin(a),1,0,0,0,0,water);
        }
        viewer.spawnParticle(Particle.END_ROD,CX+.5,DECK+2.4,CENTER_Z+GATE+.48,3,.78,1.12,.11,.006);
        }
    }
    void close(){
        for(var sculpture:sculptures)sculpture.close();
        for(var c:tickets)world.removePluginChunkTicket(c.getX(),c.getZ(),plugin);
        tickets.clear();
    }
}
