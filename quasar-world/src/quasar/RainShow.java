package quasar;

import java.util.*;
import java.time.Duration;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.block.data.BlockData;
import org.joml.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.bossbar.BossBar;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static quasar.TesseractScene.*;
import static quasar.RainPlan.*;

/** Only the viewer sees staged lighting, opening walls, and the moving bucket. */
final class RainShow {
    private final QuasarWorld plugin;
    private final Player p;
    private final List<BlockDisplay> pieces=new ArrayList<>();
    private final Map<Location,BlockData> changes=new LinkedHashMap<>();
    private final LensShow lens=new LensShow();
    private BlockDisplay curtain, bucket;
    private BossBar bar;
    private final List<BlockDisplay> shutters=new ArrayList<>();
    private final Particle.DustOptions blue=new Particle.DustOptions(Color.fromRGB(91,200,255),1.28f);
    RainShow(QuasarWorld plugin,Player p){this.p=p;this.plugin=plugin;}
    private BlockDisplay prop(Location at,Material mat,float light){
        BlockDisplay part=at.getWorld().spawn(at,BlockDisplay.class,d->{
            d.setVisibleByDefault(false);d.setPersistent(false);d.setInvulnerable(true);d.setGravity(false);
            d.setBlock(mat.createBlockData());d.setBrightness(new Display.Brightness((int)light,(int)light));
            d.setShadowRadius(0);d.setTeleportDuration(2);d.setInterpolationDuration(2);
        });
        pieces.add(part);p.showEntity(plugin,part);return part;
    }
    void swap(Location l,Material mat){
        changes.putIfAbsent(l,l.getBlock().getBlockData());p.sendBlockChange(l,mat.createBlockData());
    }
    static void title(Player p,String title,String sub,int ticks){
        p.showTitle(Title.title(Component.text(title,WHITE),Component.text(sub,AQUA),
            Title.Times.times(Duration.ofMillis(280),Duration.ofMillis(ticks*50L),Duration.ofMillis(700))));
    }
    private void quest(String label,float amount,boolean unknown){
        if(bar==null){bar=BossBar.bossBar(Component.text(label),amount,BossBar.Color.BLUE,BossBar.Overlay.PROGRESS);p.showBossBar(bar);}
        bar.name(Component.text(label,unknown?LIGHT_PURPLE:AQUA)).progress(amount)
            .color(unknown?BossBar.Color.PURPLE:BossBar.Color.BLUE);
    }
    private void screen(Material mat,float extent){
        Location eye=p.getEyeLocation();
        Location at=eye.toVector().add(eye.getDirection().multiply(.56)).toLocation(p.getWorld());
        if(curtain==null)curtain=prop(at,mat,mat==Material.BLACK_CONCRETE?0:15);
        curtain.teleport(at);
        curtain.setTransformationMatrix(new Matrix4f().rotateY((float)-java.lang.Math.toRadians(eye.getYaw()))
            .rotateX((float)java.lang.Math.toRadians(eye.getPitch())).scale(extent,extent,.02f).translate(-.5f,-.5f,0));
        curtain.setInterpolationDelay(0);
    }
    void room(int t){
        if(t==0){
            p.stopSound(Sound.BLOCK_POINTED_DRIPSTONE_DRIP_WATER_INTO_CAULDRON);
            p.sendMessage("§e정도윤 〉 어? 잠깐만.");
            quest("쓱싹쓱싹...  ·  렌즈 닦기  1/1",1,false);
        }
        if(t<=80){
            double y=-28.12+java.lang.Math.pow(java.lang.Math.max(0,t-40)/40.,2)*1.92;
            for(int i=0;i<4;i++)p.spawnParticle(Particle.DUST,LabLayout.DRIP_X-i*.47,y-.12*i,LabLayout.DRIP_Z+i*.44,1,0,0,0,0,blue);
        }
        if(t==40){
            p.sendMessage("§e정도윤 〉 …작년엔 그래도 밑으로 떨어졌는데.");
            quest("쓱싹ㅅ▒%...  ·  렌즈 닦기  1/?",.64f,true);
        }
        if(t>=40 && t<80 && t%10==0){
            int n=(t-40)/10;
            int x=272+4*n;
            for(int cx=x;cx<=(n==3?288:x);cx+=4)for(int z:new int[]{107,111}){
                Location light=new Location(p.getWorld(),cx,-26,z);
                if(light.getBlock().getType()==Material.SEA_LANTERN)swap(light,Material.POLISHED_DEEPSLATE);
            }
            p.playSound(p.getLocation(),Sound.BLOCK_BEACON_DEACTIVATE,.41f,1.46f-n*.26f);
        }
        if(t>=52 && t<148)lens.frame(plugin,p,t-52);
        if(t==88)quest("???   ·   관측을 계속하십시오.",.28f,true);
        if(t==120){
            for(int z:new int[]{105,113})for(int x=272;x<=288;x++)for(int y=-28;y<=-27;y++){
                Location window=new Location(p.getWorld(),x,y,z);
                Material type=window.getBlock().getType();
                if(type==Material.GLASS || type==Material.TINTED_GLASS)swap(window,Material.BLACK_CONCRETE);
            }
        }
        if(t>=144)screen(Material.BLACK_CONCRETE,4.5f);
    }
    void opening(int t){
        if(t==0){
            quest("???   ·   관측을 계속하십시오.",.1f,true);
            for(int i=0;i<12;i++)shutters.add(prop(new Location(p.getWorld(),.5,101.6,8.4),
                i%3==0?Material.WAXED_CUT_COPPER:Material.POLISHED_DEEPSLATE,6));
            p.playSound(p.getLocation(),Sound.BLOCK_RESPAWN_ANCHOR_CHARGE,.8f,.54f);
        }
        // Overlapping vertical panels part first, then the ceiling and lower shutters expose the jets.
        double f=java.lang.Math.clamp((t-10)/75.,0.,1.);
        double g=java.lang.Math.clamp((t-66)/58.,0.,1.);
        for(int i=0;i<12;i++){
            BlockDisplay d=shutters.get(i);
            int side=i%2==0?-1:1;
            Matrix4f m=new Matrix4f();
            if(i<8){
                float x=(float)(side*(i/2*4+2+22*f*f));
                m.translate(x,0,(float)(f*6)).rotateY((float)(side*f*1.1)).scale(4.03f,20,.34f);
            }else{
                float y=(float)(side*(i<10?2.45+14*g*g:6.45+14*g*g));
                m.translate(0,y,-.5f).rotateX((float)(-side*g*.81)).scale(36,4,.21f);
            }
            d.setTransformationMatrix(m.translate(-.5f,-.5f,-.5f));d.setInterpolationDelay(0);
        }
        if(t==64)p.playSound(p.getLocation(),Sound.ENTITY_ENDER_DRAGON_FLAP,.65f,.63f);
        if(t==128){title(p,"Q U A S A R","끝나지 않은 낙하",35);p.playSound(p.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,.94f,.58f);}
    }
    void ending(int t){
        World w=p.getWorld();
        if(t==0){
            quest("첨벙첨벙...  ·  양동이를 옮기세요.  1/1",1,false);
            Location initial=new Location(w,CX+BX,DECK,CENTER_Z+BZ);
            swap(initial,Material.AIR);
            bucket=prop(initial,Material.CAULDRON,15);
            for(int j=0;j<4;j++)shutters.add(prop(initial,Material.YELLOW_CONCRETE,15));
            p.playSound(p.getLocation(),Sound.BLOCK_ANVIL_PLACE,.28f,1.27f);
        }
        float u=java.lang.Math.min(1,t/22f);
        float offset=-u*u*(3-2*u);
        Matrix4f base=new Matrix4f().translate(offset,0,0);
        bucket.setTransformationMatrix(base);bucket.setInterpolationDelay(0);
        for(int i=0;i<4;i++){
            var part=shutters.get(i);
            part.setTransformationMatrix(new Matrix4f(base).translate(.5f,.39f,.5f)
                .rotateY((float)(i*java.lang.Math.PI/2)).translate(-.51f,0,.501f).scale(1.02f,.12f,.016f));
            part.setInterpolationDelay(0);
        }
        if(t==22)p.stopAllSounds();
        if(t>=22 && t<86){
            double v=(t-22)/64.;
            double h=DECK+2.94-2.17*v*v;
            p.spawnParticle(Particle.DUST,CX+BX-.5,h,CENTER_Z+BZ+.5,3,.014,.014,.014,0,blue);
            quest("첨벙첨벙...  ·  마지막 빗방울",(float)(1-v),false);
        }
        if(t==86){
            bucket.setBlock(Material.WATER_CAULDRON.createBlockData());
            p.playSound(p.getLocation(),Sound.BLOCK_POINTED_DRIPSTONE_DRIP_WATER_INTO_CAULDRON,1,1);
            if(bar!=null){p.hideBossBar(bar);bar=null;}
        }
        if(t>=90)screen(Material.WHITE_CONCRETE,java.lang.Math.min(5f,.026f*(t-88)*(t-88)));
        if(t==108)title(p,"관측 종료","낙하 시간 약 1년",39);
    }
    void close(){
        lens.close();
        for(var part:pieces)part.remove();
        pieces.clear();
        for(var e:changes.entrySet())if(p.getWorld()==e.getKey().getWorld())p.sendBlockChange(e.getKey(),e.getValue());
        changes.clear();
        if(bar!=null)p.hideBossBar(bar);
    }
}
