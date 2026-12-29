package quasar;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Smoothly interpolated, non-colliding light beams, local to one anchor. */
final class LightFrame {
    private final List<BlockDisplay> parts=new ArrayList<>();
    private final Location origin;
    private final QuasarWorld plugin;
    LightFrame(QuasarWorld plugin,Location origin){this.plugin=plugin;this.origin=origin;}
    void add(Material material,Player only,int period){
        add(material,only,period,only==null);
    }
    void add(Material material,Player only,int period,boolean visible){
        BlockDisplay part=origin.getWorld().spawn(origin,BlockDisplay.class,d->{
            if(!visible)d.setVisibleByDefault(false);
            d.setPersistent(false);d.setGravity(false);d.setInvulnerable(true);
            d.setBrightness(new Display.Brightness(15,15));d.setShadowRadius(0);
            d.setBlock(material.createBlockData());
            d.setViewRange(2.2f);
            d.setInterpolationDuration(period);
        });
        parts.add(part);
        if(only!=null)only.showEntity(plugin,part);
    }
    void beam(int index,Vector a,Vector b,double width){
        Vector delta=b.clone().subtract(a);
        float length=(float)delta.length();
        if(length<1e-5f){delta=new Vector(0,0,1);length=.001f;}
        else delta.normalize();
        var q=new Quaternionf().rotationTo(0,0,1,(float)delta.getX(),(float)delta.getY(),(float)delta.getZ());
        float w=(float)width;
        var pivot=q.transform(new Vector3f(-w/2,-w/2,0)).add((float)a.getX(),(float)a.getY(),(float)a.getZ());
        BlockDisplay part=parts.get(index);
        part.setTransformation(new Transformation(pivot,q,new Vector3f(w,w,length),new Quaternionf()));
        part.setInterpolationDelay(0);
    }
    void verify(int expected,boolean visible){
        if(parts.size()!=expected || parts.stream().anyMatch(d->!d.isValid() || d.isPersistent() ||
            d.isVisibleByDefault()!=visible || !d.getTransformation().getTranslation().isFinite()))
            throw new IllegalStateException("Invalid light frame at "+origin);
    }
    void close(){for(var d:parts)d.remove();parts.clear();}
}
