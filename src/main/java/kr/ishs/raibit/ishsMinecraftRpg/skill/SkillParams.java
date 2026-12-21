package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.config.Constants;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * 스킬/패시브 하나의 params 항목 (기획팀이 yml 에 적는 자유 형식 수치).
 * 핸들러는 기본값과 함께 값을 읽고, 값이 없거나 형식이 틀리면 기본값을 쓰면서
 * "[skills/logic.yml] skills.proof.params.damage ..." 형식으로 서버 콘솔에 한 번만 경고한다.
 *
 * <p>키에는 점(.)을 써서 하위 항목을 읽을 수 있다. 예) {@code getDouble("damage.base", 10)}</p>
 */
public final class SkillParams {

    /** 이미 경고한 (파일 + 경로) 목록. 같은 경고를 매번 찍지 않기 위해 */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private final ConfigurationSection section; // null 이면 params 가 없음
    private final String where;                 // 예) "[skills/logic.yml] skills.proof.params"
    private final Logger log;

    public SkillParams(ConfigurationSection section, String where, Logger log) {
        this.section = section;
        this.where = where;
        this.log = log;
    }

    /** 비어 있는 params (테스트나 params 가 없는 스킬용) */
    public static SkillParams empty(String where, Logger log) {
        return new SkillParams(null, where, log);
    }

    /** /설정리로드 할 때 경고 기록을 지워, 고치지 않은 문제는 다시 경고하도록 한다 */
    public static void resetWarnings() {
        WARNED.clear();
    }

    /** "[skills/logic.yml] skills.proof.params" 같은 위치 표시 */
    public String where() {
        return where;
    }

    public boolean has(String key) {
        return section != null && section.contains(key);
    }

    /** params 아래에 적힌 키 목록 (하위 항목 포함하지 않음) */
    public Set<String> keys() {
        return section == null ? Collections.emptySet() : section.getKeys(false);
    }

    public double getDouble(String key, double def) {
        if (!has(key)) {
            warn(key, "값이 없어 기본값 " + def + " 을(를) 씁니다.");
            return def;
        }
        Object v = section.get(key);
        if (v instanceof Number n) return n.doubleValue();
        try {
            return Double.parseDouble(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            warn(key, "'" + v + "' 은(는) 숫자가 아니어서 기본값 " + def + " 을(를) 씁니다.");
            return def;
        }
    }

    public int getInt(String key, int def) {
        if (!has(key)) {
            warn(key, "값이 없어 기본값 " + def + " 을(를) 씁니다.");
            return def;
        }
        Object v = section.get(key);
        if (v instanceof Number n) return (int) Math.round(n.doubleValue());
        try {
            return (int) Math.round(Double.parseDouble(String.valueOf(v).trim()));
        } catch (NumberFormatException e) {
            warn(key, "'" + v + "' 은(는) 숫자가 아니어서 기본값 " + def + " 을(를) 씁니다.");
            return def;
        }
    }

    /** 초 단위 값을 틱(1초 = 20틱)으로 읽는다. 예) seconds 2.5 → 50 */
    public int getTicks(String secondsKey, double defSeconds) {
        return (int) Math.round(getDouble(secondsKey, defSeconds) * 20.0);
    }

    public boolean getBoolean(String key, boolean def) {
        if (!has(key)) {
            warn(key, "값이 없어 기본값 " + def + " 을(를) 씁니다.");
            return def;
        }
        Object v = section.get(key);
        if (v instanceof Boolean b) return b;
        String s = String.valueOf(v).trim().toLowerCase(Locale.ROOT);
        if (s.equals("true") || s.equals("yes")) return true;
        if (s.equals("false") || s.equals("no")) return false;
        warn(key, "'" + v + "' 은(는) true/false 가 아니어서 기본값 " + def + " 을(를) 씁니다.");
        return def;
    }

    public String getString(String key, String def) {
        if (!has(key)) {
            warn(key, "값이 없어 기본값 '" + def + "' 을(를) 씁니다.");
            return def;
        }
        return String.valueOf(section.get(key));
    }

    public List<String> getStringList(String key) {
        if (!has(key)) {
            warn(key, "값이 없어 빈 목록을 씁니다.");
            return new ArrayList<>();
        }
        return section.getStringList(key);
    }

    /**
     * 마인크래프트 상수(Sound, Particle, PotionEffectType 등)를 이름으로 읽는다.
     * 값이 없으면 def 이름, 이름이 틀리면 경고 후 def 이름으로 찾는다. (def 도 null 이면 null)
     */
    public <T> T getConstant(Class<T> type, String key, String def) {
        String name = has(key) ? String.valueOf(section.get(key)) : null;
        if (name == null) {
            warn(key, "값이 없어 기본값 '" + def + "' 을(를) 씁니다.");
            name = def;
        }
        T found = Constants.find(type, name);
        if (found == null && name != null && !name.equals(def)) {
            warn(key, "'" + name + "' 을(를) 찾을 수 없어 기본값 '" + def + "' 을(를) 씁니다. (영어 대문자 이름인지 확인하세요)");
            found = Constants.find(type, def);
        }
        return found;
    }

    /** 이름으로 마인크래프트 상수 찾기 (없거나 틀리면 null, 경고 없음) */
    public static <T> T constant(Class<T> type, String name) {
        return name == null ? null : Constants.find(type, name);
    }

    /**
     * 스탯 비례 수치: base + (스탯 x per-stat), 최대 max. 스탯 값은 호출한 쪽이 고른다 (params.&lt;key&gt;.stat).
     * max 가 base 보다 작으면 base 를 쓴다.
     */
    public static double scaledValue(double base, double perStat, int stat, double max) {
        double v = base + perStat * Math.max(0, stat);
        return Math.max(0, Math.min(v, Math.max(base, max)));
    }

        /** 하위 params (예: params.stage1 아래). 없으면 빈 params */
    public SkillParams sub(String key) {
        ConfigurationSection s = section == null ? null : section.getConfigurationSection(key);
        return new SkillParams(s, where + "." + key, log);
    }

    private void warn(String key, String msg) {
        if (log == null) return;
        String full = where + "." + key;
        if (WARNED.add(full)) log.warning(full + " " + msg);
    }
}
