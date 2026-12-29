package quasar;

import java.io.File;
import java.util.*;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.potion.PotionEffectType;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;

/** The RPG owns creation and persistence. Only bind its tagged Citizens, never names or player UUIDs. */
final class SchoolNpcs implements Listener {
    private static final String KEY="ishsrpg-key", HEAD="baek_jihun", DEPUTY="jeong_doyun";
    private final QuasarWorld plugin;
    private final EarthLab lab;
    private final Map<String,Location> expected=new LinkedHashMap<>();
    private final Set<Chunk> tickets=new HashSet<>();

    SchoolNpcs(QuasarWorld plugin,EarthLab lab){this.plugin=plugin;this.lab=lab;}
    void install(World school){
        var cfg=YamlConfiguration.loadConfiguration(new File(plugin.schoolRpg().getDataFolder(),"npcs.yml"));
        var roster=Objects.requireNonNull(cfg.getConfigurationSection("npcs"),"Missing school NPCs");
        for(String id:List.of(HEAD,DEPUTY)){
            var npc=Objects.requireNonNull(roster.getConfigurationSection(id),"Missing QUASAR NPC "+id);
            String name=npc.getString("world","");
            World world=name.isBlank()?school:Bukkit.getWorld(name);
            if(world==null)throw new IllegalStateException("No NPC world "+name+" for "+id);
            Location pos=new Location(world,npc.getDouble("location.x")+cfg.getDouble("offset.x"),
                npc.getDouble("location.y")+cfg.getDouble("offset.y"),npc.getDouble("location.z")+cfg.getDouble("offset.z"));
            if(!lab.contains(pos))throw new IllegalStateException("Check Lab I NPC "+id);
            expected.put(id,pos);
            var c=pos.getChunk();
            if(c.addPluginChunkTicket(plugin))tickets.add(c);
        }
        Bukkit.getPluginManager().registerEvents(this,plugin);
        // 실험실이 준비된 동안에만 두 NPC를 넘겨받는다. 준비에 실패하거나 꺼지면 원래 대화와 거래로 돌아간다.
        plugin.schoolRpg().festival().quests.handOver(expected.keySet());
        Bukkit.getScheduler().runTaskLater(plugin,()->{
            if(HandlerList.getRegisteredListeners(plugin).stream().noneMatch(handler->handler.getListener()==this))return;
            plugin.getLogger().info("SCHOOL NPC AUDIT | "+audit());
        },100);
    }
    private static String key(NPC npc){
        Object value=npc.data().get(KEY);
        return value instanceof String id?id:"";
    }
    String audit(){
        Set<String> missing=new LinkedHashSet<>(expected.keySet());
        Set<String> seen=new HashSet<>();
        int dup=0;
        StringBuilder labInfo=new StringBuilder();
        for(NPC npc:CitizensAPI.getNPCRegistry()){
            String id=key(npc);
            Location spot=expected.get(id);
            if(spot==null)continue;
            if(!seen.add(id))dup++;
            Entity e=npc.getEntity();
            if(!npc.isSpawned() || e==null || !e.isValid() || e.getWorld()!=spot.getWorld() ||
                    !e.isVisibleByDefault() || e.getLocation().distanceSquared(spot)>.36 ||
                    (e instanceof LivingEntity l && (l.isInvisible()||l.hasPotionEffect(PotionEffectType.INVISIBILITY))))continue;
            missing.remove(id);
            if(id.equals(HEAD)||id.equals(DEPUTY)){
                Location l=e.getLocation();
                labInfo.append(String.format(Locale.ROOT," | %s#%d %.1f %.1f %.1f",id,npc.getId(),l.getX(),l.getY(),l.getZ()));
            }
        }
        return "Citizens "+(expected.size()-missing.size())+"/"+expected.size()+" present | duplicates "+dup+labInfo+
                (missing.isEmpty()?"":" | missing "+missing);
    }
    @EventHandler(priority=EventPriority.LOWEST)
    public void click(NPCRightClickEvent e){
        String id=key(e.getNPC());
        if(!expected.containsKey(id))return;
        e.setCancelled(true);
        Player p=e.getClicker();
        if(plugin.authenticated(p) && !p.isDead() && lab.contains(p.getLocation()))lab.talk(p,id.equals(HEAD));
    }
    void close(){
        HandlerList.unregisterAll(this);
        var game=plugin.schoolRpg().festival();
        if(game!=null)game.quests.handOver(Set.of());
        for(var c:tickets)c.removePluginChunkTicket(plugin);
        tickets.clear();
    }
}
