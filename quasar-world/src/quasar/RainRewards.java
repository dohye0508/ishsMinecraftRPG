package quasar;

import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static org.bukkit.persistence.PersistentDataType.STRING;

/** End credits and a cosmetic tied to the RPG character. No real name or school ID is used. */
final class RainRewards implements Listener {
    private final QuasarWorld plugin;
    private final NamespacedKey owner;
    private final Map<UUID,Effect> effects=new HashMap<>();
    private record Effect(Object visit,Location center,int start){}
    private static final Particle.DustOptions DARK=new Particle.DustOptions(Color.fromRGB(9,4,21),1.8f),
        GOLDEN=new Particle.DustOptions(Color.fromRGB(255,172,58),.7f),
        CYAN=new Particle.DustOptions(Color.fromRGB(106,214,255),.65f);
    RainRewards(QuasarWorld plugin){this.plugin=plugin;owner=new NamespacedKey(plugin,"summer_souvenir");}
    private static void award(Player p,String id,String name){
        var data=PlayerManager.getInstance().getPlayerData(p);
        if(data==null || data.hasAchievement(id))return;
        data.addAchievement(id);
        p.sendMessage(Component.text("✦ 숨은 도전과제  ",GOLD).append(Component.text(name,WHITE)));
    }
    static void horizon(Player p){award(p,"quasar_horizon","중력을 거스른 자");}
    private static String characterId(Player p){
        var data=PlayerManager.getInstance().getPlayerData(p);
        if(data==null)return "";
        return (data.getUuid()==null?p.getUniqueId():data.getUuid()).toString();
    }
    private String id(ItemStack i){
        return i==null || i.getType()!=Material.WHITE_DYE || !i.hasItemMeta()?null:
            i.getItemMeta().getPersistentDataContainer().get(owner,STRING);
    }
    boolean ensure(Player p,boolean notify){
        if(PlayerManager.getInstance().getPlayerData(p)==null)return false;
        horizon(p);
        award(p,"quasar_fall","끝나지 않은 낙하");
        award(p,"quasar_bucket","그냥 양동이를 옮기면 되잖아");
        String character=characterId(p);
        var inv=p.getInventory();
        if(character.equals(id(p.getItemOnCursor())))return true;
        for(var item:inv.getContents())if(character.equals(id(item)))return true;
        if(inv.firstEmpty()<0){
            if(notify)p.sendMessage("§e가방을 한 칸 비우면 관측 기념품이 들어와요.");
            return false;
        }
        var paper=new ItemStack(Material.WHITE_DYE);
        paper.editMeta(m->{
            m.getPersistentDataContainer().set(owner,STRING,character);
            m.displayName(Component.text("작년 여름의 젖은 휴지",AQUA).decoration(TextDecoration.ITALIC,false));
            m.lore(List.of(Component.text("이 휴지는 약 1년 동안 빗방울 하나를 흡수하고 있었다.",GRAY),
                Component.text("아직도 마르지 않았다.",WHITE),Component.text("우클릭  ·  작은 블랙홀    ❖  캐릭터 귀속",GOLD)));
            m.setEnchantmentGlintOverride(true);m.setMaxStackSize(1);
        });
        inv.setItem(inv.firstEmpty(),paper);
        p.sendMessage("§b[관측 기념품] 작년 여름의 젖은 휴지  §7·  우클릭");
        return true;
    }
    private void use(Player p,ItemStack item){
        Object visit=plugin.visit(p);
        if(visit==null || !characterId(p).equals(id(item)) || plugin.inScene(p))return;
        var old=effects.get(p.getUniqueId());
        if(old!=null && old.visit==visit && p.getTicksLived()-old.start<100)return;
        var at=p.getEyeLocation();
        effects.put(p.getUniqueId(),new Effect(visit,at.add(at.getDirection().multiply(1.95)),p.getTicksLived()));
    }
    void tick(){
        effects.entrySet().removeIf(entry->{
            Player p=Bukkit.getPlayer(entry.getKey());
            Effect e=entry.getValue();
            if(p==null || p.isDead() || p.getWorld()!=e.center.getWorld() || plugin.visit(p)!=e.visit || plugin.inScene(p))return true;
            int age=p.getTicksLived()-e.start;
            if(age>=100)return true;
            if(age<0 || age>=54)return false;
            double scale=Math.min(1,Math.min((age+2)/9.,(54-age)/13.));
            p.spawnParticle(Particle.DUST,e.center,12,.084*scale,.075*scale,.084*scale,0,DARK);
            Vector right=new Vector(1,0,0).rotateAroundY(-Math.toRadians(e.center.getYaw()));
            Vector forward=new Vector(right.getZ(),0,-right.getX());
            for(int i=0;i<20;i++){
                double a=i*Math.PI/10+age*.22,r=scale*(.36+.06*Math.sin(4*a+age*.1));
                var point=e.center.clone().add(right.clone().multiply(r*Math.cos(a)))
                    .add(forward.clone().multiply(r*Math.sin(a))).add(0,.11*scale*Math.cos(a),0);
                p.spawnParticle(Particle.DUST,point,1,0,0,0,0,i%4==0?CYAN:GOLDEN);
            }
            return false;
        });
    }
    @EventHandler public void click(PlayerInteractEvent e){
        if(id(e.getItem())==null || !e.getAction().isRightClick())return;
        e.setCancelled(true);use(e.getPlayer(),e.getItem());
    }
    @EventHandler public void entity(PlayerInteractEntityEvent e){
        var item=e.getPlayer().getInventory().getItem(e.getHand());
        if(id(item)!=null){e.setCancelled(true);use(e.getPlayer(),item);}
    }
    @EventHandler public void interactAt(PlayerInteractAtEntityEvent e){entity(e);}
    @EventHandler public void drop(PlayerDropItemEvent e){if(id(e.getItemDrop().getItemStack())!=null)e.setCancelled(true);}
    @EventHandler public void death(PlayerDeathEvent e){e.getDrops().removeIf(i->id(i)!=null);}
    @EventHandler public void move(InventoryClickEvent e){
        var inv=e.getWhoClicked().getInventory();
        ItemStack extra=e.getClick()==ClickType.SWAP_OFFHAND?inv.getItemInOffHand():
            e.getHotbarButton()>=0?inv.getItem(e.getHotbarButton()):null;
        if(id(e.getCurrentItem())==null && id(e.getCursor())==null && id(extra)==null)return;
        if(e.getClickedInventory()!=inv || e.getSlot()<0 || e.getSlot()>35 ||
            e.isShiftClick() || e.getAction().name().contains("DROP") || e.getAction()==InventoryAction.COLLECT_TO_CURSOR ||
            e.getAction().name().contains("BUNDLE") || e.getAction()==InventoryAction.CLONE_STACK || e.getClick()==ClickType.SWAP_OFFHAND)e.setCancelled(true);
    }
    @EventHandler public void drag(InventoryDragEvent e){if(id(e.getOldCursor())!=null)e.setCancelled(true);}
    @EventHandler public void swap(PlayerSwapHandItemsEvent e){if(id(e.getMainHandItem())!=null||id(e.getOffHandItem())!=null)e.setCancelled(true);}
    @EventHandler public void quit(PlayerQuitEvent e){effects.remove(e.getPlayer().getUniqueId());}
    void close(){HandlerList.unregisterAll(this);effects.clear();}
}
