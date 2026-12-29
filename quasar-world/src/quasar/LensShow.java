package quasar;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import static java.lang.Math.*;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static quasar.LensStory.*;

/** All effects are private to the viewer, including the physical silhouette in front of the lens. */
final class LensShow {
    private final List<BlockDisplay> iris=new ArrayList<>();
    private ItemDisplay tissue;
    private static final Particle.DustOptions WATER=dust(0x62D7FF,.62f),
        ICE=dust(0xCDF6FF,.5f), GOLD=dust(0xFF9B47,.72f), WHITE=dust(0xFFF2CA,.57f);

    private static Particle.DustOptions dust(int color,float size){
        return new Particle.DustOptions(Color.fromRGB(color),size);
    }
    private static void dot(Player p,Vector v,Particle.DustOptions d){
        p.spawnParticle(Particle.DUST,v.getX(),v.getY(),v.getZ(),1,0,0,0,0,d);
    }
    private static void sound(Player p,Sound s,float volume,float pitch){
        p.playSound(p.getLocation(),s,volume,pitch);
    }
    static void title(Player p,String text,int stay,boolean anomaly){
        p.showTitle(Title.title(Component.text(text,anomaly?LIGHT_PURPLE:AQUA), Component.empty(),
            Title.Times.times(Duration.ofMillis(50),Duration.ofMillis(stay*50L),Duration.ofMillis(350))));
    }
    static void wipe(Player p,int n){
        sound(p,Sound.BLOCK_WET_GRASS_STEP,.8f,1.12f+.13f*n);
        sound(p,Sound.ITEM_BOOK_PAGE_TURN,.52f,.96f);
        p.spawnParticle(Particle.SPLASH,LabLayout.SCOPE_X,LabLayout.LENS_Y,LabLayout.LENS_Z,22,.12,.08,.1,.04);
        if(n==TOTAL)sound(p,Sound.BLOCK_NOTE_BLOCK_PLING,.46f,1.56f);
    }
    static void drops(Player p,int remaining,int tick){
        for(int i=0;i<remaining;i++){
            double phase=((tick+13*i)%38)/38.;
            double x=LabLayout.SCOPE_X+.11*(i-1),y=LabLayout.LENS_Y+.10-.44*phase*phase;
            dot(p,new Vector(x,y,LabLayout.LENS_Z+.035*i),WATER);
            if(phase<.07)p.spawnParticle(Particle.DRIPPING_WATER,x,y,LabLayout.LENS_Z+.035*i,1,0,0,0,0);
        }
    }
    private static void init(Display d){
        d.setVisibleByDefault(false); d.setPersistent(false); d.setGravity(false);
        d.setInvulnerable(true); d.setBrightness(new Display.Brightness(0,0));
        d.setTeleportDuration(2); d.setInterpolationDuration(2); d.setViewRange(.36f);
        d.setShadowRadius(0); d.setTransformationMatrix(new Matrix4f().scale(.001f));
    }
    private void create(Location origin,QuasarWorld plugin,Player viewer){
        // Six inscribed rectangles yield a twelve-sided aperture, with no texture or resource pack.
        for(int i=0;i<6;i++){
            BlockDisplay part=origin.getWorld().spawn(origin,BlockDisplay.class,d->{
                init(d);d.setBlock(Material.BLACK_CONCRETE.createBlockData());
            });
            iris.add(part);
            if(viewer!=null)viewer.showEntity(plugin,part);
        }
        tissue=origin.getWorld().spawn(origin,ItemDisplay.class,d->{
            init(d);d.setItemStack(new ItemStack(Material.WHITE_DYE));
            d.setBrightness(new Display.Brightness(14,10));
        });
        if(viewer!=null)viewer.showEntity(plugin,tissue);
    }
    static void verify(QuasarWorld plugin,Location at){
        LensShow test=new LensShow();
        try{
            test.create(at.clone().add(0,1,0),plugin,null);
            if(test.iris.size()!=6 || !test.tissue.isValid() || test.tissue.isVisibleByDefault())
                throw new IllegalStateException("Invalid tissue display");
            for(var d:test.iris)if(!d.isValid() || d.isVisibleByDefault() || d.isPersistent())
                throw new IllegalStateException("Invalid private aperture");
            for(int t=UNKNOWN;t<CROSS;t+=2)test.transform(at,at.clone().add(0,1,0),t);
        }finally{test.close();}
    }
    private void transform(Location eye,Location anchor,int t){
        float r=(float)radius(t);
        var facing=new Matrix4f().rotateY((float)-toRadians(eye.getYaw())).rotateX((float)toRadians(eye.getPitch()));
        for(int i=0;i<iris.size();i++){
            var part=iris.get(i);
            part.teleport(anchor);
            part.setTransformationMatrix(new Matrix4f(facing).rotateZ((float)(i*PI/6+.004*t))
                .scale(1.932f*r,.518f*r,.012f).translate(-.5f,-.5f,-.5f));
            part.setInterpolationDelay(0);
        }
        if(tissue!=null){
            float a=(float)max(.0,1-(t-UNKNOWN)/36.);
            if(a==0){tissue.remove();tissue=null;return;}
            tissue.teleport(anchor);
            tissue.setTransformationMatrix(new Matrix4f(facing).rotateZ(.119f*(t-UNKNOWN))
                .translate(.5f*a,-.21f*a,-.06f).rotateY((float)PI).rotateZ(t*.074f).scale(.26f*a));
            tissue.setInterpolationDelay(0);
        }
    }
    void frame(QuasarWorld plugin,Player p,int t){
        if(t==REVERSE)sound(p,Sound.BLOCK_POINTED_DRIPSTONE_DRIP_WATER_INTO_CAULDRON,.9f,.56f);
        if(t==GLITCH || t==GLITCH+4)sound(p,Sound.BLOCK_BEACON_DEACTIVATE,.48f,t==GLITCH?1.65f:.83f);
        if(t==UNKNOWN){
            title(p,"???",21,true);
            sound(p,Sound.ENTITY_WARDEN_HEARTBEAT,.83f,.8f);
        }
        if(t==60)sound(p,Sound.BLOCK_RESPAWN_ANCHOR_CHARGE,.73f,.58f);
        if(t==82)sound(p,Sound.ENTITY_ENDER_DRAGON_FLAP,.88f,.6f);
        Location eye=p.getEyeLocation();
        Vector forward=eye.getDirection();
        double yaw=toRadians(eye.getYaw());
        Vector right=new Vector(-cos(yaw),0,-sin(yaw));
        Vector up=right.clone().crossProduct(forward).normalize();
        Vector center=eye.toVector().add(forward.clone().multiply(1.10));
        if(t<UNKNOWN+10){
            // Rain falls, stalls, climbs back up and bends into the eyepiece.
            double h=t<REVERSE?.38-.053*t:-.362+.047*(t-REVERSE);
            double f=Math.clamp((t-24)/20.,0,1);
            for(int i=0;i<15;i++){
                double x=.61*sin(2.4*i),y=h+.12*cos(i*3.1);
                Vector v=point(center,right,up,x*(1-f),y*(1-f));
                dot(p,v,i%3==0?ICE:WATER);
                dot(p,new Vector(LabLayout.DRIP_X+.21*sin(i*3),-28.22+min(1.97,max(0,t-REVERSE)*(.033+.004*i)),LabLayout.DRIP_Z+.22*cos(i)),WATER);
            }
        }
        if(t<UNKNOWN)return;
        Location origin=center.toLocation(p.getWorld());
        if(iris.isEmpty())create(origin,plugin,p);
        transform(eye,origin,t);
        if(t>=92)return;
        double r=radius(t);
        // Inclined accretion disk and bending arcs foreshadow the inclination of the actual build.
        for(int i=0;i<32;i++){
            double a=2*PI*i/32+.064*t;
            dot(p,point(center,right,up,1.065*r*cos(a),1.065*r*sin(a)),i%5==0?GOLD:WHITE);
            double x=2.56*r*cos(a+.18*t), y=.20*x+.32*r*sin(a+.18*t);
            if(abs(x)<r && sin(a+.18*t)>0)y+=.9*sqrt(max(0,r*r-x*x));
            dot(p,point(center,right,up,x,y).subtract(forward.clone().multiply(.035)),i%3==0?WHITE:GOLD);
        }
        for(int i=0;i<12;i++){
            double a=i*2.4+.04*t,dist=r+.89*(1-((t+11*i)%28)/28.);
            dot(p,point(center,right,up,dist*cos(a),dist*sin(a)),i%3==0?ICE:GOLD);
        }
    }
    private static Vector point(Vector center,Vector right,Vector up,double x,double y){
        return center.clone().add(right.clone().multiply(x)).add(up.clone().multiply(y));
    }
    void close(){
        for(var d:iris)d.remove();
        iris.clear();
        if(tissue!=null){tissue.remove();tissue=null;}
    }
}
