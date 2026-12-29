package quasar;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import static java.lang.Math.*;
import static quasar.GravityField.*;

/** A private falling corridor inside the black shell. No camera entity or shared block edits. */
final class HorizonDive {
    private final LightFrame rays;
    private int age;
    private static final int RINGS=9, STREAKS=18;
    private static final Particle.DustOptions GOLD=new Particle.DustOptions(Color.fromRGB(255,183,80),1.1f);
    static Location inside(World w){return new Location(w,X,Passage.FEET,Passage.START_Z,0,0);}
    HorizonDive(QuasarWorld plugin,Player p){
        this(plugin,p.getWorld(),p);
    }
    static void verify(QuasarWorld plugin,World world){
        HorizonDive test=new HorizonDive(plugin,world,null);
        try{
            test.draw(Passage.TICKS-2);
            test.rays.verify(RINGS*4+STREAKS,false);
        }finally{test.close();}
    }
    private HorizonDive(QuasarWorld plugin,World world,Player p){
        rays=new LightFrame(plugin,new Location(world,X,Y,Z));
        try{
            for(int i=0;i<RINGS;i++)for(int j=0;j<4;j++)
                rays.add(i<4?Material.OCHRE_FROGLIGHT:i%2==0?Material.SEA_LANTERN:Material.PEARLESCENT_FROGLIGHT,p,2,false);
            for(int i=0;i<STREAKS;i++)rays.add(i%3==0?Material.SEA_LANTERN:Material.OCHRE_FROGLIGHT,p,2,false);
            draw(0);
            rays.verify(RINGS*4+STREAKS,false);
        }catch(RuntimeException e){close();throw e;}
    }
    private void draw(int t){
        for(int i=0;i<RINGS;i++){
            double u=i/(RINGS-1.),angle=(1-u)*(1.1+t*.019)+PI/4;
            double r=4.5+1.8*sin(i*.87+t*.052);
            double depth=-21+i*5.8;
            for(int j=0;j<4;j++){
                double a=angle+j*PI/2;
                rays.beam(i*4+j,new Vector(r*cos(a),r*sin(a),depth),
                    new Vector(-r*sin(a),r*cos(a),depth),i==RINGS-1?.145:.068);
            }
        }
        for(int i=0;i<STREAKS;i++){
            double a=i*2.39996+.035*t;
            double r=1.55+.26*(i%5);
            double z=24-(i*17+2*t)%49;
            double len=1.8+.12*t;
            rays.beam(RINGS*4+i,new Vector(r*cos(a),r*sin(a),z-len),
                new Vector(r*.92*cos(a+.08),r*.92*sin(a+.08),z),.046);
        }
    }
    boolean tick(Player p,Location pos){
        int t=age++;
        if(t>=Passage.TICKS)return true;
        if(t==0){
            p.sendActionBar(net.kyori.adventure.text.Component.empty());
        }
        if(t==17)p.playSound(pos,Sound.BLOCK_RESPAWN_ANCHOR_CHARGE,.65f,.63f);
        if(t==36)p.playSound(pos,Sound.ENTITY_ENDER_DRAGON_FLAP,.82f,.7f);
        if(t>0 && t%2==0)draw(t);
        if(t%2==0)for(int i=0;i<22;i++){
            double a=i*2.39996+.09*t,r=.42+(i%8)*.195;
            p.spawnParticle(Particle.DUST,X+r*cos(a),Y+r*sin(a),pos.getZ()+1.8+(i*7+t)%14,1,0,0,0,0,GOLD);
        }
        p.setVelocity(new Vector((X-pos.getX())*.28,(Passage.FEET-pos.getY())*.28,Passage.speed(t,pos.getZ())));
        return false;
    }
    void close(){rays.close();}
}
