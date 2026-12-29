package quasar;

import java.util.*;
import java.util.logging.Level;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static org.bukkit.persistence.PersistentDataType.*;
import static quasar.LensStory.*;

/** The RPG saves PDC and inventory together. A seat UUID is only used for ephemeral displays. */
final class LensQuest implements Listener {
    private final QuasarWorld plugin;
    private final EarthLab room;
    private final World school;
    private final NamespacedKey wipes,cleared,tissue;
    private final Map<UUID,View> views=new HashMap<>();
    private int clock;
    private static final class View {
        final Object visit;
        final LensStory story=new LensStory();
        RainShow show;
        BossBar bar;
        int nextHint;
        View(Object visit){this.visit=visit;}
    }
    LensQuest(QuasarWorld plugin,EarthLab room,World school){
        this.plugin=plugin;this.room=room;this.school=school;
        wipes=new NamespacedKey(plugin,"lens_wipes");
        cleared=new NamespacedKey(plugin,"lens_crossed");
        tissue=new NamespacedKey(plugin,"lens_tissue");
    }
    void verify(){
        if(!marked(sheet(false,3)) || !marked(sheet(true,1)) ||
                marked(new ItemStack(Material.PAPER)) || marked(new ItemStack(Material.WHITE_DYE)))
            throw new IllegalStateException("Invalid lens quest items");
        LensShow.verify(plugin,room.arrival());
        plugin.getLogger().info("LENS READY | 3 wipes | PAPER -> WHITE_DYE | ??? at 36 ticks | transfer at 96 ticks | private displays verified");
    }
    String status(){return "lens ready, playing "+views.values().stream().filter(v->v.story.playing()).count();}
    private int count(Player p){return p.getPersistentDataContainer().getOrDefault(wipes,INTEGER,IDLE);}
    boolean active(Player p){return count(p)!=IDLE;}
    boolean playing(Player p){View v=views.get(p.getUniqueId());return v!=null && v.story.playing();}
    private boolean done(Player p){return p.getPersistentDataContainer().has(cleared,BYTE);}
    private boolean inRoom(Player p){
        return !p.isDead() && room.contains(p.getLocation());
    }
    private View view(Player p){
        Object session=plugin.visit(p);
        if(session==null || !inRoom(p))return null;
        View v=views.get(p.getUniqueId());
        if(v!=null && v.visit!=session){detach(p);v=null;}
        if(v==null){v=new View(session);views.put(p.getUniqueId(),v);}
        return v;
    }
    private void detach(Player p){
        View v=views.remove(p.getUniqueId());
        if(v==null)return;
        if(v.show!=null)v.show.close();
        if(v.bar!=null)p.hideBossBar(v.bar);
        if(v.story.playing())p.clearTitle();
    }
    private void bar(Player p,View v,int n){
        int age=v.story.elapsed(clock);
        String text=name(age);
        if(age<GLITCH)text+="    "+n+" / "+TOTAL+"  ·  "+(hasPaper(p)?"책상 위 렌즈 우클릭":"정도윤에게 휴지 받기");
        boolean unknown=age>=GLITCH;
        var line=Component.text(text,unknown?LIGHT_PURPLE:AQUA);
        var color=unknown?BossBar.Color.PURPLE:BossBar.Color.BLUE;
        float progress=age>=UNKNOWN?Math.clamp(1-(age-UNKNOWN)/(float)(CROSS-UNKNOWN),0,1):n/(float)TOTAL;
        if(v.bar==null){
            v.bar=BossBar.bossBar(line,progress,color,BossBar.Overlay.PROGRESS);
            p.showBossBar(v.bar);
        }else v.bar.name(line).color(color).progress(progress);
    }
    private ItemStack sheet(boolean wet,int amount){
        ItemStack item=new ItemStack(wet?Material.WHITE_DYE:Material.PAPER,amount);
        item.editMeta(m->{
            m.displayName(Component.text(wet?"젖은 휴지":"마른 휴지",wet?AQUA:WHITE)
                .decoration(TextDecoration.ITALIC,false));
            m.lore(List.of(Component.text(wet?"빗물을 잔뜩 머금었다.":"지구과학실험실 Ⅰ 망원경을 우클릭하세요.",GRAY)
                .decoration(TextDecoration.ITALIC,false),Component.text("QUASAR  ·  퀘스트용",DARK_AQUA)));
            m.getPersistentDataContainer().set(tissue,BYTE,(byte)(wet?2:1));
        });
        return item;
    }
    private boolean marked(ItemStack i){
        return i!=null && (i.getType()==Material.PAPER || i.getType()==Material.WHITE_DYE)
            && i.hasItemMeta() && i.getItemMeta().getPersistentDataContainer().has(tissue,BYTE);
    }
    private static boolean empty(ItemStack i){return i==null || i.getType().isAir();}
    // Only our own stacks and empty storage slots are candidates. Check capacity before changing a slot.
    private boolean supply(Player p,int next){
        var inv=p.getInventory();
        var need=supplies(next);
        List<Integer> slots=new ArrayList<>();
        for(int i=0;i<inv.getSize();i++)if(marked(inv.getItem(i)))slots.add(i);
        int owned=slots.size();
        int storage=inv.getStorageContents().length;
        for(int i=0;i<storage && slots.size()<need.slots();i++)
            if(empty(inv.getItem(i)))slots.add(i);
        if(slots.size()<need.slots()){
            p.sendActionBar(Component.text("인벤토리에 빈칸 한 개가 필요해요.",YELLOW));
            return false;
        }
        int used=0;
        if(need.paper()>0)inv.setItem(slots.get(used++),sheet(false,need.paper()));
        if(need.wet()>0)inv.setItem(slots.get(used++),sheet(true,need.wet()));
        for(int i=used;i<owned;i++)inv.setItem(slots.get(i),null);
        if(used>0 && slots.getFirst()<9)inv.setHeldItemSlot(slots.getFirst());
        return true;
    }
    private boolean hasPaper(Player p){
        for(ItemStack item:p.getInventory().getStorageContents())
            if(marked(item) && item.getType()==Material.PAPER)return true;
        return false;
    }
    private String tip(Player p){
        return switch(use(count(p),done(p))){
            case TALK -> "2층 지구과학실험실 Ⅰ의 정도윤을 우클릭하세요.";
            case WIPE -> hasPaper(p)?"책상 위 망원경의 렌즈를 우클릭해서 닦으세요.":"선배에게 말을 걸어 휴지를 다시 받으세요.";
            case RESUME -> "책상 위 망원경을 우클릭해서 관측을 이어가세요.";
            case TRAVEL -> "망원경을 우클릭하거나 푸른 관측구를 우클릭하세요.";
        };
    }
    void guide(Player p){p.sendMessage(Component.text("QUASAR  │  ",AQUA).append(Component.text(tip(p),WHITE)));}
    void talk(Player p){
        View v=view(p);
        if(v==null || !v.story.accept(clock))return;
        int n=count(p);
        if(n==TOTAL){guide(p);return;}
        if(!supply(p,Math.max(0,n)))return;
        if(n==IDLE){
            n=0;
            p.getPersistentDataContainer().set(wipes,INTEGER,n);
            p.sendMessage(Component.text("[체험] 지구과학실험실 Ⅰ  ·  휴지 세 장으로 책상 위 망원경을 닦으세요.",YELLOW));
            LensShow.title(p,"렌즈 닦기",20,false);
        }else p.sendMessage(Component.text("선배 〉 남은 휴지 여기 있어. 물통은 건드리지 마.",YELLOW));
        p.playSound(p.getLocation(),Sound.ITEM_BOOK_PAGE_TURN,.7f,1.2f);
        bar(p,v,n);
        p.sendActionBar(Component.text(tip(p),AQUA));
        v.nextHint=clock+45;
    }
    void wipe(Player p){
        View v=view(p);
        if(v==null || !v.story.accept(clock))return;
        int n=count(p);
        switch(use(n,done(p))){
            case TALK -> {guide(p);return;}
            case TRAVEL -> {travel(p);return;}
            case WIPE -> {
                if(!hasPaper(p)){guide(p);return;}
                if(!supply(p,n+1))return;
                p.getPersistentDataContainer().set(wipes,INTEGER,++n);
                LensShow.wipe(p,n);
                p.sendActionBar(Component.text("마른 휴지 × "+(TOTAL-n)+"   →   젖은 휴지 × "+n,AQUA));
                v.nextHint=clock+30;
            }
            case RESUME -> { /* The third wipe was saved before a disconnect or an interrupted teleport. */ }
        }
        if(n==TOTAL){
            v.story.start(clock);
            if(v.bar!=null){p.hideBossBar(v.bar);v.bar=null;}
            v.show=new RainShow(plugin,p);v.show.room(0);
            return;
        }
        bar(p,v,n);
    }
    private void travel(Player p){
        if(plugin.enterSpace(p,false,room.arrival(),false))
            p.playSound(p.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,.7f,.6f);
    }
    void gate(Player p){
        View v=view(p);
        if(v==null || v.story.playing())return;
        if(use(count(p),done(p))==Use.TRAVEL){
            if(v.story.accept(clock))travel(p);
        }else if(clock>=v.nextHint){
            p.sendActionBar(Component.text(tip(p),YELLOW));v.nextHint=clock+35;
        }
    }
    void cancel(Player p){
        if(count(p)==IDLE){p.sendMessage("진행 중인 렌즈 닦기 퀘스트가 없어요.");return;}
        detach(p);supply(p,IDLE);
        p.getPersistentDataContainer().remove(wipes);
        p.sendMessage("렌즈 닦기를 취소했어요. 선배에게 다시 받을 수 있어요.");
    }
    private void cross(Player p,View v){
        // Teleport fires PlayerChangedWorldEvent synchronously. Keep the saved checkpoint until success.
        detach(p);
        if(!plugin.enterSpace(p,false,room.arrival(),true)){
            p.sendMessage("망원경을 우클릭하면 관측을 다시 시도할 수 있어요.");
            return;
        }
        if(plugin.visit(p)!=v.visit)return;
        supply(p,IDLE);
        var data=p.getPersistentDataContainer();
        data.set(cleared,BYTE,(byte)1);data.remove(wipes);
        room.demoArrival(p);
        p.playSound(p.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,.85f,.54f);
        World here=p.getWorld();
        Bukkit.getScheduler().runTaskLater(plugin,()->{
            if(p.isOnline() && !p.isDead() && p.getWorld()==here && plugin.visit(p)==v.visit &&
                    p.getLocation().distanceSquared(SpaceGenerator.entry(here))<64)
                p.sendActionBar(Component.text("유리 길 너머에서 부유합니다.   ·   /퀘이사 복귀",AQUA));
        },64);
    }
    private void update(Player p){
        if(!inRoom(p) || !plugin.authenticated(p) || !active(p)){detach(p);return;}
        View v=view(p);
        if(v==null){detach(p);return;}
        int n=count(p);
        if(v.story.playing()){
            if(n!=TOTAL){detach(p);return;}
            int t=v.story.elapsed(clock);
            if(t>=148){cross(p,v);return;}
            v.show.room(t);
            return;
        }
        if(n!=IDLE && (v.bar==null || clock%10==0))bar(p,v,n);
        if(n>=0 && n<TOTAL && clock%4==0)LensShow.drops(p,TOTAL-n,clock);
        if(clock>=v.nextHint){
            p.sendActionBar(Component.text(tip(p),n==IDLE?YELLOW:AQUA));
            v.nextHint=clock+70;
        }
    }
    void tick(){
        clock+=2;
        for(Player p:school.getPlayers()){
            if(!views.containsKey(p.getUniqueId()) && !inRoom(p))continue;
            try{update(p);}
            catch(RuntimeException error){
                detach(p);
                plugin.getLogger().log(Level.SEVERE,"Lens quest scene interrupted, checkpoint retained",error);
            }
        }
    }
    void close(){
        HandlerList.unregisterAll(this);
        for(Player p:Bukkit.getOnlinePlayers())detach(p);
        for(var v:views.values())if(v.show!=null)v.show.close();
        views.clear();
    }
    @EventHandler public void leave(PlayerChangedWorldEvent e){detach(e.getPlayer());}
    @EventHandler public void quit(PlayerQuitEvent e){detach(e.getPlayer());}
    @EventHandler public void death(PlayerDeathEvent e){
        detach(e.getEntity());e.getDrops().removeIf(this::marked);
    }
    @EventHandler public void drop(PlayerDropItemEvent e){
        if(marked(e.getItemDrop().getItemStack()))e.setCancelled(true);
    }
    @EventHandler public void swap(PlayerSwapHandItemsEvent e){
        if(marked(e.getMainHandItem())||marked(e.getOffHandItem()))e.setCancelled(true);
    }
    @EventHandler public void move(InventoryClickEvent e){
        if(marked(e.getCurrentItem()) || marked(e.getCursor()) ||
           (e.getHotbarButton()>=0 && marked(e.getWhoClicked().getInventory().getItem(e.getHotbarButton()))) ||
           (e.getClick()==ClickType.SWAP_OFFHAND && marked(e.getWhoClicked().getInventory().getItemInOffHand())))
            e.setCancelled(true);
    }
    @EventHandler public void drag(InventoryDragEvent e){if(marked(e.getOldCursor()))e.setCancelled(true);}
    @EventHandler public void useBlock(PlayerInteractEvent e){
        if(e.getAction().isRightClick() && marked(e.getItem()))e.setCancelled(true);
    }
    @EventHandler public void useEntity(PlayerInteractEntityEvent e){
        if(marked(e.getPlayer().getInventory().getItem(e.getHand())))e.setCancelled(true);
    }
    @EventHandler public void useAt(PlayerInteractAtEntityEvent e){useEntity(e);}
}
