package quasar;

import java.util.*;
import java.util.logging.Level;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.Vector;
import static org.bukkit.persistence.PersistentDataType.*;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static quasar.QuasarTrade.*;
import static quasar.RainPlan.*;
import static quasar.TesseractScene.*;

final class RainStory implements Listener {
    private final QuasarWorld plugin;
    private final EarthLab room;
    private final World space,school;
    private final RainGallery gallery;
    private final QuasarTrade trade;
    private final QuasarSiege siege;
    private final RainRewards rewards;
    private final NamespacedKey talked,earned,pending,progress,finished,team,round,issued;
    private final Map<UUID,View> sessions=new HashMap<>();
    private int clock;
    private enum Phase { NORMAL, ROOM, REVEAL, END }
    private static final class View {
        final Object visit;
        int next, start;
        boolean hidden,checkedLocation,notified;
        final RainAudio audio=new RainAudio();
        Mannequin echo;
        Phase phase=Phase.NORMAL;
        RainShow show;
        BossBar bar;
        View(Object visit){this.visit=visit;}
    }
    RainStory(QuasarWorld plugin,EarthLab room,World school,World space){
        this.plugin=plugin;this.room=room;this.school=school;this.space=space;
        rewards=new RainRewards(plugin);
        gallery=new RainGallery(plugin,space);siege=new QuasarSiege(plugin,school);trade=new QuasarTrade(plugin,siege);
        talked=key("talked");earned=key("trades");pending=key("lens_due");progress=key("rain");finished=key("ending");
        team=key("team");round=key("round");issued=key("assigned");
    }
    private NamespacedKey key(String suffix){return new NamespacedKey(plugin,"fall_"+suffix);}
    void install(){
        if(!special(trade.prize(true)).equals(BUCKET) || !special(trade.prize(false)).equals(LENS))throw new IllegalStateException("RPG item mismatch");
        gallery.install();
        Bukkit.getPluginManager().registerEvents(rewards,plugin);
        Bukkit.getPluginManager().registerEvents(this,plugin);Bukkit.getPluginManager().registerEvents(siege,plugin);
        plugin.getLogger().info("FALL READY | 2 RPG items | "+siege.mode()+" | team "+mask()+" | personal ending");
    }
    private int value(Player p,NamespacedKey k){return p.getPersistentDataContainer().getOrDefault(k,INTEGER,0);}
    private void set(Player p,NamespacedKey k,int n){p.getPersistentDataContainer().set(k,INTEGER,n);}
    private int mask(){
        int id=siege.round();
        var data=school.getPersistentDataContainer();
        return id>=0 && data.getOrDefault(round,INTEGER,-1)==id?data.getOrDefault(team,INTEGER,0):0;
    }
    private View view(Player p){
        Object visit=plugin.visit(p);
        View v=sessions.get(p.getUniqueId());
        if(v!=null && v.visit!=visit){detach(p);v=null;}
        if(visit==null)return null;
        if(v==null){v=new View(visit);sessions.put(p.getUniqueId(),v);}
        return v;
    }
    private void stop(Player p,View v){
        if(v.show!=null)v.show.close();
        v.show=null;v.phase=Phase.NORMAL;
        if(v.bar!=null)p.hideBossBar(v.bar);
        v.bar=null;
    }
    private void detach(Player p){
        View v=sessions.remove(p.getUniqueId());
        if(v==null)return;
        stop(p,v);
        v.audio.stop(p);
        if(v.echo!=null)v.echo.remove();
        if(v.hidden)gallery.reflect(p,false);
        room.dry(p,false);
    }
    private void start(Player p,View v,Phase phase){
        if(phase==Phase.END)v.audio.stop(p);
        stop(p,v);v.start=clock;v.phase=phase;v.show=new RainShow(plugin,p);
        scene(p,v);
    }
    boolean busy(Player p){
        View v=sessions.get(p.getUniqueId());return v!=null && v.phase!=Phase.NORMAL;
    }
    boolean ongoing(Player p){return value(p,progress)>0;}
    boolean owed(Player p){return value(p,pending)>0;}
    boolean drained(Player p){return (mask()&1)!=0 && member(p);}
    private boolean accept(View v){
        if(v==null || v.phase!=Phase.NORMAL || clock<v.next)return false;
        v.next=clock+12;return true;
    }
    private void reward(Player p,int bit){
        set(p,earned,value(p,earned)|bit);
        int before=mask();
        int id=siege.round();
        if(id>=0){
            school.getPersistentDataContainer().set(team,INTEGER,before|bit);
            school.getPersistentDataContainer().set(round,INTEGER,id);
        }
        p.playSound(p.getLocation(),Sound.ENTITY_PLAYER_LEVELUP,.42f,1.48f);
        p.sendMessage("§b[QUASAR] "+(bit==1?"첨벙첨벙...  ◆ 빗물 양동이":"쓱싹쓱싹...  ◆ 렌즈")+" 획득");
        if(before!=3 && mask()==3)for(Player q:Bukkit.getOnlinePlayers())
            if(plugin.authenticated(q) && member(q))q.sendMessage("§d[???] 2층 지구과학실험실 Ⅰ의 망원경에 검은 점이 남아 있다.  §7·  우클릭으로 관측");
    }
    void info(Player p){
        // 경기 중에는 명령어로 이동할 수 없으므로 누르는 글자 대신 장소만 알려 준다
        if(plugin.schoolRpg().festival().playing(p))p.sendMessage(Component.text("➜  본관 2층 지구과학실험실 Ⅰ로 걸어가세요",AQUA));
        else p.sendMessage(Component.text("➜  2층 지구과학실험실 Ⅰ로 이동  [클릭]",AQUA)
            .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/퀘이사 실험실")));
        if(!member(p) || siege.round()<0){
            if(plugin.schoolRpg().festival().playing(p))p.sendMessage(Component.text("✦  렌즈 닦기 체험  ·  실험실의 정도윤 우클릭",YELLOW));
            else p.sendMessage(Component.text("✦  렌즈 닦기 체험 시작  [클릭]  ·  경기용 아이템 제외",YELLOW)
                .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/퀘이사 체험")));
            if(!member(p))return;
        }
        int bits=value(p,earned);
        p.sendMessage("§b[QUASAR] 본관 2층 지구과학실험실 Ⅰ  §7·  두 의뢰는 순서 무관, 반복 거래 가능");
        p.sendMessage(( (bits&1)!=0?"§a✓ ":"§f□ ")+"첨벙첨벙...  백지훈 · 물 양동이 1 → 빗물 양동이");
        p.sendMessage(( (bits&2)!=0?"§a✓ ":"§f□ ")+"쓱싹쓱싹...  정도윤 · 유리 3 + 물병 1 + 종이 1 → 렌즈");
        p.sendMessage("§d팀 관측 기록 "+Integer.bitCount(mask())+"/2   §7"+hint(p));
    }
    void cores(Player p){siege.details(p);}
    String hint(Player p){
        if(owed(p))return "망원경을 우클릭해 렌즈를 닦으세요.";
        if(value(p,progress)>0)return "망원경 우클릭  ·  진행 중인 관측 이어가기";
        if(value(p,finished)>0)return "망원경으로 다시 관측하거나 푸른 관측구를 우클릭하세요.";
        if(!member(p)||siege.round()<0)return "정도윤 우클릭  ·  렌즈 닦기 체험 시작";
        return mask()==3?"검은 점이 남은 망원경을 우클릭하세요.":"백지훈과 정도윤에게 말을 걸어 보세요.  ·  /퀘이사 의뢰";
    }
    void talk(Player p,boolean head){
        View v=view(p);
        if(!accept(v)||p.getWorld()!=school)return;
        if(!member(p) || siege.round()<0){
            if(!head && value(p,progress)==0 && !owed(p))room.demo(p);
            else p.sendMessage(hint(p));
            return;
        }
        int bit=head?1:2;
        if((value(p,talked)&bit)==0){
            set(p,talked,value(p,talked)|bit);
            p.sendMessage(head?"§b백지훈 〉 천장에서 비가 오네. 지구과학 실험은 맞는데… 물 양동이 하나만 가져와 봐.":
                "§e정도윤 〉 너 천체관측 좋아하냐? 잘됐다. 렌즈 좀 닦아.");
            p.sendMessage(head?"첨벙첨벙...  ·  물 양동이 1개를 가져와 다시 우클릭":"쓱싹쓱싹...  ·  유리 3개, 물병 1개, 종이 1개를 가져와 다시 우클릭");
            return;
        }
        if(value(p,finished)==1){
            p.sendMessage(head?"§b백지훈 〉 거기다 놓으니까 되네.":"§e정도윤 〉 다 닦았어? 그럼 옆에 것도 좀.");
            set(p,finished,2);return;
        }
        if(!head && owed(p)){trade.equip(p,DRY);p.sendMessage(hint(p));return;}
        boolean firstLens=!head && (value(p,earned)&2)==0;
        if(firstLens && value(p,progress)>0){p.sendMessage("진행 중인 관측을 마치거나 /퀘이사 취소 후 거래하세요.");return;}
        if(!trade.exchange(p,head,true,firstLens?DRY:-1,!firstLens))return;
        if(firstLens){
            set(p,pending,1);
            p.sendMessage("§e정도윤 〉 올해는 대비를 철저하게 했어. 두 겹이야.");
            p.sendActionBar(Component.text("휴지 ×1  ·  책상 위 망원경 우클릭",AQUA));
        }else{
            if(head && (value(p,earned)&1)==0){
                p.sendMessage("§b백지훈 〉 …야. 물까지 받아 오라는 소리는 아니었는데.");
                p.playSound(p.getLocation(),Sound.ITEM_BUCKET_FILL,.9f,.72f);
            }
            reward(p,bit);
        }
    }
    void telescope(Player p,boolean gate){
        View v=view(p);
        if(!accept(v)||p.getWorld()!=school)return;
        if(owed(p)){
            if(gate || !member(p) || siege.round()<0){p.sendActionBar(Component.text("QUASAR 부원으로 망원경을 우클릭하세요.",YELLOW));return;}
            if(!trade.exchange(p,false,false,WET,true))return;
            set(p,pending,0);
            LensShow.wipe(p,3);reward(p,2);
            p.sendMessage("§7렌즈 한가운데 검은 점 하나가 남았다.");return;
        }
        int stage=value(p,progress);
        if(stage>0 || (gate && value(p,finished)>0)){
            if(stage>0 && !trade.equip(p,stage))return;
            plugin.enterSpace(p,false,room.arrival(),false);return;
        }
        if(gate || (value(p,finished)==0 && (!member(p)||mask()!=3))){
            p.sendActionBar(Component.text(hint(p),YELLOW));return;
        }
        if(!trade.equip(p,WET))return;
        start(p,v,Phase.ROOM);
    }
    void demoArrival(Player p){
        set(p,progress,WET);trade.equip(p,WET);
        View v=view(p);
        if(v!=null)start(p,v,Phase.REVEAL);
    }
    void cancel(Player p){
        detach(p);set(p,progress,0);
        trade.exchange(p,false,false,owed(p)?DRY:0,false);
        p.sendMessage(owed(p)?"이미 낸 재료는 유지돼요. 망원경을 닦으면 렌즈를 받을 수 있어요.":"관측을 중단했어요. 획득한 보상과 팀 기록은 그대로예요.");
    }
    private void scene(Player p,View v){
        int t=clock-v.start;
        if(v.phase==Phase.ROOM){
            if(!room.contains(p.getLocation())){stop(p,v);return;}
            if(t<148){v.show.room(t);return;}
            stop(p,v);
            if(plugin.enterSpace(p,false,room.arrival(),true) && plugin.visit(p)==v.visit){
                set(p,progress,WET);
                View after=view(p);
                start(p,after,Phase.REVEAL);
            }
        }else if(v.phase==Phase.REVEAL){
            if(p.getWorld()!=space || t>=152){
                stop(p,v);
                if(p.getWorld()==space)p.sendMessage("§7젖은 휴지를 들고 푸른 궤적을 따라가세요.  ·  /퀘이사 복귀");
                return;
            }
            v.show.opening(t);
        }else if(v.phase==Phase.END){
            if(p.getWorld()!=space || !region(p.getLocation().getX(),p.getLocation().getZ())){stop(p,v);return;}
            if(t<160){v.show.ending(t);return;}
            stop(p,v);
            if(!plugin.home(p) || plugin.visit(p)!=v.visit)return;
            set(p,finished,1);set(p,progress,0);trade.exchange(p,false,false,0,false);
            room.dry(p,true);
            rewards.ensure(p,true);
            p.sendMessage("§b백지훈 〉 어? 거기다 놓으니까 되네.");
            p.sendMessage("§a[관측 완료] 침수 피해 복구 완료  ·  지구과학실험실의 비가 그쳤습니다.");
            p.playSound(p.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,.65f,1.35f);
        }
    }
    private void bar(Player p,View v,String text,float percent){
        if(v.bar==null){
            v.bar=BossBar.bossBar(Component.text(text),percent,BossBar.Color.PURPLE,BossBar.Overlay.PROGRESS);
            p.showBossBar(v.bar);
        }else v.bar.name(Component.text(text)).progress(percent);
        v.bar.color(p.getWorld()==school?BossBar.Color.BLUE:percent>.5f?BossBar.Color.YELLOW:BossBar.Color.PURPLE);
    }
    private void collect(Player p){
        if(p.getWorld()!=space || value(p,progress)!=WET || p.getEyeLocation().distanceSquared(gallery.dropPoint())>36)return;
        View v=view(p);if(!accept(v))return;
        if(trade.kind(p.getInventory().getItemInMainHand())!=WET){trade.equip(p,WET);p.sendMessage("젖은 휴지를 들고 빗방울을 한 번 더 우클릭하세요.");return;}
        if(!trade.exchange(p,false,false,DROP,false))return;
        set(p,progress,DROP);
        p.playSound(p.getLocation(),Sound.BLOCK_POINTED_DRIPSTONE_DRIP_WATER_INTO_CAULDRON,1,.54f);
        p.spawnParticle(Particle.REVERSE_PORTAL,gallery.dropPoint(),125,.95,1,.95,.08);
        p.sendMessage("§d[???] 작년 여름부터 떨어지던 빗방울이 휴지에 스며들었다.");
    }
    private void finish(Player p){
        if(p.getWorld()!=space||p.getEyeLocation().distanceSquared(gallery.destination())>36)return;
        View v=view(p);if(!accept(v))return;
        if(value(p,progress)!=DROP){p.sendMessage("블랙홀 뒤편의 마지막 빗방울이 필요해요. /퀘이사 로 돌아가세요.");return;}
        if(!trade.equip(p,DROP))return;
        start(p,v,Phase.END);
    }
    private void clearGuide(Player p,View v){
        if(v.bar!=null){p.hideBossBar(v.bar);v.bar=null;}
    }
    private void guide(Player p,View v,String name,Location target,float progress,boolean gold){
        var here=p.getEyeLocation();
        double dx=target.getX()-here.getX(),dz=target.getZ()-here.getZ(),dy=target.getY()-here.getY();
        double angle=Math.toDegrees(Math.atan2(-dx,dz))-here.getYaw();
        String arrow=new String[]{"↑","↗","→","↘","↓","↙","←","↖"}[Math.floorMod((int)Math.round(angle/45),8)];
        double distance=target.distance(here);
        String up=Math.abs(dy)>Math.max(2,Math.hypot(dx,dz)*.39)?dy>0?" 위":" 아래":"";
        bar(p,v,name+(distance<1.2?"":"   "+arrow+up+" "+(int)Math.ceil(distance)+"m"),progress);
        gallery.trail(p,target,gold);
        if(distance<18){
            double lift=.24+.075*Math.sin(clock*.16);
            Vector side=new Vector(.11,0,0).rotateAroundY(-Math.toRadians(here.getYaw()));
            var dust=new Particle.DustOptions(gold?Color.fromRGB(255,196,46):Color.AQUA,.82f);
            for(int k=-2;k<=2;k++){
                var point=target.clone().add(0,lift+.105*Math.abs(k),0).add(side.clone().multiply(k));
                p.spawnParticle(Particle.DUST,point,1,0,0,0,0,dust);
            }
        }
    }
    private void labGuide(Player p,View v,int stage,boolean dry){
        if(clock%6!=0)return;
        int bits=mask();
        if(owed(p)||stage>0||dry||(member(p) && bits==3)){
            String line=owed(p)?"렌즈 닦기  ·  망원경 우클릭":stage>0?"관측 이어가기  ·  망원경 우클릭":
                dry?"다시 관측  ·  망원경 우클릭":"???  ·  검은 점을 우클릭";
            guide(p,v,line,new Location(school,LabLayout.SCOPE_X,LabLayout.LENS_Y,LabLayout.LENS_Z),.25f,true);
            return;
        }
        boolean demo=!member(p)||siege.round()<0;
        boolean head=!demo && (bits&1)==0 && ((bits&2)!=0 ||
            p.getInventory().contains(Material.WATER_BUCKET) || (value(p,talked)&3)==1);
        String who=head?"백지훈":"정도윤";
        String task=demo?"렌즈 닦기 체험":(value(p,talked)&(head?1:2))==0?"의뢰 받기":head?"물 양동이 1":"유리 3 · 물병 1 · 종이 1";
        Location npc=new Location(school,head?286.5:281.5,-27.03,head?110.5:107.5);
        guide(p,v,who+" 우클릭  ·  "+task,npc,bits==0?.04f:.15f,false);
    }
    private void update(Player p,View v){
        if(v.phase!=Phase.NORMAL){scene(p,v);return;}
        if(!v.checkedLocation){
            v.checkedLocation=true;
            var saved=p.getLocation();
            if(p.getWorld()==school && LabLayout.oldArrival(saved.getX(),saved.getY(),saved.getZ())){
                plugin.home(p);return;
            }
            if(p.getWorld()==space && region(saved.getX(),saved.getZ()) &&
                    (!saved.getBlock().isPassable() || !p.getEyeLocation().getBlock().isPassable())){
                p.teleport(Tesseract.entry(space));return;
            }
        }
        if(clock%60==0 && value(p,finished)>0){
            rewards.ensure(p,!v.notified);
            v.notified=true;
        }
        if(clock%40==0 && member(p) && siege.round()>=0 && value(p,issued)!=siege.round()+1){
            set(p,issued,siege.round()+1);info(p);
        }
        var l=p.getLocation();
        int stage=value(p,progress);
        if(p.getWorld()==school){
            if(!room.contains(l) || room.demoActive(p)){
                // Show the way in from the second-floor corridor, without drawing over a lens cutscene.
                if(!room.demoActive(p) && l.getY()>=-29.5 && l.getY()< -26 &&
                        l.getX()>=271 && l.getX()<=294 && l.getZ()>=113 && l.getZ()<119){
                    if(clock%6==0)guide(p,v,"QUASAR  ·  지구과학실험실 Ⅰ",new Location(school,287.5,-27.8,113.5),.02f,false);
                }else clearGuide(p,v);
                return;
            }
            boolean dry=value(p,finished)>0;
            if(clock%20==0)room.dry(p,dry);
            if(!dry && clock%4==0){
                if((mask()&1)==0){
                    if(clock%12==0)p.spawnParticle(Particle.FALLING_WATER,LabLayout.DRIP_X,-26.18,LabLayout.DRIP_Z,1,0,0,0,0);
                }else p.spawnParticle(Particle.DUST,LabLayout.DRIP_X,-27.8,LabLayout.DRIP_Z,1,0,0,0,0,
                    new Particle.DustOptions(Color.AQUA,.94f));
                if((mask()&2)!=0){
                    p.spawnParticle(Particle.DUST,LabLayout.SCOPE_X,LabLayout.LENS_Y,LabLayout.LENS_Z+.03,2,0,0,0,0,
                        new Particle.DustOptions(Color.BLACK,1.4f));
                    double a=clock*.09;
                    p.spawnParticle(Particle.DUST,LabLayout.SCOPE_X+.14*Math.cos(a),LabLayout.LENS_Y+.14*Math.sin(a),LabLayout.LENS_Z+.04,1,0,0,0,0,
                        new Particle.DustOptions(Color.ORANGE,.6f));
                }
            }
            labGuide(p,v,stage,dry);
            return;
        }
        if(p.getWorld()!=space)return;
        boolean inside=region(l.getX(),l.getZ());
        v.audio.update(p,clock,inside);
        if(!inside && v.echo!=null){v.echo.remove();v.echo=null;}
        if(stage==WET && v.hidden){gallery.reflect(p,false);v.hidden=false;}
        if(stage==DROP && !v.hidden){gallery.reflect(p,true);v.hidden=true;}
        if(clock%4!=0)return;
        if(inside){
            if(v.echo==null || !v.echo.isValid())v.echo=gallery.memory(p);
            if(clock%36==0){
                v.echo.swingMainHand();
                p.spawnParticle(Particle.SPLASH,CX+3.4,DECK+2.4,CENTER_Z+FINAL_Z+1.8,6,.11,.08,.08,.02);
            }
            gallery.rain(p,clock);
            if(stage==DROP){
                boolean near=p.getEyeLocation().distanceSquared(gallery.destination())<20 &&
                    l.getZ()>CENTER_Z+FINAL_Z-3 && l.getY()>=DECK-.4 && l.getY()<DECK+2.5;
                guide(p,v,near?"첨벙첨벙...  ·  노란 양동이 우클릭":"???  ·  2층 실험실의 금빛 입구",
                    near?gallery.destination():gallery.approach(l),.84f,true);
            }else if(stage==WET)guide(p,v,"푸른 문으로 복귀  ·  먼저 빗방울을 찾으세요",
                new Location(space,CX+.5,DECK+1.1,CENTER_Z+GATE+.5),.36f,false);
            else clearGuide(p,v);
            return;
        }
        if(stage==0){clearGuide(p,v);return;}
        if(GravityField.distance(l.getX(),l.getY(),l.getZ())<GravityField.HORIZON+1.6){clearGuide(p,v);return;}
        if(clock%100==0 && trade.kind(p.getInventory().getItemInMainHand())!=stage){
            boolean found=false;
            for(var item:p.getInventory().getStorageContents())if(trade.kind(item)==stage){found=true;break;}
            if(!found)trade.equip(p,stage);

        }
        if(l.distanceSquared(gallery.dropPoint())<3800 && stage==WET){
            double a=clock*.065;
            for(int i=0;i<16;i++){
                double h=a+i*Math.PI/8;
                p.spawnParticle(Particle.END_ROD,DROP_X+1.93*Math.cos(h),DROP_Y+.77*Math.sin(2*h),DROP_Z+1.93*Math.sin(h),1,0,0,0,0);
            }
        }
        if(stage==WET){
            double distance=l.distance(gallery.dropPoint());
            if(distance<30 && clock%32==0)p.playSound(p.getLocation(),Sound.BLOCK_POINTED_DRIPSTONE_DRIP_WATER_INTO_CAULDRON,.81f,.71f);
            double[] w=waypoint(l.getX(),l.getY(),l.getZ());
            Location target=new Location(space,w[0],w[1],w[2]);
            boolean onDeck=GravityField.onDeck(l.getX(),l.getY(),l.getZ(),false);
            if(onDeck)target=new Location(space,.5,101.3,5.5);
            String name=onDeck?"유리 길로 이동":distance<=6?"젖은 휴지  ·  빗방울 우클릭":l.getZ()<29?"Space로 상승  ·  푸른 길을 따라가세요":
                target.getZ()==DROP_Z?"???  ·  마지막 빗방울":"???  ·  원반 위로 돌아가세요";
            guide(p,v,name,target,.36f,false);
        }else{
            guide(p,v,"???  ·  검은 구체로 진입",new Location(space,.5,110.5,90.5),.64f,true);
        }
    }
    void tick(){
        clock+=2;
        rewards.tick();
        if(clock%4==0 && !space.getPlayers().isEmpty())gallery.updateRocks(clock);
        for(Player p:Bukkit.getOnlinePlayers()){
            if(p.isDead()){detach(p);continue;}
            View v=view(p);if(v==null)continue;
            try{update(p,v);}catch(RuntimeException ex){
                detach(p);plugin.getLogger().log(Level.SEVERE,"Observation interrupted",ex);
            }
        }
    }
    @EventHandler public void entity(PlayerInteractEntityEvent e){
        if(!gallery.isDrop(e.getRightClicked()) && trade.kind(e.getPlayer().getInventory().getItem(e.getHand()))==0)return;
        e.setCancelled(true);
        if(e.getHand()==EquipmentSlot.HAND && gallery.isDrop(e.getRightClicked()) && plugin.authenticated(e.getPlayer()))collect(e.getPlayer());
    }
    @EventHandler public void at(PlayerInteractAtEntityEvent e){entity(e);}
    @EventHandler public void click(PlayerInteractEvent e){
        if(!e.getAction().isRightClick())return;
        if(trade.kind(e.getItem())!=0)e.setCancelled(true);
        Player p=e.getPlayer();
        if(e.getHand()!=EquipmentSlot.HAND||p.getWorld()!=space || !plugin.authenticated(p))return;
        var b=e.getClickedBlock();
        if(b!=null && atBucket(b.getX(),b.getY(),b.getZ())){e.setCancelled(true);finish(p);}
        else if(e.getAction()==Action.RIGHT_CLICK_AIR && p.getEyeLocation().distanceSquared(gallery.dropPoint())<=36)collect(p);
    }
    @EventHandler public void freeze(PlayerMoveEvent e){
        Player p=e.getPlayer();
        if((!busy(p) && !room.demoPlaying(p))||e instanceof PlayerTeleportEvent||!e.hasChangedPosition())return;
        var to=e.getFrom().clone();to.setYaw(e.getTo().getYaw());to.setPitch(e.getTo().getPitch());e.setTo(to);
    }
    @EventHandler public void teleport(PlayerTeleportEvent e){
        if(e.isCancelled())return;
        if(busy(e.getPlayer()))detach(e.getPlayer());
    }
    @EventHandler public void change(PlayerChangedWorldEvent e){detach(e.getPlayer());}
    @EventHandler public void quit(PlayerQuitEvent e){detach(e.getPlayer());}
    @EventHandler public void death(PlayerDeathEvent e){detach(e.getEntity());e.getDrops().removeIf(i->trade.kind(i)!=0);}
    @EventHandler public void drop(PlayerDropItemEvent e){if(trade.kind(e.getItemDrop().getItemStack())!=0)e.setCancelled(true);}
    @EventHandler public void swap(PlayerSwapHandItemsEvent e){if(trade.kind(e.getMainHandItem())!=0||trade.kind(e.getOffHandItem())!=0)e.setCancelled(true);}
    @EventHandler public void move(InventoryClickEvent e){
        if(trade.kind(e.getCurrentItem())!=0||trade.kind(e.getCursor())!=0||
           (e.getHotbarButton()>=0 && trade.kind(e.getWhoClicked().getInventory().getItem(e.getHotbarButton()))!=0))
            e.setCancelled(true);
    }
    @EventHandler public void drag(InventoryDragEvent e){if(trade.kind(e.getOldCursor())!=0)e.setCancelled(true);}
    void close(){
        HandlerList.unregisterAll(this);HandlerList.unregisterAll(siege);
        for(Player p:Bukkit.getOnlinePlayers())detach(p);
        rewards.close();gallery.close();
    }
}
