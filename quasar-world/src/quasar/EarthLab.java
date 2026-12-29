package quasar;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import static quasar.LabLayout.*;
import static java.lang.Math.*;

/** The laboratory uses the school's existing workbench. No world blocks are changed. */
final class EarthLab implements Listener {
    private final QuasarWorld plugin;
    private final World school;
    private final LensQuest quest;
    private final RainStory story;
    private final List<Entity> puddle=new ArrayList<>(),tape=new ArrayList<>(),models=new ArrayList<>();
    private final Set<UUID> drained=new HashSet<>(),fixed=new HashSet<>(),controls=new HashSet<>();
    private SchoolNpcs npcs;
    private Interaction portal;
    private BlockDisplay moved;
    private BukkitTask task;

    EarthLab(QuasarWorld plugin,World school,World space){
        this.plugin=plugin;
        this.school=school;
        this.quest=new LensQuest(plugin,this,school);
        this.story=new RainStory(plugin,this,school,space);
    }
    Location arrival(){return new Location(school,X,Y,Z,170,3);}
    boolean contains(Location l){
        return l.getWorld()==school && inside(l.getX(),l.getY(),l.getZ());
    }
    private void check(boolean ok,String msg){if(!ok)throw new IllegalStateException(msg);}
    private void landmark(int x,int y,int z,Material type){
        check(school.getBlockAt(x,y,z).getType()==type,"Unexpected school landmark at "+x+" "+y+" "+z);
    }

    void install(){
        // A new Paper installation may assign another UID to the same school archive.
        // Check the entrance, sign, doors, bench and walkable aisles before spawning props.
        landmark(312,-34,156,Material.LODESTONE);
        landmark(274,-27,114,Material.OAK_WALL_HANGING_SIGN);
        landmark(287,-29,113,Material.DARK_OAK_DOOR);
        for(int x=282;x<=283;x++)for(int z=108;z<=110;z++){
            landmark(x,-29,z,Material.MANGROVE_SLAB);
            for(int y=-28;y<=-27;y++)landmark(x,y,z,Material.AIR);
        }
        walk(284,-29,112);walk(285,-29,112);walk(286,-29,112);walk(287,-29,112);
        walk(286,-29,110);walk(281,-29,107);walk(285,-29,108);walk(286,-29,108);
        check(Bukkit.getPluginManager().isPluginEnabled("Citizens"),"Citizens is required for school NPCs");
        npcs=new SchoolNpcs(plugin,this);
        npcs.install(school);
        assemble();
        quest.verify();
        story.install();
        check(Bukkit.getPluginCommand("지구과학실험실")==plugin.getCommand("observatory"),"Command conflict");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getPluginManager().registerEvents(quest,plugin);
        task=Bukkit.getScheduler().runTaskTimer(plugin,()->{quest.tick();story.tick();},1,2);
        plugin.getLogger().info("LAB READY | "+models.size()+" displays/controls | "+status());
    }

    private void walk(int x,int y,int z){
        Block feet=school.getBlockAt(x,y,z);
        check(feet.isPassable() && feet.getRelative(0,1,0).isPassable() &&
                feet.getRelative(0,-1,0).getType().isSolid(),"Blocked route at "+x+" "+y+" "+z);
    }
    String status(){return "2F Earth Science I 284 -29 112 | telescope "+controls.size()+" | "+quest.status()+" | "+npcs.audit();}
    void guide(Player p){if(quest.active(p))quest.guide(p);else p.sendMessage("§bQUASAR  §f"+story.hint(p));}
    void info(Player p){story.info(p);}
    void cores(Player p){story.cores(p);}
    boolean busy(Player p){return story.busy(p);}
    void cancelQuest(Player p){
        if(quest.active(p))quest.cancel(p);
        else story.cancel(p);
    }
    boolean canDemo(Player p){
        if(story.ongoing(p)){
            p.sendMessage("진행 중인 관측이 있어요. /퀘이사 실험실 에서 망원경을 우클릭해 이어가거나 /퀘이사 취소 로 중단하세요.");
            return false;
        }
        if(story.owed(p)||busy(p)){p.sendMessage("먼저 진행 중인 관측이나 렌즈 의뢰를 마쳐 주세요.");return false;}
        return true;
    }
    void demo(Player p){quest.talk(p);}
    boolean demoActive(Player p){return quest.active(p);}
    boolean demoPlaying(Player p){return quest.playing(p);}
    void demoArrival(Player p){story.demoArrival(p);}
    private void use(Player p,boolean portal){
        if(quest.active(p)){if(portal)quest.gate(p);else quest.wipe(p);}
        else story.telescope(p,portal);
    }
    void dry(Player p,boolean ended){
        UUID id=p.getUniqueId();
        boolean cleared=p.getWorld()==school && (ended||story.drained(p));
        if(cleared?drained.add(id):drained.remove(id))for(Entity part:puddle){
            if(cleared)p.hideEntity(plugin,part);else p.showEntity(plugin,part);
        }
        if(ended?fixed.add(id):fixed.remove(id)){
            for(Entity part:tape)if(ended)p.hideEntity(plugin,part);else p.showEntity(plugin,part);
            if(ended)p.showEntity(plugin,moved);else p.hideEntity(plugin,moved);
        }
    }
    void talk(Player p,boolean head){
        if(quest.active(p))quest.talk(p);else story.talk(p,head);
    }
    @EventHandler public void click(PlayerInteractEntityEvent e){
        boolean gate=e.getRightClicked()==portal;
        if(!gate && !controls.contains(e.getRightClicked().getUniqueId()))return;
        e.setCancelled(true);
        Player p=e.getPlayer();
        if(e.getHand()==EquipmentSlot.HAND && contains(p.getLocation()) && plugin.authenticated(p))use(p,gate);
    }
    @EventHandler public void clickAt(PlayerInteractAtEntityEvent e){click(e);}
    @EventHandler public void clickBlock(PlayerInteractEvent e){
        Block b=e.getClickedBlock();
        if(b==null||b.getWorld()!=school||e.getHand()!=EquipmentSlot.HAND||
                e.getAction()!=org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK || !desk(b.getX(),b.getY(),b.getZ()))return;
        e.setCancelled(true);
        Player p=e.getPlayer();
        if(contains(p.getLocation()) && plugin.authenticated(p))use(p,false);
    }
    @EventHandler public void protect(BlockBreakEvent e){
        Block b=e.getBlock();
        if(b.getWorld()==school && e.getPlayer().getGameMode()!=GameMode.CREATIVE &&
                desk(b.getX(),b.getY(),b.getZ()))e.setCancelled(true);
    }
    private <T extends Entity> T model(Location at,Class<T> type,java.util.function.Consumer<T> init){
        T entity=school.spawn(at,type,e->{e.setPersistent(false);e.setInvulnerable(true);e.setGravity(false);init.accept(e);});
        models.add(entity);
        return entity;
    }
    private void label(double x,double y,double z,String title,NamedTextColor color,float scale){
        model(new Location(school,x,y,z),TextDisplay.class,d->{
            d.text(Component.text(title,color));
            d.setBillboard(Display.Billboard.CENTER);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(110,4,12,25));
            d.setBrightness(new Display.Brightness(15,11));
            d.setViewRange(.27f);
            d.setTransformationMatrix(new Matrix4f().scale(scale));
        });
    }
    private void beam(Material mat,Vector a,Vector b,double w,double h,int light){
        Vector axis=b.clone().subtract(a);
        float length=(float)axis.length();
        axis.normalize();
        var q=new Quaternionf().rotationTo(0,0,1,(float)axis.getX(),(float)axis.getY(),(float)axis.getZ());
        var transform=new Matrix4f().rotate(q).scale((float)w,(float)h,length).translate(-.5f,-.5f,0);
        model(a.toLocation(school),BlockDisplay.class,d->{
            d.setTransformationMatrix(transform);d.setBrightness(new Display.Brightness(light,7));
            d.setBlock(mat.createBlockData());d.setViewRange(.65f);
        });
    }
    private Vector at(double x,double y,double z){return new Vector(SCOPE_X+x*SCALE,SCOPE_Y+y*SCALE,SCOPE_Z+z*SCALE);}
    private Vector tube(double t){return at(0,2.63+t*.67,t*.7424);}
    private void arm(Material mat,Vector a,Vector b,double w,double h,int light){beam(mat,a,b,w*SCALE,h*SCALE,light);}
    private BlockDisplay bucket(double x,boolean visible){
        return model(new Location(school,x-.36,Y,DRIP_Z-.36),BlockDisplay.class,d->{
            d.setVisibleByDefault(visible);
            d.setTransformationMatrix(new Matrix4f().scale(.72f));
            d.setBlock(Bukkit.createBlockData("minecraft:water_cauldron[level=3]"));
            d.setBrightness(new Display.Brightness(13,9));
        });
    }
    private void assemble(){
        var dark=Material.POLISHED_BLACKSTONE;
        var bronze=Material.WAXED_CUT_COPPER;
        var gold=Material.GOLD_BLOCK;
        var ivory=Material.SMOOTH_QUARTZ;
        for(int i=0;i<3;i++){
            double a=i*2*PI/3;
            arm(dark,at(1.25*cos(a),.05,1.25*sin(a)),at(0,1.29,0),.17,.17,11);
        }
        // Equatorial fork, geared axle and counterweights.
        for(int s:new int[]{-1,1}){
            arm(bronze,at(0,1.22,0),at(.74*s,1.75,0),.31,.32,10);
            arm(dark,at(.74*s,1.64,0),at(.74*s,2.8,0),.34,.52,11);
            arm(gold,at(.86*s,2.63,0),at(.96*s,2.63,0),.37,.37,12);
        }
        arm(dark,at(-.9,2.63,0),at(.9,2.63,0),.52,.52,10);
        arm(ivory,tube(-1.12),tube(2.42),.94,.94,12);
        for(double t:new double[]{-.99,-.53,.52,1.95,2.3})
            arm(t>0?bronze:dark,tube(t-.075),tube(t+.075),1.04,1.04,12);
        arm(dark,tube(-1.4),tube(-1.1),.63,.63,11);
        arm(gold,tube(-1.61),tube(-1.38),.31,.31,12);
        arm(dark,tube(-1.81),tube(-1.59),.23,.23,10);
        arm(dark,tube(2.38),tube(2.96),1.17,1.17,10);
        arm(gold,tube(2.96),tube(3.07),1.18,1.18,13);
        arm(Material.CYAN_CONCRETE,tube(3.07),tube(3.11),1,1,14);
        arm(Material.LIGHT_BLUE_STAINED_GLASS,tube(3.11),tube(3.17),.96,.96,15);
        arm(dark,tube(-.69).add(new Vector(.56*SCALE,0,0)),tube(.46).add(new Vector(.56*SCALE,0,0)),.18,.18,12);
        for(double t:new double[]{-1.38,-.4,.58,1.56,2.54,3.02}){
            Vector point=tube(t);
            Interaction hit=model(point.toLocation(school).subtract(0,.235,0),Interaction.class,e->{
                e.setInteractionWidth(0.5f);e.setInteractionHeight(0.5f);e.setResponsive(true);
            });
            controls.add(hit.getUniqueId());
        }
        // Warm brass azimuth scale with illuminated cardinal points.
        for(int i=0;i<32;i++){
            double angle=i*PI/16,r=i%8==0?2.05:i%4==0?2.23:2.39;
            arm(i%8==0?Material.SEA_LANTERN:gold,at(cos(angle)*r,.018,sin(angle)*r),
                at(cos(angle)*2.63,.018,sin(angle)*2.63),i%4==0?.10:.05,.024,13);
        }
        label(283,-26.11,110.24,"렌즈  ·  우클릭",NamedTextColor.GOLD,.48f);
        // Small return portal on the edge of the desk. The aisle stays clear.
        double px=282.25,py=-27.62,pz=110.36;
        for(int i=0;i<16;i++){
            double a=i*PI/8,b=(i+1)*PI/8;
            beam(i%4==0?Material.SEA_LANTERN:Material.CYAN_STAINED_GLASS,
                new Vector(px+.23*cos(a),py+.23*sin(a),pz),new Vector(px+.23*cos(b),py+.23*sin(b),pz),.055,.055,15);
        }
        portal=model(new Location(school,px,py-.26,pz),Interaction.class,e->{
            e.setInteractionWidth(.52f);e.setInteractionHeight(.55f);e.setResponsive(true);
        });
        label(px,py+.33,pz,"관측구",NamedTextColor.AQUA,.43f);
        label(285.8,-26.59,113.84,"QUASAR   ·   지구과학실험실 Ⅰ",NamedTextColor.AQUA,.64f);
        tape.add(bucket(DRIP_X+1,true));
        moved=bucket(DRIP_X,false);
        int stripeStart=models.size();
        for(int i:new int[]{-1,1}){
            beam(Material.YELLOW_CONCRETE,new Vector(286.14,-28.68,DRIP_Z+i*.365),
                new Vector(286.86,-28.68,DRIP_Z+i*.365),.02,.10,12);
            beam(Material.YELLOW_CONCRETE,new Vector(286.5+i*.365,-28.68,108.14),
                new Vector(286.5+i*.365,-28.68,108.86),.02,.10,12);
        }
        tape.addAll(models.subList(stripeStart,models.size()));
        int wetStart=models.size();
        for(int i=0;i<4;i++)beam(Material.LIGHT_BLUE_STAINED_GLASS,
            new Vector(285.18+i*.065,Y+.014,108.15+i*.24),
            new Vector(286.71-i*.15,Y+.014,108.15+i*.24),.26,.025,12);
        puddle.addAll(models.subList(wetStart,models.size()));
        check(models.stream().allMatch(Entity::isValid),"Missing lab models");
    }
    void close(){
        story.close();
        quest.close();
        if(task!=null)task.cancel();
        HandlerList.unregisterAll(this);
        for(Entity e:models)if(e.isValid())e.remove();
        if(npcs!=null)npcs.close();
        models.clear();controls.clear();
    }
}
