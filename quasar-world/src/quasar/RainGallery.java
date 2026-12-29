package quasar;

import java.util.*;
import java.util.function.Consumer;
import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import net.kyori.adventure.text.Component;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static java.lang.Math.*;
import static quasar.TesseractScene.*;
import static quasar.RainPlan.*;

/** Static scenery belongs to the world. Stories and changing props belong to individual viewers. */
final class RainGallery {
    private final QuasarWorld plugin;
    private final World world;
    private final List<Entity> art=new ArrayList<>();
    private final List<Chunk> tickets=new ArrayList<>();
    private final List<Room> rooms=new ArrayList<>();
    private Interaction drop;
    private final List<BlockDisplay> rocks=new ArrayList<>();
    private final List<Mannequin> memories=new ArrayList<>();
    private final List<Entity> reflection=new ArrayList<>();
    private final Particle.DustOptions blue=new Particle.DustOptions(Color.fromRGB(82,204,255),1.08f),
        gold=new Particle.DustOptions(Color.fromRGB(255,188,55),1.3f);
    RainGallery(QuasarWorld plugin,World world){this.plugin=plugin;this.world=world;}
    private void ticket(int x,int z){
        if(world.addPluginChunkTicket(x>>4,z>>4,plugin))tickets.add(world.getChunkAt(x>>4,z>>4));
    }
    private Location loc(double x,double y,double z){return new Location(world,CX+.5+x,DECK+y,CENTER_Z+.5+z);}
    Location destination(){return loc(BX,.6,BZ);}
    Location dropPoint(){return new Location(world,DROP_X,DROP_Y,DROP_Z);}
    boolean isDrop(Entity e){return e==drop;}
    void install(){
        RainPlan plan=new RainPlan();
        rooms.addAll(plan.rooms);
        Map<Integer,BlockData> palette=new HashMap<>();
        List<Cell> pending=new ArrayList<>();
        for(var row:plan.blocks.entrySet()){
            Cell c=row.getKey();
            var block=world.getBlockAt(CX+c.x(),DECK+c.y(),CENTER_Z+c.z());
            var data=palette.computeIfAbsent(row.getValue(),i->Bukkit.createBlockData("minecraft:"+LabSnapshot.data(i)));
            if(block.getType()==data.getMaterial())continue;
            if(!block.isEmpty())throw new IllegalStateException("Unowned QUASAR block at "+c+" "+block.getType());
            pending.add(c);
        }
        for(Cell c:pending)world.getBlockAt(CX+c.x(),DECK+c.y(),CENTER_Z+c.z())
            .setBlockData(palette.get(plan.blocks.get(c)),false);
        for(var row:plan.blocks.entrySet()){
            Cell c=row.getKey();
            if(world.getBlockAt(CX+c.x(),DECK+c.y(),CENTER_Z+c.z()).getType()!=palette.get(row.getValue()).getMaterial())
                throw new IllegalStateException("2F lab block mismatch at "+c);
        }
        for(int z=25;z<=33;z++)for(int y=0;y<=2;y++)if(!loc(0,y,z).getBlock().isEmpty())
            throw new IllegalStateException("Missing approach to last bucket "+z+" "+y);
        if(destination().getBlock().getType()!=Material.WATER_CAULDRON || !loc(BX-1,0,BZ).getBlock().isEmpty())
            throw new IllegalStateException("No space to move last bucket");
        ticket(0,150);ticket(0,90);
        for(Room r:rooms){
            ticket(CX+r.x(),CENTER_Z+r.z());
            Location l=loc(r.x(),r.y()+2.85,r.z()-4.67);
            spawn(l,TextDisplay.class,d->{
                d.text(Component.text("2층 지구과학실험실 Ⅰ  ·  "+(r.goal()?"첨벙첨벙...":TIMES[r.moment()]),r.goal()?GOLD:AQUA));
                d.setBillboard(Display.Billboard.CENTER);d.setBrightness(new Display.Brightness(15,15));
                d.setViewRange(.26f);d.setShadowed(true);
            });
            if(!r.goal() && r.moment()>=3 && r.moment()!=5){
                Location stand=loc(r.x()+(r.moment()==3?6:2.4),r.y(),r.z()+2.24);
                stand.setYaw(180);stand.setPitch(31);
                memories.add(spawn(stand,Mannequin.class,m->{
                    m.setImmovable(true);m.setCanPickupItems(false);m.setSilent(true);m.setCollidable(false);
                    m.setDescription(Component.empty());m.customName(Component.empty());
                    m.getEquipment().setItemInMainHand(new ItemStack(r.moment()==3?Material.BUCKET:Material.PAPER));
                    m.getEquipment().setChestplate(new ItemStack(Material.LEATHER_CHESTPLATE));
                }));
            }
        }
        drop=spawn(dropPoint().subtract(0,1.65,0),Interaction.class,e->{
            e.setInteractionWidth(3.4f);e.setInteractionHeight(3.4f);e.setResponsive(true);
        });
        // The window strip, two rows of ceiling lamps and workbenches are upside down in the drop.
        mirror(Material.LIGHT_BLUE_STAINED_GLASS,0,0,0,2.84,2.84,2.84);
        mirror(Material.LIGHT_BLUE_STAINED_GLASS,0,1.65,0,1.58,.47,1.58);
        mirror(Material.SEA_LANTERN,0,2.02,0,.44,.31,.44);
        mirror(Material.WHITE_CONCRETE,0,.46,0,2.58,.12,1.3);
        for(int side:new int[]{-1,1}){
            mirror(Material.TINTED_GLASS,0,.09,side*.61,2.5,.56,.06);
            for(int x=-2;x<=2;x++){
                mirror(Material.SEA_LANTERN,x*.53,-.31,side*.27,.19,.13,.19);
                mirror(Material.WHITE_CONCRETE,x*.53,.08,side*.62,.075,.65,.085);
            }
        }
        for(int x=-1;x<=1;x++)mirror(Material.MANGROVE_PLANKS,-.18+x*.55,.3,0,.32,.17,.46);
        mirror(Material.YELLOW_CONCRETE,.82,.29,-.14,.19,.21,.19);
        for(int j=0;j<8;j++){
            int i=j;
            rocks.add(spawn(new Location(world,.5,110.5,90.5),BlockDisplay.class,d->{
                d.setBlock((i%2==0?Material.TUFF:Material.GILDED_BLACKSTONE).createBlockData());
                d.setBrightness(new Display.Brightness(10,9));d.setViewRange(2.5f);
                d.setInterpolationDuration(4);
            }));
        }
        updateRocks(0);
        plugin.getLogger().info("RAIN GALLERY READY | "+rooms.size()+" Earth Science I rooms | "+plan.blocks.size()+
            " verified blocks | "+pending.size()+" new | reflection "+reflection.size()+" | final bucket 1286 124 287");
    }
    private <T extends Entity>T spawn(Location l,Class<T> type,Consumer<T> init){
        T e=world.spawn(l,type,d->{d.setPersistent(false);d.setGravity(false);d.setInvulnerable(true);init.accept(d);});
        art.add(e);return e;
    }
    private void mirror(Material mat,double x,double y,double z,double sx,double sy,double sz){
        reflection.add(spawn(dropPoint(),BlockDisplay.class,d->{
            d.setBlock(mat.createBlockData());d.setViewRange(1.3f);
            d.setBrightness(new Display.Brightness(15,12));
            d.setTransformationMatrix(new Matrix4f().translate((float)(x-sx/2),(float)(y-sy/2),(float)(z-sz/2))
                .scale((float)sx,(float)sy,(float)sz));
        }));
    }
    void reflect(Player p,boolean hide){
        for(var e:reflection)if(hide)p.hideEntity(plugin,e);else p.showEntity(plugin,e);
        if(hide)p.hideEntity(plugin,drop);else p.showEntity(plugin,drop);
    }
    void updateRocks(int tick){
        if(tick%48==0)for(var actor:memories)if(actor.isValid())actor.swingMainHand();
        for(int i=0;i<rocks.size();i++){
            double a=tick*(.0021+.00021*i)+i*2.4;
            float x=(float)(cos(a)*(71+i*4)),z=(float)(sin(a)*(57+i*2)),y=(float)(-.2*x+.16*z+6+i%3);
            var r=rocks.get(i);
            r.setTransformationMatrix(new Matrix4f().translate(x,y,z).rotateXYZ(.013f*tick,.02f*i*tick,.37f*i).scale(.59f+i*.155f));
            r.setInterpolationDelay(0);
        }
    }
    Mannequin memory(Player p){
        var at=loc(2.48,0,FINAL_Z+2.36);
        at.setYaw(180);at.setPitch(-16);
        var actor=world.spawn(at,Mannequin.class,m->{
            m.setVisibleByDefault(false);m.setPersistent(false);m.setInvulnerable(true);
            m.setImmovable(true);m.setGravity(false);m.setSilent(true);m.setCollidable(false);
            m.setCanPickupItems(false);
            m.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile(p.getPlayerProfile()));
            m.setDescription(Component.text("방금 전",AQUA));m.customName(Component.empty());
            m.getEquipment().setItemInMainHand(new ItemStack(Material.PAPER));
        });
        p.showEntity(plugin,actor);
        return actor;
    }
    Location approach(Location pos){
        double x=pos.getX()-CX-.5,z=pos.getZ()-CENTER_Z-.5,y=pos.getY()-DECK;
        if(z<FINAL_Z-4 || z>FINAL_Z+4 || y<-.5 || y>2.5){
            if(Math.abs(x)>1.45 || Math.abs(y)>2.5)return loc(0,1,FINAL_Z-6);
            return loc(0,1,FINAL_Z-2);
        }
        if(x<4.5 && z>FINAL_Z-1.4)return loc(0,1,FINAL_Z-2);
        if(x<4.5)return loc(BX-1,1,FINAL_Z-2);
        return destination();
    }
    void trail(Player p,Location goal,boolean warm){
        Vector eye=p.getEyeLocation().toVector().subtract(new Vector(0,.52,0));
        Vector delta=goal.toVector().subtract(eye);
        if(delta.lengthSquared()<1)return;
        double dist=min(delta.length(),8);
        delta.normalize();
        for(int n=0;n<7;n++){
            double s=((n+(p.getTicksLived()%14)/14.)/7.)*dist;
            var v=eye.clone().add(delta.clone().multiply(s));
            p.spawnParticle(Particle.DUST,v.getX(),v.getY()+.1*sin(s*2),v.getZ(),1,0,0,0,0,warm?gold:blue);
        }
    }
    void rain(Player p,int tick){
        Location here=p.getLocation();
        for(Room r:rooms){
            double x=CX+r.x()+BX-.5,z=CENTER_Z+r.z()-.5;
            if(abs(here.getX()-x)>40 || abs(here.getZ()-z)>40 || abs(here.getY()-DECK-r.y())>43)continue;
            if(r.moment()!=0 || r.goal())for(int i=0;i<5;i++){
                double y=DECK+r.y()+32-((tick+i*26)%130)*32./130;
                p.spawnParticle(Particle.DUST,x,y,z,1,0,0,0,0,blue);
            }
        }
        for(int i=0;i<12;i++){
            double a=i*PI/6+tick*.02;
            p.spawnParticle(Particle.DUST,CX+BX+.5+.62*cos(a),DECK+.45,CENTER_Z+BZ+.5+.62*sin(a),1,0,0,0,0,gold);
        }
        if(tick%8==0)p.spawnParticle(Particle.END_ROD,destination(),3,.15,.47,.15,.014);
    }
    void close(){
        for(Entity e:art)e.remove();
        for(Chunk c:tickets)world.removePluginChunkTicket(c.getX(),c.getZ(),plugin);
        tickets.clear();art.clear();
    }
}
