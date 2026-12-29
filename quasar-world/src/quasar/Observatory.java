package quasar;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import static java.lang.Math.*;

final class Observatory {
    private final World world;
    private final List<BlockDisplay> models=new ArrayList<>();
    private static final Particle.DustOptions
        WHITE=new Particle.DustOptions(Color.fromRGB(255,236,190),2.5f),
        GOLD=new Particle.DustOptions(Color.fromRGB(255,148,52),2.0f),
        WATER=new Particle.DustOptions(Color.fromRGB(118,201,255),.65f);
    private long clock;
    Observatory(World world){this.world=world;}
    int verify(QuasarWorld plugin){
        boolean left=world.addPluginChunkTicket(0,0,plugin);
        boolean right=world.addPluginChunkTicket(-1,0,plugin);
        try{
            clear();
            assemble();
            for(BlockDisplay model:models){
                if(!model.isValid() || model.getWorld()!=world || model.getBlock().getMaterial().isAir())
                    throw new IllegalStateException("Invalid observatory model "+model.getBlock());
            }
            return models.size();
        }finally{
            clear();
            if(left)world.removePluginChunkTicket(0,0,plugin);
            if(right)world.removePluginChunkTicket(-1,0,plugin);
        }
    }
    void clear(){
        for(BlockDisplay model:models)if(model.isValid())model.remove();
        models.clear();
    }
    private void block(Material material, Vector a,Vector b,double width,double height,int brightness) {
        Vector axis=b.clone().subtract(a);
        float len=(float)axis.length();
        axis.normalize();
        Quaternionf q=new Quaternionf().rotationTo(0,0,1,(float)axis.getX(),(float)axis.getY(),(float)axis.getZ());
        Matrix4f transform=new Matrix4f().rotate(q).scale((float)width,(float)height,len).translate(-.5f,-.5f,0);
        models.add(world.spawn(a.toLocation(world),BlockDisplay.class,model->{
            model.setPersistent(false);
            model.setInvulnerable(true);
            model.setGravity(false);
            model.setViewRange(1.0f);
            model.setBlock(material.createBlockData());
            model.setTransformationMatrix(transform);
            model.setBrightness(new Display.Brightness(brightness,0));
        }));
    }
    private void beam(Material mat,Vector a,Vector b,double w,int light){block(mat,a,b,w,w,light);}
    private Vector along(Vector a,Vector b,double t){return b.clone().subtract(a).multiply(t).add(a);}
    private void assemble(){
        // Brass stripe and the pivoting handle of the water vessel on the left.
        block(Material.YELLOW_CONCRETE,new Vector(2.5,100.365,1.99),new Vector(2.5,100.365,3.01),1.02,.13,11);
        Vector handle=new Vector(2.22,100.63,1.964);
        beam(Material.POLISHED_BLACKSTONE,handle,new Vector(2.69,100.29,1.96),.064,11);
        beam(Material.IRON_BLOCK,handle,new Vector(2.22,100.63,2.04),.10,9);
        // Right-side tripod, mounting plate and a segmented astronomical refractor.
        Material dark=Material.POLISHED_BLACKSTONE, brass=Material.WAXED_CUT_COPPER;
        Vector mount=new Vector(-3.58,101.12,5.35);
        Vector[] feet={new Vector(-4.24,100.04,4.96),new Vector(-2.98,100.04,4.82),new Vector(-3.65,100.04,6.10)};
        for(int i=0;i<feet.length;i++){
            Vector f=feet[i];
            beam(dark,f,mount,.115,9);
            beam(brass,along(f,mount,.07),along(f,mount,.14),.13,12);
            beam(dark,along(f,mount,.34),along(feet[(i+1)%3],mount,.34),.046,11);
            beam(dark,f,along(f,mount,.07),.165,9);
        }
        beam(dark,mount,new Vector(-3.58,101.62,5.35),.23,10);
        beam(brass,mount,new Vector(-3.58,101.19,5.35),.38,12);
        Vector lens=new Vector(-2.61,101.96,5.99),eye=new Vector(-4.29,101.38,4.81);
        beam(Material.SMOOTH_STONE,eye,lens,.30,12);
        for(double t:new double[]{.0,.37,.78,.96})
            beam(dark,along(eye,lens,t),along(eye,lens,t+.08),t>.7?.42:.36,9);
        beam(brass,along(eye,lens,.93),along(eye,lens,.97),.43,13);
        beam(Material.LIGHT_BLUE_STAINED_GLASS,along(eye,lens,1.04),along(eye,lens,1.06),.34,15);
        beam(dark,along(eye,lens,-.10),eye,.19,10);
        beam(Material.GRAY_CONCRETE,along(eye,lens,-.135),along(eye,lens,-.09),.245,10);
        // Thin rails preserve the negative space behind the instrument.
        for(int x=-8;x<=-3;x++)beam(Material.POLISHED_ANDESITE,new Vector(x+.25,100,6.58),new Vector(x+.25,100.8,6.58),.105,10);
        beam(Material.POLISHED_ANDESITE,new Vector(-8,100.8,6.58),new Vector(-2.67,100.8,6.58),.135,12);
    }
    void tick(){
        boolean near=false;
        for(var player:world.getPlayers())if(Math.abs(player.getLocation().getX())<260){near=true;break;}
        if(!near){if(!models.isEmpty())clear();return;}
        if(models.isEmpty() || (clock%20==0 && models.stream().anyMatch(e->!e.isValid()))){
            clear();
            if(world.isChunkLoaded(-1,0) && world.isChunkLoaded(0,0))assemble();
        }
        clock++;
        for(int i=0;i<5;i++){
            double height=((clock+i*7)%35)/35.;
            world.spawnParticle(Particle.DUST,2.46+.13*sin(i*9+height*4),100.98+height*1.28,2.5+.18*cos(i*8+height*3),1,0,0,0,0,WATER,true);
        }
        // Sparse moving highlights. The solid vortex itself requires no ticking or armor stands.
        for(int i=0;i<16;i++){
            double a=clock*.023*(1+.018*(i%3))+i*2.39996;
            double r=39+(i%6)*2.85,u=cos(a)*r*1.65,d=sin(a)*r;
            double x=.5-u,y=110.5+.202*u+.164*d+2.25,z=90.5+(d>0?d*.79:d);
            world.spawnParticle(Particle.DUST,x,y,z,1,0,0,0,0,i%4==0?WHITE:GOLD,true);
        }
    }
}
