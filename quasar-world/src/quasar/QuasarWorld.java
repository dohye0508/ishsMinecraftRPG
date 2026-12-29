package quasar;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Level;

public final class QuasarWorld extends JavaPlugin implements Listener {
    private static final String NAME="quasar_universe";
    private World space;
    private SpaceGenerator generator;
    private Observatory observatory;
    private EarthLab lab;
    private GravityController gravity;
    private Tesseract tesseract;
    private NamespacedKey returnKey;
    private IshsMinecraftRpg rpg;
    private boolean ready,failed;
    private int outstanding,checked,chunks,mismatches;
    private Queue<SpaceGenerator.Section> pending;

    @Override public void onEnable(){
        rpg=JavaPlugin.getPlugin(IshsMinecraftRpg.class);
        returnKey=new NamespacedKey(this,"return_point");
        Bukkit.getPluginManager().registerEvents(this,this);
        Bukkit.getScheduler().runTask(this,()->{
            try { openWorld(); }
            catch(Exception ex){fail(ex);}
        });
    }
    private void fail(Throwable ex){
        if(failed)return;
        failed=true;
        getLogger().log(Level.SEVERE,"QUASAR initialization failed. Existing worlds will not be rewritten.",ex);
    }
    private void openWorld() throws Exception{
        World school=Bukkit.getWorlds().getFirst();
        Path main=school.getWorldPath().toAbsolutePath().normalize();
        // Since 26.2 extra worlds live under the primary save's dimensions/<namespace>/<key>.
        // Reserve a private key, leaving both minecraft:overworld and ishsrpg:baegunsan alone.
        boolean dimensions=main.endsWith(Path.of("dimensions","minecraft","overworld"));
        NamespacedKey key=new NamespacedKey(this,NAME);
        Path root=dimensions ? main.getParent().getParent().resolve(key.getNamespace())
                : Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize();
        Path folder=root.resolve(NAME);
        // Paper derives the legacy name from the key in a multi-dimension save.
        WorldCreator creator=dimensions ? WorldCreator.ofKey(key) : new WorldCreator(NAME);
        Path marker=folder.resolve("quasar-layout-v1.txt");
        if(Bukkit.getWorld(NAME)!=null || Bukkit.getWorld(creator.key())!=null ||
                Files.isSymbolicLink(root) || Files.isSymbolicLink(folder) ||
                (Files.exists(folder) && (!Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS) ||
                        !Files.readString(marker).strip().equals("QUASAR observatory / layout 1")))) {
            throw new IllegalStateException("Reserved world name already in use: "+NAME);
        }
        generator=new SpaceGenerator();
        if(!Files.exists(folder)){
            Files.createDirectories(folder);
            Files.writeString(marker,"QUASAR observatory / layout 1\n",StandardOpenOption.CREATE_NEW);
        }
        space=Objects.requireNonNull(creator.environment(World.Environment.NORMAL)
                .generateStructures(false).generator(generator).createWorld(),"World creation refused");
        if(space==school || !Files.isSameFile(space.getWorldPath(),folder))
            throw new IllegalStateException("Unexpected dimension path "+space.getWorldPath()+" (expected "+folder+")");
        getLogger().info("School "+school.getName()+" -> "+space.getKey()+" at "+folder);
        space.setGameRule(GameRules.ADVANCE_TIME,false);
        space.setGameRule(GameRules.ADVANCE_WEATHER,false);
        space.setGameRule(GameRules.SPAWN_MOBS,false);
        space.setGameRule(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER,0);
        space.setGameRule(GameRules.RANDOM_TICK_SPEED,0);
        space.setStorm(false);
        space.setThundering(false);
        space.setTime(18000);
        space.setSpawnLocation(SpaceGenerator.entry(space));
        observatory=new Observatory(space);
        tesseract=new Tesseract(space,this);
        gravity=new GravityController(space,this);
        Bukkit.getScheduler().runTaskTimer(this,observatory::tick,1L,2L);
        Bukkit.getScheduler().runTaskTimer(this,()->{
            if(!ready)return;
            tesseract.tick();
            for(Player p:space.getPlayers()){
                if(!authenticated(p)){gravity.forget(p);continue;}
                Location here=p.getLocation();
                if(lab!=null && lab.busy(p)){
                    p.setVelocity(new org.bukkit.util.Vector());p.setFallDistance(0);continue;
                }
                if(here.getZ()<=-5 && here.getZ()>-7 && Math.abs(here.getX()-.5)<1.5 &&
                        here.getY()>=99 && here.getY()<104) returnToSchool(p);
                else try{gravity.tick(p,here);}
                catch(RuntimeException ex){
                    getLogger().log(Level.SEVERE,"QUASAR movement interrupted",ex);
                    gravity.forget(p);
                    gravity.reset(p);
                }
            }
        },1L,1L);
        pending=generator.sections();
        getLogger().info("Checking "+pending.size()+" occupied chunks of "+NAME+" ...");
        pump();
    }
    // Bound outstanding requests and inspect only occupied positions in the finished Paper chunks.
    private void pump(){
        if(failed||!isEnabled())return;
        while(outstanding<6 && !pending.isEmpty()){
            var section=pending.remove();
            outstanding++;
            space.getChunkAtAsync(section.x(),section.z(),true).whenComplete((chunk,err)->{
                if(!isEnabled())return;
                Bukkit.getScheduler().runTask(this,()->{
                    if(failed)return;
                    if(err!=null){fail(err);return;}
                    try{
                        for(var v:section.voxels()){
                            Material actual=chunk.getBlock(v.x()&15,v.y(),v.z()&15).getType();
                            if(actual!=generator.expected(v)){
                                if(mismatches++<5)getLogger().warning("At "+v+" expected "+generator.expected(v)+" found "+actual);
                            }
                            checked++;
                        }
                        chunks++;
                        outstanding--;
                        pump();
                    }catch(Exception ex){fail(ex);}
                });
            });
        }
        if(outstanding==0 && pending.isEmpty() && !ready){
            if(mismatches!=0){fail(new IllegalStateException(mismatches+" unexpected blocks out of "+checked));return;}
            int models=observatory.verify(this);
            tesseract.install();
            if(Bukkit.getPluginCommand("퀘이사")!=getCommand("quasar") ||
                Bukkit.getPluginCommand("블랙홀")!=getCommand("quasar"))
                throw new IllegalStateException("Could not register Korean command aliases");
            ready=true;
            for(int i=0;i<4;i++)warmLattice(i);
            getLogger().info("QUASAR READY: "+NAME+", verified "+checked+" blocks across "+chunks+
                " chunks and "+models+" display parts. /quasar /퀘이사 /블랙홀");
            getLogger().info("Inertial drift active: drag="+GravityField.DRAG+", cruise="+GravityField.CRUISE+
                ", range="+GravityField.RANGE+", warning="+GravityField.WARNING+
                ", horizon="+GravityField.HORIZON+" blocks, capture="+GravityField.CAPTURE_TICKS+" ticks");
            if(Files.isRegularFile(getDataFolder().toPath().resolve("ishs-lab-20261225.enabled"))){
                EarthLab room=new EarthLab(this,Bukkit.getWorlds().getFirst(),space);
                try {
                    room.install();
                    lab=room;
                }catch(Exception error){
                    room.close();
                    getLogger().log(Level.SEVERE,"School lab preflight or installation failed",error);
                }
            }
        }
    }
    boolean inScene(Player p){return lab!=null && lab.busy(p);}
    private int warmed;
    private void warmLattice(int n){
        if(!isEnabled() || n>=576)return;
        int x=(TesseractScene.CX-TesseractScene.EXTENT)/16+n%24;
        int z=(TesseractScene.CENTER_Z-TesseractScene.EXTENT)/16+n/24;
        space.getChunkAtAsync(x,z,true).whenComplete((c,error)->{
            if(!isEnabled())return;
            Bukkit.getScheduler().runTask(this,()->{
                if(error!=null){getLogger().log(Level.WARNING,"Lattice warmup interrupted",error);return;}
                if(++warmed==576)getLogger().info("LATTICE READY | 576 chunks | 384 x 384 x 384");
                warmLattice(n+4);
            });
        });
    }
    IshsMinecraftRpg schoolRpg(){return rpg;}
    boolean authenticated(Player player){
        return rpg.isEnabled() && rpg.getAuthManager()!=null && rpg.getAuthManager().isAuthenticated(player);
    }
    Object visit(Player player){
        if(!authenticated(player))return null;
        var visit=rpg.getAuthManager().getAuthData(player);
        // Upstream's editor mode has player data but no school profile.
        return visit!=null?visit:kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager.getInstance().getPlayerData(player);
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(!(sender instanceof Player p)){
            sender.sendMessage("QUASAR "+(ready?"READY":failed?"FAILED":"LOADING")+" | "+checked+" blocks | "+chunks+" chunks | "+(lab==null?"lab off":lab.status())+" | tesseract "+ready);
            return true;
        }
        if(!authenticated(p)){p.sendMessage("먼저 /인증 을 완료해 주세요.");return true;}
        String arg=args.length==0?"":args[0].toLowerCase(Locale.ROOT);
        if(arg.equals("back")||arg.equals("복귀")||arg.equals("나가기")){
            if(space!=null && p.getWorld()==space)returnToSchool(p);
            else p.sendMessage("QUASAR 관측대에서 사용할 수 있어요.");
            return true;
        }
        if(!ready){p.sendMessage(failed?"관측대를 열 수 없어요. 서버 로그를 확인해 주세요.":"관측대를 준비하고 있어요. 잠시 후 다시 시도해 주세요.");return true;}
        if(arg.equals("취소") && lab!=null){lab.cancelQuest(p);return true;}
        if(lab!=null && arg.equals("의뢰")){lab.info(p);return true;}
        if(lab!=null && arg.equals("거점")){lab.cores(p);return true;}
        if(arg.equals("체험")){
            if(lab==null){p.sendMessage("지구과학실험실이 준비되지 않았어요.");return true;}
            if(!grounded(p,true) && lab.canDemo(p) && home(p))lab.demo(p);
            return true;
        }
        if(command.getName().equals("observatory") || arg.equals("실험실") || arg.equals("관측실") || arg.equals("room")){
            if(lab==null){p.sendMessage("본관 2층 지구과학실험실 Ⅰ이 연결되지 않았어요.");return true;}
            if(!grounded(p,true) && home(p))lab.guide(p);
            return true;
        }
        if(arg.equals("지평선") || arg.equals("horizon")){
            if(grounded(p,true))return true;
            warp(p,new Location(space,.5,109.6,53.75,0,0),true,p.getLocation(),true);
            return true;
        }
        boolean near=arg.equals("near")||arg.equals("근접");
        if(!arg.isEmpty()&&!near){p.sendMessage("/퀘이사 실험실 · 의뢰 · 체험 · 거점 · 근접 · 지평선 · 복귀 · 취소");return true;}
        if(!grounded(p,true))enterSpace(p,near,p.getLocation(),false);
        return true;
    }
    /** 축제의 이동 규칙을 따른다. 경기 중에는 명령어로 이동하지 못하고, 전투 직후에는 누구도 이동하지 못한다. */
    private boolean grounded(Player p,boolean command){
        if(p.getWorld()==space)return false;
        if(command && rpg.festival().playing(p)){
            p.sendMessage("경기 중에는 명령어로 이동할 수 없어요. 본관 2층 지구과학실험실 Ⅰ까지 걸어가면 이용할 수 있어요.");
            return true;
        }
        if(rpg.festival().travelLocked(p)){
            p.sendMessage("전투가 끝나고 탈것에서 내린 뒤 이동하세요.");
            return true;
        }
        return false;
    }
    boolean home(Player p){
        if(lab==null || !authenticated(p) || !p.teleport(lab.arrival()) ||
            p.getWorld()!=lab.arrival().getWorld())return false;
        p.setVelocity(new org.bukkit.util.Vector());p.setFallDistance(0);
        p.getPersistentDataContainer().remove(returnKey);return true;
    }
    boolean enterSpace(Player p,boolean near,Location from,boolean cinematic){
        if(!ready || !authenticated(p) || grounded(p,false))return false;
        Location to=near?new Location(space,.5,102,28.5,0,-5):SpaceGenerator.entry(space);
        return warp(p,to,near,from,cinematic);
    }
    private boolean warp(Player p,Location to,boolean near,Location from,boolean cinematic){
        if(p.teleport(to) && p.getWorld()==space){
            if(from.getWorld()!=space){
                String origin=from.getWorld().getUID()+" "+from.getX()+" "+from.getY()+" "+from.getZ()+" "+from.getYaw()+" "+from.getPitch();
                p.getPersistentDataContainer().set(returnKey,PersistentDataType.STRING,origin);
            }
            gravity.arrive(p,near);
            if(cinematic)return true;
            p.sendMessage("§bQUASAR §8│ §f/퀘이사 §7관측대  §f/퀘이사 근접 §7유리 길 끝  §f/퀘이사 복귀 §7이전 위치");
            p.sendMessage("§b우주 부유 §8│ §f관측대 밖에서는 가만히 있어도 블랙홀로 끌려갑니다. §7Space 상승 · 웅크리기 하강");
            return true;
        }
        p.sendMessage("관측대로 이동할 수 없어요.");
        return false;
    }
    private void returnToSchool(Player p){
        String origin=p.getPersistentDataContainer().get(returnKey,PersistentDataType.STRING);
        Location to=Bukkit.getWorlds().getFirst().getSpawnLocation();
        if(origin!=null){
            try {
                String[] f=origin.split(" ");
                World w=Bukkit.getWorld(UUID.fromString(f[0]));
                if(w!=null && w!=space && f.length==6)to=new Location(w,Double.parseDouble(f[1]),Double.parseDouble(f[2]),
                    Double.parseDouble(f[3]),Float.parseFloat(f[4]),Float.parseFloat(f[5]));
            }catch(IllegalArgumentException ignored){/* The saved world is unavailable. Use the server spawn. */}
        }
        if(lab!=null && to.getWorld()==lab.arrival().getWorld()
                && LabLayout.oldArrival(to.getX(),to.getY(),to.getZ()))to=lab.arrival();
        if(p.teleport(to)){
            p.getPersistentDataContainer().remove(returnKey);
            p.setVelocity(new org.bukkit.util.Vector());
            p.setFallDistance(0);
        }
    }
    @EventHandler public void leaveWorld(PlayerChangedWorldEvent e){
        if(e.getPlayer().getWorld()==space)e.getPlayer().sendActionBar(net.kyori.adventure.text.Component.empty());
        if(gravity!=null && e.getFrom()==space)gravity.forget(e.getPlayer());
    }
    @EventHandler(priority=EventPriority.LOWEST) public void quit(PlayerQuitEvent e){
        if(gravity!=null)gravity.forget(e.getPlayer());
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void toggleFlight(PlayerToggleFlightEvent e){
        if(gravity!=null && gravity.controls(e.getPlayer()) && !e.isFlying())e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void changeMode(PlayerGameModeChangeEvent e){
        if(gravity!=null && gravity.controls(e.getPlayer()))gravity.forget(e.getPlayer());
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void beforeLogout(PlayerCommandPreprocessEvent e){
        if(gravity==null || !gravity.controls(e.getPlayer()))return;
        String command=e.getMessage().split(" ",2)[0].toLowerCase(Locale.ROOT);
        if(command.equals("/로그아웃") || command.equals("/logout") ||
                command.equals("/ishsminecraftrpg:로그아웃") || command.equals("/ishsminecraftrpg:logout"))
            gravity.forget(e.getPlayer());
    }
    @EventHandler public void breakBlock(BlockBreakEvent e){if(e.getBlock().getWorld()==space)e.setCancelled(true);}
    @EventHandler public void placeBlock(BlockPlaceEvent e){if(e.getBlock().getWorld()==space)e.setCancelled(true);}
    @EventHandler public void interact(PlayerInteractEvent e){if(e.getPlayer().getWorld()==space)e.setCancelled(true);}
    @EventHandler public void damage(EntityDamageEvent e){if(e.getEntity().getWorld()==space)e.setCancelled(true);}
    @EventHandler public void hunger(FoodLevelChangeEvent e){if(e.getEntity().getWorld()==space)e.setCancelled(true);}
    @EventHandler public void explosions(EntityExplodeEvent e){if(e.getLocation().getWorld()==space)e.setCancelled(true);}
    @EventHandler public void ignite(BlockIgniteEvent e){if(e.getBlock().getWorld()==space)e.setCancelled(true);}
    @Override public void onDisable(){
        if(lab!=null)lab.close();
        if(gravity!=null)gravity.clear();
        if(tesseract!=null)tesseract.close();
        if(observatory!=null)observatory.clear();
    }
}
