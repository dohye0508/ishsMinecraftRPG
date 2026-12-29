package quasar;

import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static org.bukkit.persistence.PersistentDataType.*;

/** No live slots are changed until a complete trade, including its output, fits. */
final class QuasarTrade {
    static final String BUCKET="quasar_bucket", LENS="quasar_lens";
    static final int DRY=1,WET=2,DROP=3;
    final NamespacedKey paper;
    private final QuasarSiege siege;
    QuasarTrade(QuasarWorld plugin,QuasarSiege siege){
        this.siege=siege;
        paper=new NamespacedKey(plugin,"observation_tissue");
    }
    static String club(Player p){
        var data=PlayerManager.getInstance().getPlayerData(p);
        return data==null || data.getClub()==null?"":data.getClub().toUpperCase(Locale.ROOT);
    }
    static boolean member(Player p){return "QUASAR".equals(club(p));}
    static String special(ItemStack stack){
        if(empty(stack) || !stack.hasItemMeta())return "";
        String id=CustomItems.getId(stack);
        return BUCKET.equals(id)||LENS.equals(id)?id:"";
    }
    static boolean empty(ItemStack i){return i==null || i.getType().isAir() || i.getAmount()<1;}
    ItemStack prize(boolean bucket){
        if(siege.nativeMatch())return CustomItems.create(bucket?BUCKET:LENS);
        ItemStack i=new ItemStack(bucket?Material.WATER_BUCKET:Material.GLASS_PANE);
        i.editMeta(m->{
            m.displayName(Component.text(bucket?"빗물 양동이":"렌즈",AQUA).decoration(TextDecoration.ITALIC,false));
            m.lore(List.of(Component.text("QUASAR  ·  거점 공격",GOLD),
                Component.text(bucket?"적 거점 5 피해 · 15초간 수리 및 방어 태세 차단":"적 거점 10 피해 · 40블록 안의 수비수 10초 발광",WHITE),
                Component.text(bucket?"작년 여름에 내린 빗물이 담겨 있다.":"빛에 비추면 아주 작은 검은 점이 보인다.",GRAY),
                Component.text(bucket?"「거기다 놓으니까 되네.」":"「두 겹이야.」",DARK_AQUA)));
            m.getPersistentDataContainer().set(CustomItems.getKey(),STRING,bucket?BUCKET:LENS);
            m.setEnchantmentGlintOverride(true);
        });
        return i;
    }
    int kind(ItemStack i){
        if(empty(i) || !i.hasItemMeta())return 0;
        return i.getItemMeta().getPersistentDataContainer().getOrDefault(paper,INTEGER,0);
    }
    ItemStack tissue(int kind){
        ItemStack s=new ItemStack(kind==DRY?Material.PAPER:Material.WHITE_DYE);
        s.editMeta(m->{
            m.displayName(Component.text(kind==DRY?"휴지":kind==WET?"젖은 휴지":"젖은 휴지 · 마지막 빗방울",
                kind==DROP?LIGHT_PURPLE:AQUA).decoration(TextDecoration.ITALIC,false));
            m.lore(List.of(Component.text(kind==DRY?"QUASAR의 최첨단 침수 방지 장비":kind==WET?
                "축축하다. 어째서인지 마르지 않는다.":"작년 여름부터 떨어지고 있던 빗방울이 이곳에 스며들었다.",GRAY)));
            m.getPersistentDataContainer().set(paper,INTEGER,kind);
            if(kind==DROP)m.setEnchantmentGlintOverride(true);
        });
        return s;
    }
    static ItemStack water(){
        ItemStack i=new ItemStack(Material.POTION);
        i.editMeta(PotionMeta.class,m->m.setBasePotionType(PotionType.WATER));return i;
    }
    static ItemStack[] copy(ItemStack[] storage){
        ItemStack[] ret=new ItemStack[storage.length];
        for(int i=0;i<storage.length;i++)if(!empty(storage[i]))ret[i]=storage[i].clone();
        return ret;
    }
    static boolean take(ItemStack[] storage,ItemStack cost,int need){
        for(int i=0;i<storage.length && need>0;i++){
            ItemStack s=storage[i];
            if(empty(s) || !s.isSimilar(cost))continue;
            int n=Math.min(need,s.getAmount());
            need-=n;
            if(n==s.getAmount())storage[i]=null;
            else s.setAmount(s.getAmount()-n);
        }
        return need==0;
    }
    static int put(ItemStack[] storage,ItemStack item){
        for(int i=0;i<storage.length;i++){
            ItemStack s=storage[i];
            if(!empty(s) && s.isSimilar(item) && s.getAmount()<s.getMaxStackSize()){
                s.setAmount(s.getAmount()+1);return i;
            }
        }
        for(int i=0;i<storage.length;i++)if(empty(storage[i])){storage[i]=item;return i;}
        return -1;
    }
    static boolean cost(ItemStack[] inv,boolean bucket){
        return bucket?take(inv,new ItemStack(Material.WATER_BUCKET),1):
            take(inv,new ItemStack(Material.GLASS),3) && take(inv,water(),1) && take(inv,new ItemStack(Material.PAPER),1);
    }
    boolean exchange(Player p,boolean bucket,boolean pay,int issue,boolean reward){
        var inv=p.getInventory();
        var storage=copy(inv.getStorageContents());
        if(pay && !cost(storage,bucket)){
            p.sendMessage(bucket?"백지훈 〉 물 양동이 1개 부탁해.":"정도윤 〉 유리 3개, 물병 1개, 종이 1개가 필요해.");return false;
        }
        if(issue>=0)for(int i=0;i<storage.length;i++)if(kind(storage[i])!=0)storage[i]=null;
        int slot=issue>0?put(storage,tissue(issue)):0;
        if(slot<0 || (reward && put(storage,prize(bucket))<0)){
            p.sendMessage("가방에 빈칸을 만들어 주세요. 재료는 그대로예요.");return false;
        }
        if(slot>=9){
            int h=inv.getHeldItemSlot();
            if(h==8)h=7; // 마지막 칸은 축제 이동 아이템(네더의 별) 자리
            ItemStack swap=storage[h];storage[h]=storage[slot];storage[slot]=swap;slot=h;
        }
        // The initial cloth checks the limit. Commit only when the real item fits.
        if((pay||reward) && !siege.authorize(p,bucket,reward))return false;
        inv.setStorageContents(storage);
        if(issue>0)inv.setHeldItemSlot(slot);
        return true;
    }
    boolean equip(Player p,int kind){
        var inv=p.getInventory();
        if(kind(inv.getItemInMainHand())==kind)return true;
        return exchange(p,false,false,kind,false);
    }
}
