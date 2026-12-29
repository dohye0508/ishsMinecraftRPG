package quasar;

import org.bukkit.*;
import org.bukkit.entity.Player;

/** Music, depth filter, and rain are independent for each viewer. */
final class RainAudio {
    private String current="";
    private int restart;
    private boolean quiet;
    void update(Player p,int tick,boolean inside){
        var at=p.getLocation();
        double distance=GravityField.distance(at.getX(),at.getY(),at.getZ());
        if(!inside && distance<GravityField.HORIZON+1.6){
            if(!quiet){stop(p);p.stopAllSounds();quiet=true;}
            return;
        }
        quiet=false;
        String next=inside?"glass":distance<("depth".equals(current)?63:60)?"depth":"orbit";
        if(!next.equals(current) || tick>=restart){
            stop(p);
            current=next;
            restart=tick+(inside?480:720);
            p.playSound(at,"quasar:"+current,SoundCategory.MUSIC,.66f,1f);
        }
        if(tick%86==0 && (inside || distance>58))
            p.playSound(at,Sound.WEATHER_RAIN,SoundCategory.WEATHER,inside?.105f:.052f,.68f);
    }
    void stop(Player p){
        if(!current.isEmpty()){
            p.stopSound("quasar:"+current,SoundCategory.MUSIC);
            p.stopSound(Sound.WEATHER_RAIN,SoundCategory.WEATHER);
        }
        current="";quiet=false;
    }
}
