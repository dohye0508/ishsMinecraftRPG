package quasar;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import static org.bukkit.persistence.PersistentDataType.INTEGER_ARRAY;
import static quasar.GravityField.*;
import static io.papermc.paper.entity.TeleportFlag.Relative.*;

/** Owns flight only while the authenticated player is outside the observatory. */
final class GravityController {
    private final World world;
    private final QuasarWorld plugin;
    private final NamespacedKey flightKey;
    private final Map<UUID,Track> tracks=new HashMap<>();
    private static final class Track {
        final Motion motion;
        HorizonDive dive;
        Passage passage;
        int insideTicks;
        Phase last;
        int displayTicks;
        Track(boolean launch){motion=new Motion(launch);}
    }

    GravityController(World world,QuasarWorld plugin){
        this.world=world;
        this.plugin=plugin;
        flightKey=new NamespacedKey(plugin,"flight_before_quasar");
    }

    boolean controls(Player p){return p.getWorld()==world && tracks.containsKey(p.getUniqueId());}

    private Track start(Player p,boolean launch){
        // RPG checkpoints include both abilities and PDC. Keep the original values through
        // reconnects, including when the same student resumes from a different PC.
        var data=p.getPersistentDataContainer();
        if(!data.has(flightKey,INTEGER_ARRAY)){
            data.set(flightKey,INTEGER_ARRAY,new int[]{p.getAllowFlight()?1:0,p.isFlying()?1:0,
                    Float.floatToIntBits(p.getFlySpeed())});
        }
        Track track=new Track(launch);
        tracks.put(p.getUniqueId(),track);
        return track;
    }

    void forget(Player p){
        Track previous=tracks.remove(p.getUniqueId());
        if(previous!=null && previous.dive!=null)previous.dive.close();
        var data=p.getPersistentDataContainer();
        int[] saved=data.get(flightKey,INTEGER_ARRAY);
        // A logout may have already cleared the outgoing character and locked the seat.
        if(saved==null || saved.length!=3)return;
        data.remove(flightKey);
        boolean allowed=saved[0]!=0;
        if(allowed && !p.getAllowFlight())p.setAllowFlight(true);
        p.setFlying(allowed && saved[1]!=0);
        p.setAllowFlight(allowed);
        p.setFlySpeed(Float.intBitsToFloat(saved[2]));
        p.setFallDistance(0);
        if(previous!=null){
            p.setVelocity(new Vector());
            p.sendActionBar(Component.empty());
        }
    }
    void clear(){
        for(Player p:world.getPlayers())forget(p);
        for(Track t:tracks.values())if(t.dive!=null)t.dive.close();
        tracks.clear();
    }
    void arrive(Player p,boolean near){
        forget(p);
        p.setVelocity(new Vector());
        p.setFallDistance(0);
        if(near)tick(p,p.getLocation());
    }

    void tick(Player p,Location pos){
        if(p.getWorld()!=world || p.getGameMode()==GameMode.SPECTATOR
                || p.isInsideVehicle() || p.isDead()){
            forget(p);
            return;
        }
        double x=pos.getX(), y=pos.getY(), z=pos.getZ();
        Track track=tracks.get(p.getUniqueId());
        if(onDeck(x,y,z,track!=null)){
            if(track!=null || p.getPersistentDataContainer().has(flightKey,INTEGER_ARRAY))forget(p);
            return;
        }
        // Allow exploration under the disk and both jets, including well below the deck.
        boolean inside=TesseractScene.region(x,z);
        if(!inside && (y<world.getMinHeight()+5 || y>world.getMaxHeight()-5 || distance(x,y,z)>240)){
            reset(p);
            return;
        }
        if(track==null)track=start(p,launchAt(x,y,z));
        // Native flight prevents falling and floating kicks. Our single velocity vector handles
        // all six directions, so client acceleration cannot compound gravity or evade capture.
        if(!p.getAllowFlight())p.setAllowFlight(true);
        if(p.getFlySpeed()!=0)p.setFlySpeed(0);
        if(!p.isFlying())p.setFlying(true);
        p.setFallDistance(0);
        if(inside){
            if(track.dive!=null){track.dive.close();track.dive=null;}
            glide(p,pos,track);
            return;
        }
        if(track.dive!=null){
            if(track.dive.tick(p,pos)){
                track.dive.close();track.dive=null;
                if(!land(p,track))reset(p);
            }
            return;
        }
        Input in=p.getCurrentInput();
        Step step=track.motion.advance(x,y,z,pos.getYaw(),
                axis(in.isForward(),in.isBackward()),axis(in.isLeft(),in.isRight()),
                axis(in.isJump(),in.isSneak()),in.isSprint());
        Phase phase=step.phase();
        if(phase==Phase.DIVE){
            p.setVelocity(new Vector());
            if(!p.teleport(HorizonDive.inside(world)) || p.getWorld()!=world){if(p.getWorld()==world)reset(p);return;}
            track.dive=new HorizonDive(plugin,p);
            track.dive.tick(p,p.getLocation());
            return;
        }
        p.setVelocity(new Vector(step.vx(),step.vy(),step.vz()));
        if(phase!=track.last){
            if(phase==Phase.WARNING)p.playSound(pos,Sound.BLOCK_NOTE_BLOCK_CHIME,.55f,.65f);
            if(phase==Phase.CAPTURE)p.stopAllSounds();
        }
        if(phase!=track.last || ++track.displayTicks>=5){
            track.displayTicks=0;
            int percent=(int)Math.round(100*step.strength());
            Component bar=switch(phase){
                case WARNING -> Component.text("사건의 지평선까지 "+
                        Math.max(1,(int)Math.ceil(distance(x,y,z)-HORIZON))+"블록  ·  바깥쪽으로 탈출 가능",NamedTextColor.GOLD);
                case CAPTURE -> Component.text("사건의 지평선  ·  탈출 불가",NamedTextColor.RED);
                default -> Component.text("중력 "+percent+"%  ",NamedTextColor.AQUA)
                        .append(Component.text("Space 상승  ·  웅크리기 하강",NamedTextColor.WHITE));
            };
            p.sendActionBar(bar);
        }
        track.last=phase;
    }
    private static int axis(boolean positive,boolean negative){
        return (positive?1:0)-(negative?1:0);
    }

    private boolean land(Player p,Track track){
        if(!p.teleport(Tesseract.entry(world)) || p.getWorld()!=world)return false;
        track.passage=new Passage();track.insideTicks=0;
        RainRewards.horizon(p);
        p.setVelocity(new Vector());
        p.setFallDistance(0);
        p.playSound(p.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,.96f,.52f);
        return true;
    }

    private void glide(Player p,Location pos,Track track){
        double x=pos.getX(),y=pos.getY(),z=pos.getZ();
        if(TesseractScene.exit(x,y,z)){reset(p);return;}
        // Shift by one whole tile, preserving sub-block overshoot, view and the drift integrator.
        double dx=RainPlan.wrap(x-TesseractScene.CX-.5),dy=RainPlan.wrap(y-TesseractScene.DECK-4),
            dz=RainPlan.wrap(z-TesseractScene.CENTER_Z-.5);
        if(dx!=0 || dy!=0 || dz!=0){
            Location next=pos.clone().add(dx,dy,dz);
            if(!p.teleport(next,VELOCITY_X,VELOCITY_Y,VELOCITY_Z,VELOCITY_ROTATION))return;
            pos=next;x=pos.getX();z=pos.getZ();
        }
        if(track.passage==null)track.passage=new Passage();
        Input in=p.getCurrentInput();
        Passage.Drift d=track.passage.glide(pos.getYaw(),axis(in.isForward(),in.isBackward()),
            axis(in.isLeft(),in.isRight()),axis(in.isJump(),in.isSneak()),in.isSprint());
        p.setVelocity(new Vector(d.x(),d.y(),d.z()));
        int t=++track.insideTicks;
        if(t==10){
            p.playSound(pos,Sound.BLOCK_NOTE_BLOCK_BELL,.42f,.58f);
            p.sendActionBar(Component.text("T E S S E R A C T   ·   테서렉트",NamedTextColor.AQUA));
        }
        if(t==78)p.sendActionBar(Component.text("Space 상승  ·  웅크리기 하강  ·  푸른 문으로 관측대 복귀",NamedTextColor.AQUA));
        if(t%30==0 && z<TesseractScene.CENTER_Z-34 && Math.abs(x-TesseractScene.CX-.5)<5)
            p.sendActionBar(Component.text("푸른 문  ·  블랙홀 관측대",NamedTextColor.AQUA));
    }

    void reset(Player p){
        if(p.getWorld()!=world || !p.teleport(SpaceGenerator.entry(world)))return;
        arrive(p,false);
        p.sendActionBar(Component.text("관측대로 복귀했습니다",NamedTextColor.AQUA));
    }
}
