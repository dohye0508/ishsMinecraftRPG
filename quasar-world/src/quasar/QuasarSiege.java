package quasar;

import java.lang.reflect.Method;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.potion.*;
import static quasar.QuasarTrade.*;

/** Use the festival plugin when installed. The older local test server only has character accounts. */
final class QuasarSiege implements Listener {
    private final QuasarWorld plugin;
    private final World school;
    private final Object game;
    private Method round, running, exchange;
    private Object quests;
    private Object match;
    private final Map<String,Core> teams=new LinkedHashMap<>();
    static final class Core {
        final int x,z;
        final String team;
        int hp=100;
        long lock,guard,repair,reset;
        Core(String team,int x,int z){this.team=team;this.x=x;this.z=z;}
        void refresh(long now){if(hp==0 && now>=reset){hp=100;lock=guard=repair=0;}}
        boolean hit(boolean bucket,long now){
            refresh(now);
            if(hp==0 || now<guard)return false;
            hp=Math.max(0,hp-(bucket?5:10));
            if(bucket){lock=now+15000;guard=0;}
            else if(now>=lock)guard=now+3000;
            if(hp==0)reset=now+30000;
            return true;
        }
        boolean repairable(long now){return hp>0 && hp<100 && now>=lock && now>=repair;}
    }
    QuasarSiege(QuasarWorld plugin,World school){
        this.plugin=plugin;this.school=school;
        Object nativeGame=null;
        try{
            var rpg=Bukkit.getPluginManager().getPlugin("ishsMinecraftRpg");
            nativeGame=rpg.getClass().getMethod("festival").invoke(rpg);
            if(nativeGame==null)throw new IllegalStateException("Festival not ready");
            quests=nativeGame.getClass().getField("quests").get(nativeGame);
            exchange=quests.getClass().getMethod("quasarExchange",Player.class,boolean.class,boolean.class);
            match=nativeGame.getClass().getField("match").get(nativeGame);
            round=match.getClass().getMethod("round");running=match.getClass().getMethod("running");
        }catch(NoSuchMethodException missing){
            if(nativeGame!=null)throw new IllegalStateException("Unsupported match API",missing);
        }catch(ReflectiveOperationException ex){throw new IllegalStateException("Festival unavailable",ex);}
        game=nativeGame;
        add("WIN",131,-43);add("LOTTOL",447,-43);add("QUASAR",447,437);
        add("PLUTONIUM",131,437);add("LOGIC",-40,197);add("TNT",618,197);
    }
    private void add(String team,int x,int z){teams.put(team,new Core(team,x,z));}
    boolean nativeMatch(){return game!=null;}
    boolean authorize(Player player,boolean bucket,boolean commit){
        if(game==null)return true;
        try{return Boolean.TRUE.equals(exchange.invoke(quests,player,bucket,commit));}
        catch(ReflectiveOperationException e){
            plugin.getLogger().warning("School quest handoff failed: "+e.getClass().getSimpleName());
            player.sendMessage("교환 기록을 저장하지 못했습니다. 재료는 그대로예요.");
            return false;
        }
    }
    String mode(){return game!=null?"festival":"local rehearsal";}
    int round(){
        if(game==null)return 0;
        try{return (boolean)running.invoke(match)?(int)round.invoke(match):-1;}
        catch(ReflectiveOperationException e){return -1;}
    }
    void details(Player p){
        if(game!=null){p.sendMessage("축제 거점전  ·  소속 팀의 특수 아이템으로 적 신호기를 우클릭하세요.");return;}
        p.sendMessage("§b거점전 연습  §7·  신호기 우클릭  ·  Y -44");
        long now=System.currentTimeMillis();
        for(Core c:teams.values()){
            c.refresh(now);p.sendMessage("§f"+c.team+" §7("+c.x+", "+c.z+")  §b"+c.hp+"/100"+(c.lock>now?"  §c수리 불가":""));
        }
    }
    private Core core(Block b){
        if(b==null||b.getWorld()!=school||b.getType()!=Material.BEACON||b.getY()!=-44)return null;
        for(Core c:teams.values())if(b.getX()==c.x&&b.getZ()==c.z)return c;
        return null;
    }
    @EventHandler(priority=EventPriority.LOWEST)
    public void click(PlayerInteractEvent e){
        if(!e.getAction().isRightClick())return;
        String id=special(e.getItem());
        Core c=core(e.getClickedBlock());
        if(game!=null){
            // Let the native listener handle all beacon interactions, including its own cooldowns.
            if(!id.isEmpty() && (e.getClickedBlock()==null||e.getClickedBlock().getType()!=Material.BEACON))e.setCancelled(true);
            return;
        }
        if(c==null && id.isEmpty())return;
        e.setCancelled(true);
        Player p=e.getPlayer();
        if(c==null || e.getHand()!=EquipmentSlot.HAND || !plugin.authenticated(p) ||
           p.getGameMode()==GameMode.SPECTATOR || p.getLocation().distanceSquared(e.getClickedBlock().getLocation())>49)return;
        String team=club(p);
        long now=System.currentTimeMillis();c.refresh(now);
        if(c.team.equals(team)){
            if(!c.repairable(now)){p.sendMessage(c.team+" "+c.hp+"/100 · "+(now<c.lock?"빗물로 수리 차단 중":"지금은 수리할 수 없어요."));return;}
            var inv=copy(p.getInventory().getStorageContents());
            if(!take(inv,new ItemStack(Material.IRON_INGOT),4)){p.sendMessage("수리에 철 주괴 4개가 필요해요.");return;}
            p.getInventory().setStorageContents(inv);c.repair=now+30000;c.hp=Math.min(100,c.hp+5);
            p.sendMessage("수리 완료 · "+c.hp+"/100");return;
        }
        if(!member(p)||id.isEmpty()){p.sendMessage(c.team+"  ·  "+c.hp+"/100");return;}
        boolean bucket=id.equals(BUCKET);
        if(!c.hit(bucket,now)){p.sendMessage(c.hp==0?"연습 거점 재생 중":"방어 태세가 유지 중이에요.");return;}
        var hand=p.getInventory().getItemInMainHand();
        hand.setAmount(hand.getAmount()-1);
        p.getInventory().setItemInMainHand(hand.getAmount()==0?null:hand);
        Location target=e.getClickedBlock().getLocation().add(.5,.5,.5);
        for(Player q:Bukkit.getOnlinePlayers()){
            if(!plugin.authenticated(q) || !c.team.equals(club(q)))continue;
            q.sendMessage("§c[거점 연습] QUASAR의 공격! §f"+c.team+" "+c.hp+"/100");
            q.playSound(q.getLocation(),Sound.BLOCK_BELL_USE,.7f,.8f);
            if(!bucket && q.getWorld()==school && target.distanceSquared(q.getLocation())<=1600)
                q.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING,200,0));
        }
        school.spawnParticle(bucket?Particle.SPLASH:Particle.END_ROD,target,55,.65,.86,.65,.12);
        school.playSound(target,bucket?Sound.ITEM_BUCKET_EMPTY:Sound.BLOCK_AMETHYST_BLOCK_CHIME,.9f,1);
        p.sendMessage("§b[거점 연습] "+c.team+" "+c.hp+"/100 · "+(bucket?"수리·방어 15초 차단":"반경 40블록 수비수 10초 발광"));
    }
    @EventHandler public void bucket(PlayerBucketEmptyEvent e){if(!special(e.getItemStack()).isEmpty() ||
        !special(e.getPlayer().getInventory().getItem(e.getHand())).isEmpty())e.setCancelled(true);}
    @EventHandler public void place(BlockPlaceEvent e){if(!special(e.getItemInHand()).isEmpty())e.setCancelled(true);}
    @EventHandler public void dispense(BlockDispenseEvent e){if(!special(e.getItem()).isEmpty())e.setCancelled(true);}
    @EventHandler public void craft(org.bukkit.event.inventory.PrepareItemCraftEvent e){
        for(ItemStack i:e.getInventory().getMatrix())if(!special(i).isEmpty()){e.getInventory().setResult(null);return;}
    }
}
