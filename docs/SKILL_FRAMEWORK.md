# 동아리 스킬 프레임워크 (개발자용)

동아리 스킬을 만드는 개발자를 위한 문서입니다. 기획팀용 설명은 [기획팀_가이드.md](기획팀_가이드.md)의 "동아리 스킬" 절과 각 `skills/<동아리>.yml` 상단 주석에 있습니다.

패키지: `kr.ishs.raibit.ishsMinecraftRpg.skill` (상태 효과는 `.skill.status`, 동아리 코드는 `.skill.club`)

## 1. 한눈에 보기

| 할 일 | 고치는 파일 |
|---|---|
| 스킬 동작(코드) | `src/main/java/.../skill/club/<Club>Skills.java` 하나 |
| 이름, 설명, 아이템, 칸, 등급(해금 시간), 마나, 쿨타임, 피해 상한, 해로운 효과, 수치, 문구 | `configs/ishsMinecraftRpg/skills/<동아리 소문자>.yml` 하나 |
| 테스트 | `src/test/java/.../skill/club/<Club>SkillsTest.java` (새로 만들기) |

동아리 담당자는 이 세 파일만 고칩니다. 프레임워크(등록, 시전 확인, 대상 찾기, 안전 규칙, 핫바 아이템, 정리)는 이미 연결되어 있습니다.

| 동아리 | 클래스 | yml | type 접두 |
|---|---|---|---|
| LOGIC (수학) | `LogicSkills` | `skills/logic.yml` | `logic_` |
| WIN (물리) | `WinSkills` | `skills/win.yml` | `win_` |
| TNT (화학) | `TntSkills` | `skills/tnt.yml` | `tnt_` |
| LOTTOL (생명과학) | `LottolSkills` | `skills/lottol.yml` | `lottol_` |
| QUASAR (천문학) | `QuasarSkills` | `skills/quasar.yml` | `quasar_` |
| RAIBIT (정보, **스태프 키트**) | `RaibitSkills` | `skills/raibit.yml` | `raibit_` |
| PLUTONIUM (공학) | `PlutoniumSkills` | `skills/plutonium.yml` | `plutonium_` |

흐름: 서버 시작 → `ClubSkills.createRegistry()` 가 `BuiltinSkills.register` 와 7개 `<Club>Skills.register(SkillRegistry)` 를 부름 → `SkillService.reload()` 가 `clubs.yml` 의 동아리마다 `skills/<id 소문자>.yml` 을 읽음 → 접속자 핫바 지급. `/설정리로드` 는 yml 만 다시 읽습니다 (등록은 서버 시작 때 한 번).

## 2. yml 형식

```yaml
staff-kit: true                # 스태프 키트일 때만 (raibit.yml). 아래 14절
skills:
  proof:                       # 스킬 ID (파일 안에서 유일). 키: "LOGIC:proof" (SkillDef.key())
    name: "&b귀류법"            # 아이템 이름 (& 색상)
    lore: ["&7설명 한 줄"]       # 아이템 설명. 등급/마나/쿨타임/해금/사용법 줄은 자동으로 붙음
    material: BOOK             # 아이템 재료. 바닐라 사용(던지기/먹기/설치)은 막힘
    slot: 5                    # 4~8 만 허용. 축제 동아리는 basic 5, signature 6, ultimate 7 (숫자키 6·7·8)
    tier: signature            # basic / signature / ultimate. 없으면 언제나 쓸 수 있음 (스태프 키트)
    mana: 25                   # 기본 0
    cooldown: 8                # 초, 소수 가능, 기본 0. 스킬마다 따로
    damage-cap: 48             # 한 번 쓸 때 한 사람에게 줄 수 있는 피해 합계 (SkillContext.damage 가 자름). 0 이나 없음 = 상한 없음 (직접 피해가 없는 스킬에만. 축제 동아리의 피해 스킬은 SkillBalanceTest 가 상한을 요구)
    hit-effects:               # 피해가 들어간 상대에게 한 번 거는 해로운 효과 (SkillService.applyHitEffects)
      - {effect: SLOWNESS, seconds: 3, level: 2}
    type: logic_proof          # SkillRegistry 에 등록한 이름 (대소문자 무시)
    params:                    # 자유 형식. 핸들러가 SkillParams 로 읽음
      damage: {base: 40, per-stat: 0.5, stat: intel, max: 48}   # ctx.scaled("damage")
      base-damage: {amount: 3, radius: 8}                        # ctx.damageBases(center)
      range: 20
passives:
  axiom:
    name: "&b공리"
    lore: ["..."]
    type: logic_axiom          # 패시브는 늘 켜져 있음 (unlock-level 없음)
    params: { cooldown-multiplier: 0.9 }
messages:                      # 동아리 전용 문구. ctx.message / ctx.send 로 읽음
  proof-hit: "&b{target}&7 의 논리를 반박했다!"
```

- `unlock-level` 은 더 이상 쓰지 않습니다 (있으면 경고). 모르는 `tier`, 형식이 틀린 `hit-effects` 항목, 음수 `damage-cap` 도 경고합니다.
- 읽기 실패(재료 없음, slot 범위 밖, type 비어 있음)는 그 스킬만 건너뛰고 `[skills/logic.yml] skills.proof: ...` 경고를 남깁니다.
- 등록되지 않은 type 은 로드 때 경고하고, 쓰면 `skill.not-implemented` 문구가 나옵니다. `ConfigIntegrityTest.skillTypesHaveRegisteredHandlers` 가 이것을 테스트에서 실패로 잡습니다.
- 각 yml 상단에 기획팀용 한국어 주석이 있습니다. **새 params 를 추가하면 그 스킬의 params 옆에 한국어 주석으로 의미와 단위를 적어 주세요.** (기획팀은 yml 만 고칩니다. 숫자/이름/설명/문구를 코드에 쓰지 말 것)
- 공통 문구(쿨타임, 마나 부족 등)는 `messages.yml` 의 `skill.*` 입니다. 동아리 문구 키의 첫 단어로 `messages.yml` 최상위 이름(`skill`, `club`, `item` 등)을 쓰지 마세요. `ConfigIntegrityTest` 가 코드 속 `"skill.xxx"` 같은 글자를 messages.yml 키로 보고 검사합니다.

## 3. 등록 (`SkillRegistry`)

```java
public final class LogicSkills {
    private LogicSkills() {}

    public static void register(SkillRegistry registry) {
        registry.active("logic_proof", LogicSkills::proof);
        registry.passive("logic_axiom", new PassiveSkillHandler() {
            @Override
            public double cooldownMultiplier(PassiveContext ctx, SkillDef skill) {
                return ctx.params().getDouble("cooldown-multiplier", 1.0);
            }
        });
        // 필요할 때만:
        // registry.listener(new LogicListener());           // Bukkit 리스너 (플러그인이 대신 등록)
        // registry.cleanup(p -> MY_STATE.remove(p.getUniqueId()), MY_STATE::clear);
    }

    private static boolean proof(SkillContext ctx) {
        Player target = ctx.crosshairTargetOrNotify(ctx.params().getDouble("range", 20));
        if (target == null) return false;                      // 마나/쿨타임 소모 안 함
        ctx.damage(target, ctx.params().getDouble("damage", 10));
        ctx.status().silence(target, ctx.params().getTicks("stun.seconds", 1.5));
        ctx.send("proof-hit", "target", target.getName());
        return true;                                           // 마나 소모 + 쿨타임 시작
    }
}
```

| 메서드 | 설명 |
|---|---|
| `SkillRegistry active(String type, ActiveSkillHandler h)` | 액티브 type 등록. 중복이면 `IllegalStateException` |
| `SkillRegistry passive(String type, PassiveSkillHandler h)` | 패시브 type 등록. 중복이면 `IllegalStateException` |
| `SkillRegistry listener(Listener l)` | 동아리 전용 Bukkit 리스너 (서버 시작 때 등록됨) |
| `SkillRegistry cleanup(Consumer<Player> perPlayer, Runnable all)` | 동아리 코드가 직접 가진 일시 상태 정리 훅. perPlayer: 나가기/죽음/전체 정리 때 접속자마다, all: 종료/설정리로드 때 한 번 (둘 다 null 가능) |
| `ActiveSkillHandler activeHandler(String)` / `passiveHandler(String)` / `activeTypes()` / `passiveTypes()` | 조회 |

규칙: `register` 안에서는 **등록만** 하고 `Bukkit.*`/월드/플레이어를 건드리지 마세요. 테스트가 서버 없이 `ClubSkills.createRegistry()` 를 부릅니다. type 이름은 동아리 접두(`logic_`)로 시작합니다. 공용 type 이름(`fireball`, `earthquake`, `area_burst`, `heal`)은 이미 쓰고 있습니다.

## 4. 액티브: `ActiveSkillHandler` / `SkillContext`

```java
@FunctionalInterface
public interface ActiveSkillHandler {
    boolean cast(SkillContext ctx);   // true = 발동함 (마나 소모 + 쿨타임 시작), false = 발동 안 함
}
```

`cast` 가 불리기 전에 프레임워크가 순서대로 확인합니다. 하나라도 걸리면 messages.yml 문구를 보내고 `cast` 를 부르지 않습니다.

0. 자격 (`SkillService.eligible`): 인증 완료, 관전 아님(스킬이 건 임시 관전은 예외), 이번 경기 탈락 아님. 아니면 핫바를 다시 맞추고 끝
1. 시전자의 키트(`kitOf`: 스태프 키트 또는 자기 동아리 파일) == 스킬의 파일 (`skill.wrong-club`)
2. 경기 시간으로 등급이 풀림 (`skill.locked-time`, 경기가 없으면 `skill.locked-no-round`). 15절
3. 시전자가 안전 구역 밖 (`skill.in-safe-zone`)
4. 빙결 아님 (`skill.frozen`), 침묵 아님 (`skill.silenced`)
5. 쿨타임 끝남 (`skill.cooldown`), 쿨타임 끄기 상태면 통과
6. 마나 충분 (`skill.no-mana`)

`cast` 가 예외를 던지면 콘솔에 기록하고 false 로 처리합니다. 쿨타임은 `def.cooldown x (패시브 배율의 곱)` 입니다. 발동하면 등급별 효과음을 내고, 궁극기는 주변 사람 액션바에 경고(`skill.ultimate-warning`)를 띄웁니다.

`SkillContext` (액티브 전용):

| 메서드 | 설명 |
|---|---|
| `Player caster()` | 시전자 (`player()` 와 같음) |
| `SkillDef skill()` | 스킬 정의: `club, id, file, name, lore, material, slot, unlockLevel, mana, cooldown, type, params`, `key()` |
| `SkillParams params()` | 이 스킬의 params |
| `boolean isForced()` | 강제 시전인지 (아래 7절) |
| `Vector direction()` | 스킬 방향 (단위 벡터). 강제 방향이 있으면 그것, 없으면 보는 방향 |
| `Location eyeLocation()` | 눈 위치 + 스킬 방향 |
| `Player crosshairTarget(double range)` | 조준선의 첫 정당한 대상 (블록에 막힘, 아군 등은 통과). 없으면 null |
| `Player crosshairTargetOrNotify(double range)` | 위와 같고, 없으면 `skill.no-target` 을 보냄 (강제 시전이면 안 보냄) |
| `boolean damage(Player target, double amount)` | (ClubContext 를 덮어씀) 이번 시전이 target 에게 준 **실제** 피해 합계가 `damage-cap` 을 넘지 않게 자르고, 처음 맞힐 때 `hit-effects` 를 건다. 학교 안에서 쓴 스킬이면 false. 다른 규칙(귀류법, 축제 PvP 등)이 막으면 false (효과·흡혈 없음) |
| `double dealtTo(Player)` / `double remainingCap(Player)` | 이번 시전으로 준 피해 / 더 줄 수 있는 피해 |
| `int damageBases(Location center)` | `params.base-damage` 가 있으면 center 근처 적 거점에 피해 (16절). 한 시전에 거점마다 한 번 |
| `boolean castAtSchool()` | 학교 안에서 쓴 스킬인지 (늦게 터지는 피해도 학교에서 쏜 것으로 봄) |

`ClubContext` (액티브/패시브 공통, `SkillContext` 와 `PassiveContext` 의 부모):

| 메서드 | 설명 |
|---|---|
| `Player player()` / `PlayerData data()` | 주인 플레이어와 RPG 데이터 (레벨, 스탯 `getStr/getDex/getIntel/getHpStat/getWis`, HP/MP) |
| `ClubSkillFile clubFile()` | 이 동아리 파일 (`skills`, `passives` 맵, `message(...)`) |
| `SkillService service()` / `StatusService status()` / `SkillTargets targets()` / `SkillCooldowns cooldowns()` | 서비스 |
| `String message(String key, Object... pairs)` | `messages.<key>` (색상 + `{자리}` 적용, 목록이면 줄바꿈으로 이음). 없으면 키를 돌려주고 한 번 경고 |
| `void send(String key, Object... pairs)` / `send(Player to, String key, Object... pairs)` | 동아리 문구 보내기 |
| `void actionBar(Player to, String key, Object... pairs)` | 동아리 문구를 액션바로 (`config.yml skills.action-bar-seconds` 동안 평소 HP/MP 액션바가 덮어쓰지 않음) |
| `boolean damage(Player target, double amount)` | 스킬 피해. 정당한 대상이 아니거나 무적이면 false. 내부적으로 `target.damage(amount, caster)` → StatListener 가 커스텀 HP 에서 깎음 → 패시브 피해 훅 적용 (공격 패시브는 스킬 피해를 늘리지 못함) |
| `double scaled(String key)` | params.&lt;key&gt; 의 스탯 비례 수치 `{base, per-stat, stat, max}` = min(max, base + 스탯 x per-stat). 피해·회복량은 이것으로 읽는다 |
| `double heal(Player target, double amount)` | 커스텀 HP 회복, 실제 회복량 |
| `List<Player> hostilesInRadius(double r)` / `alliesInRadius(double r, boolean includeSelf)` | 주인 주변 대상/아군 (가까운 순) |
| `BukkitTask runLater(long delay, Runnable)` | 예약 작업 (주인 정리 때 자동 취소) |
| `BukkitTask runTimer(long delay, long period, Consumer<BukkitTask>)` | 반복 작업, 받은 task 를 `cancel()` 하면 멈춤 |
| `BukkitTask repeat(long delay, long period, int times, IntConsumer)` | times 번 반복 (회차 번호 0부터) |
| `<T extends Entity> T track(T entity)` | 소환물 등록: 저장 안 됨(persistent=false), 주인 정리 때 제거, 서버가 갑자기 꺼져 남은 것은 다음 로드 때 제거 |

**Bukkit 스케줄러를 직접 쓰지 말고 `ctx.runLater/runTimer/repeat` 를 쓰세요.** 그래야 나가기/죽음/종료/리로드 때 정리됩니다. 작업 안에서는 시전자가 아직 접속 중인지(`isOnline()`) 확인하세요.

## 5. 패시브: `PassiveSkillHandler` / `PassiveContext`

필요한 메서드만 구현합니다 (모두 기본 구현 있음). 그 키트를 쓰는 플레이어(자격이 있는 사람: 관전·탈락·인증 전 제외)에게만 불립니다. `ctx.player()` 가 패시브 주인이고 `ctx.passive()` 가 `PassiveDef` 입니다.

| 메서드 | 불리는 때 | 반환 |
|---|---|---|
| `void onTick(PassiveContext ctx)` | 1초마다 | - |
| `double onDamageDealt(PassiveContext ctx, Player victim, double damage, EntityDamageByEntityEvent e)` | 주인이 다른 플레이어에게 피해를 줄 때 (근접, 투사체, 스킬) | 바뀐 피해량 |
| `double onDamageTaken(PassiveContext ctx, Player attacker, double damage, EntityDamageByEntityEvent e)` | 주인이 다른 플레이어에게 피해를 받을 때 | 바뀐 피해량 |
| `double cooldownMultiplier(PassiveContext ctx, SkillDef skill)` | 주인이 스킬을 쓴 직후 쿨타임 계산 | 배율 (1.0 그대로, 여러 패시브는 곱) |
| `double manaRegenMultiplier(PassiveContext ctx)` | 매초 마나 재생 (RpgUpdateTask) | 배율 (곱) |
| `int potionDurationTicks(PassiveContext ctx, PotionEffect effect, int ticks)` | 주인이 포션 효과를 새로 받을 때 | 바뀐 틱 (0 이하면 그 효과를 받지 않음) |

- 피해 훅은 PvP 규칙(같은 동아리, 동아리 없음, 축제 규칙)으로 이미 취소된 피해에는 불리지 않습니다. 순서: 공격자 패시브 → (스킬 피해면 원래 값으로 자름) → 피해자 패시브. 결과는 0 이상으로 고정. 스킬 피해인지는 `SkillService.isSkillDamage(victim)`.
- 포션 훅은 무한 효과와 20분이 넘는 효과(발광 등)에는 불리지 않습니다. 지속시간을 바꾸면 원래 효과를 취소하고 다음 틱에 바뀐 효과를 다시 겁니다.
- 훅에서 예외가 나면 (패시브+훅마다 한 번) 콘솔에 기록하고 그 패시브를 건너뜁니다.

## 6. params 읽기: `SkillParams`

| 메서드 | 설명 |
|---|---|
| `double getDouble(String key, double def)` | |
| `int getInt(String key, int def)` | 소수면 반올림 |
| `int getTicks(String secondsKey, double defSeconds)` | 초 → 틱 (x20) |
| `boolean getBoolean(String key, boolean def)` | |
| `String getString(String key, String def)` | 색상 미적용 원문 (`Messages.color` 로 적용) |
| `List<String> getStringList(String key)` | 없으면 빈 목록 |
| `<T> T getConstant(Class<T> type, String key, String defName)` | `Sound`, `Particle`, `PotionEffectType` 등을 이름(대소문자 무시)으로 |
| `SkillParams sub(String key)` | 하위 params (`params.stage1`) |
| `boolean has(String key)` / `Set<String> keys()` / `String where()` | |

키에 점을 쓰면 하위 항목입니다 (`getDouble("stun.seconds", 1)`). 값이 없거나 형식이 틀리면 기본값을 쓰고 `[skills/logic.yml] skills.proof.params.damage 값이 없어 기본값 10.0 을(를) 씁니다.` 를 키마다 한 번 경고합니다 (`/설정리로드` 때 초기화). **기본값은 yml 에 적은 값과 같게** 두세요. 수치는 반드시 yml 에 있어야 합니다.

## 7. 서비스 (`SkillService`)

`SkillService.get()` 으로 어디서든 받을 수 있습니다 (리스너 등). 컨텍스트 안에서는 `ctx.service()`.

| 메서드 | 설명 |
|---|---|
| `boolean tryCast(Player p, SkillDef def)` | 일반 시전 (모든 확인). 핫바 우클릭이 이것을 부름 |
| `boolean forceCast(Player owner, String skillId, Vector facing)` | **강제 시전** (RAIBIT 백도어용): owner 키트의 skillId 를 쿨타임/마나/침묵/빙결/해금 시간 무시하고 시전 (거점 피해는 없음). 마나 소모·쿨타임 시작 없음. `facing` 이 있으면 그 방향(`ctx.direction()`), null 이면 보는 방향. 안전 구역 안이면 false. 문구는 보내지 않음 |
| `boolean forceCast(Player owner, SkillDef def, Vector facing)` | 위와 같고 스킬 정의로 지정 (다른 동아리 스킬도 가능) |
| `SkillDef heldSkill(Player p)` | 손에 든 스킬 아이템의 스킬 (없으면 null) |
| `int remainingCooldownSeconds(Player p, SkillDef def)` | 남은 쿨타임(초, 올림) |
| `double effectiveCooldown(Player p, SkillDef def)` | 패시브 배율 적용 쿨타임 |
| `boolean damage(Player caster, Player target, double amount)` / `double heal(Player target, double amount)` | `ctx.damage/heal` 과 같음 |
| `List<ActivePassive> passivesOf(Player p)` | 적용 중인 패시브 (`def`, `handler`, `ctx`) |
| `void refresh(Player p)` / `static refreshIfRunning(Player p)` | 핫바 다시 맞추기 |
| `ClubSkillFile kitOf(Player)` / `boolean hasStaffKit(Player)` / `void setStaffKit(Player, boolean)` | 쓰는 키트, 스태프 키트 (14절) |
| `boolean eligible(Player)` / `long roundElapsedMillis()` / `boolean isUnlocked(SkillDef)` | 자격, 경기 경과 시간, 해금 (15절) |
| `double dealDamage(Player caster, Player target, double amount)` | 실제로 깎인 커스텀 HP |
| `void resetForNewRound()` | `/축제 초기화`: 모두 정리 + 모든 사람 쿨타임 삭제 |
| `SkillCooldowns cooldowns()` / `StatusService status()` / `SkillTargets targets()` / `SkillTasks tasks()` / `SkillHotbar hotbar()` / `SkillRegistry registry()` | |
| `static String format(double)` | 5.0 → "5", 2.5 → "2.5" |

강제 시전 중에는 `ctx.isForced()` 가 true 입니다. 이때 `crosshairTargetOrNotify` 는 문구를 보내지 않습니다. 강제로 쓰인 스킬의 대상 판정은 **owner 기준**입니다 (owner 의 동아리원은 맞지 않음).

### 쿨타임 (`SkillCooldowns`)

| 메서드 | 설명 |
|---|---|
| `void start(UUID, String skillKey, double seconds)` | (프레임워크가 시전 후 부름) |
| `long remainingMillis(UUID, String key)` / `int remainingSeconds(...)` / `boolean isReady(...)` | |
| `void clear(UUID, String key)` / `clearAll(UUID)` / `reduce(UUID, String key, long millis)` | 쿨타임 초기화/감소 |
| `void setDisabled(UUID, boolean)` / `boolean isDisabled(UUID)` | **쿨타임 끄기** (RAIBIT 관리자 모드). 켜져 있는 동안 모든 스킬 쿨타임 0. 일시 상태라 정리 때 자동으로 꺼짐 |

skillKey 는 `SkillDef.key()` ("LOGIC:proof") 입니다.

## 8. 대상 찾기 (`SkillTargets`)

스킬은 **플레이어에게만** 적용됩니다. 몹을 직접 건드리는 코드를 쓰지 마세요.

| 메서드 | 설명 |
|---|---|
| `boolean isHostileTarget(Player caster, Player target)` | 공격/방해 스킬의 정당한 대상인지 (아래 조건 전부) |
| `boolean isAlly(Player caster, Player target)` | 같은 동아리, 살아 있음, 관전 아님, 같은 월드 (본인 제외) |
| `boolean isImmune(Player p)` | OP 또는 `ishsrpg.skill.immune` 권한 (기본값 op). 진행 중인 경기의 선수면 항상 false |
| `boolean isProtected(Player p)` | `isImmune` 또는 안전 구역 안 |
| `static boolean sameClub(Player a, Player b)` | |
| `Player crosshair(Player caster, Location eye, Vector dir, double range)` | 레이캐스트 (블록에 막힘, 반지름 0.3) |
| `List<Player> hostilesInRadius(Player caster, Location center, double r)` | 구 범위, 가까운 순 |
| `List<Player> alliesInRadius(Player caster, Location center, double r, boolean includeSelf)` | |
| `Player nearestHostile(Player caster, Location center, double r)` | |

`isHostileTarget` 조건: 본인 아님, 접속 중, 살아 있음, 같은 월드, 관전/크리에이티브 아님, OP/면역 권한 아님, 안전 구역 밖, `UNTARGETABLE` 아님, PlayerData 있음, 같은 동아리 아님 (아군 피해 없음), `gameplay.yml rules.pvp.require-club` 이 켜져 있으면 동아리 있음, **축제 월드(학교 맵, 야생)에서는 `FestivalGame.canHarm(시전자, 대상)`** (둘 다 진행 중인 경기 참가자, 탈락 안 함, 둘 다 학교 밖, 다른 팀). 해킹(백도어) 중이면 시전자 대신 해킹한 사람 기준.

## 9. 상태 효과 (`StatusService`, `ctx.status()`)

| 메서드 | 설명 |
|---|---|
| `boolean silence(Player t, int ticks)` | 침묵: 스킬 사용 불가 |
| `boolean freeze(Player t, int ticks)` | 빙결: 수평 이동·점프·스킬 사용 불가 (떨어지는 것은 허용) |
| `void invulnerable(Player t, int ticks)` | 무적: 모든 피해 취소 |
| `void untargetable(Player t, int ticks)` | 대상 지정 불가 |
| `boolean apply(Player t, Status s, int ticks)` / `has` / `remainingTicks` / `clear` | 일반형. 이미 걸려 있으면 더 긴 쪽 |
| `boolean hackedScreen(Player t, String title, String subtitle, int ticks)` | 해킹 화면 제목 (문구는 yml 에서 `ctx.message(...)` 로) |
| `boolean control(Player controller, Player victim, int ticks, ControlHandler h)` | 조종 시작 (아래) |
| `boolean isControlled(Player)` / `ControlSession controlOf(Player)` / `void endControl(Player victim)` / `boolean isControlImmune(Player)` | |
| `void tempGameMode(Player p, GameMode mode, int ticks)` | 임시 게임모드 (ticks <= 0 이면 자동 복귀 없음) |
| `boolean restoreGameMode(Player p, boolean teleportBack)` / `boolean isTempGameMode(Player)` | |
| `void push(Player t, Vector velocity)` | 밀치기/띄우기 (지형 안전 규칙 적용, 빙결이면 수평/위 방향 0) |
| `Vector safeVelocity(Player p, Vector v)` | 지형 안전 규칙만 적용한 속도 |

`Status` 종류: `SILENCE`, `FREEZE`, `HACKED_SCREEN` (방해, `hostile = true`), `INVULNERABLE`, `UNTARGETABLE` (이로움).
방해 효과(`hostile`)와 조종은 `isProtected` 인 플레이어에게 걸리지 않고 false 를 돌려줍니다. 대상 판정(같은 동아리 등)은 `apply` 가 하지 않으므로 **대상은 반드시 `SkillTargets` 로 고른 뒤** 거세요. (`control` 은 `isHostileTarget(controller, victim)` 까지 직접 확인합니다)

### 조종 (`ControlHandler`, `ControlSession`)

```java
ctx.status().control(ctx.caster(), target, ctx.params().getTicks("seconds", 3), session -> {
    session.walk(session.controller().getLocation().toVector()
            .subtract(session.victim().getLocation().toVector()), 0.2);   // 시전자 쪽으로 걷기
});
```

```java
public interface ControlHandler {
    void tick(ControlSession session);              // 매 틱
    default void onEnd(ControlSession session) {}   // 끝날 때 한 번 (어떤 이유든)
}
```

`ControlSession`: `controller()`, `victim()`, `elapsedTicks()`, `remainingTicks()`, `isEnded()`, `end()`,
`walk(Vector direction, double speed)` (speed 는 블록/틱, 0.2 ≈ 걷기), `stop()`, `jump(double power)` (0.42 ≈ 점프),
`look(float yaw, float pitch)`, `lookAt(Location)`, `castSkill(String skillId, Vector facing)` (피해자 자신의 스킬 강제 시전).

조종 규칙 (프레임워크가 보장):
- 피해자 캐릭터는 위 메서드로만 움직입니다. 채팅, 명령어, 인벤토리, 아이템은 건드리는 API 가 없습니다. `victim.chat()`, `performCommand`, 인벤토리 조작을 직접 부르지 마세요.
- `walk`/`jump`/`push` 는 용암·불·마그마·캠프파이어·선인장 등 위험 블록 쪽, 공허 쪽, `config.yml skills.control-max-drop`(기본 4)블록보다 높은 낙차 쪽이면 수평 속도를 0 으로 만듭니다. (`TerrainSafety`)
- 끝나는 조건: 시간 종료, `end()`, 피해자가 안전 구역에 들어감, 피해자/조종자 나가기, 피해자 죽음, 피해자가 면역이 됨, 플러그인 종료, `/설정리로드`, tick 에서 예외.
- 끝나면 피해자는 `config.yml skills.control-immunity-seconds`(기본 30)초 동안 다시 조종당하지 않습니다 (`control` 이 false).
- 이미 조종당하는 사람에게는 새 조종을 걸 수 없습니다.

### 임시 게임모드

`tempGameMode` 는 바꾸기 전에 원래 게임모드와 위치를 플레이어 PDC 에 적고 `saveData()` 합니다. 정상 복귀, 나가기, 플러그인 종료, `/설정리로드` 때는 게임모드와 위치를, 죽을 때는 게임모드만 되돌립니다. 서버가 갑자기 꺼지면 다음 접속 때 되돌립니다. 겹쳐 걸면 맨 처음 상태가 남습니다.

## 10. 공용 효과 (`SkillEffects`) 와 공용 type (`BuiltinSkills`)

| 메서드 | 설명 |
|---|---|
| `Fireball launchFireball(SkillContext ctx, double speed, double damage, double radius)` | 화염구. 맞으면 radius 안 정당한 대상에게 damage. 블록 파괴·불·몹 피해·튕겨 내기 없음. 10초 뒤 사라짐 |
| `void earthquake(ClubContext ctx, double radius, int pulses, long intervalTicks, double damagePerPulse, double launchHeight, Sound sound, float volume)` | 주변 반복 타격 + 위로 띄우기 (`push`) |
| `List<Player> areaBurst(ClubContext ctx, Location center, double radius, double damage, Particle p, int count, double spread, Sound s, float volume)` | 범위 1회 피해, 맞은 사람 반환 |
| `double healWithRegen(ClubContext ctx, Player target, double amount, int regenTicks, int regenLevel)` | 회복 + 재생 효과 |
| `void sound(Location, Sound, float)` / `void particle(Location, Particle, int count, double spread)` | null 이면 아무 일도 안 함 |

공용 type (`BuiltinSkills`, 코드 없이 yml 만으로 사용): `fireball`, `earthquake`, `area_burst`, `heal`. params 는 yml 상단 주석과 `BuiltinSkills` javadoc 에 있습니다.

## 11. 안전 규칙 요약 (프레임워크가 한곳에서 강제)

- **동아리 잠금**: 그 동아리원만 핫바 아이템을 받고 시전할 수 있습니다. 강제 시전만 예외입니다.
- **플레이어만**: 대상 찾기는 플레이어만 돌려줍니다. 화염구는 몹/블록/걸린 액자에 피해가 없습니다.
- **아군 피해 없음**: 같은 동아리는 `isHostileTarget` 이 false, `damage` 가 거부합니다. 근접 PvP 는 기존 `gameplay.yml` 규칙을 따릅니다.
- **면역**: OP 와 `ishsrpg.skill.immune` (plugin.yml, 기본 op) 권한자는 공격·방해·조종 대상이 아닙니다. 단, 진행 중인 경기에 선수로 등록되어 있으면 다른 선수와 똑같이 대상이 됩니다.
- **축제 PvP**: 위 8절. 학교 안에서 쓴 스킬(늦게 터지는 것, 화염구, 포탑 포함)은 사람과 거점에 피해가 없습니다. 조종은 매 틱 대상 규칙을 다시 확인해 대상이 학교에 들어가거나 경기가 끝나면 풀립니다.
- **안전 구역**: `config.yml skills.safe-zones` 직육면체들(곰솔제 기본값은 없음 `[]`)과 인증 대기소. 안에서는 시전 불가(강제 시전 포함), 안의 플레이어는 대상 불가·방해 효과 불가, 조종은 들어가는 즉시 끝납니다. 코드: `MapConfig.isSafeZone(Location)`.
- **조종 안전**: 위 9절.
- **정리**: 나가기(QUIT), 죽음(DEATH), 플러그인 종료(DISABLE), `/설정리로드`(RELOAD), `/축제 초기화`(RESET, 쿨타임도 모두 지움), 관전이 됨(SPECTATE), 다른 월드로 이동(WORLD_CHANGE, 걸린 상태 효과는 남김), 스태프 키트 변경(KIT_CHANGE) 때 `SkillService.cleanup(Player, CleanupReason)` / `cleanupAll(CleanupReason)` 이 상태 효과, 조종, 해킹 화면 제목, 임시 게임모드, 예약 작업, 소환물, 쿨타임 끄기 플래그, 동아리 cleanup 훅을 모두 정리합니다. 쿨타임 자체는 남습니다.

## 12. 핫바 아이템 (`SkillHotbar`)

- 지급 시점: 접속(1틱 뒤), 인증 완료(`FestivalGame.afterAuth`), 리스폰, 게임모드 변경, 동아리 가입/탈퇴, `/스탯조정`, `/스태프스킬`, `/설정리로드`, 플러그인 시작, 경기 시작/초기화, 해금 단계가 바뀔 때(1초마다 확인). 자격이 없으면(관전, 탈락, 인증 전) 스킬 아이템을 모두 거둡니다.
- `refresh(Player)`: 칸 4~8 에 `SkillLoadout.group(...)` 결과대로 아이템을 놓습니다. 칸을 차지한 일반 아이템은 9~35, 0~3 의 빈 칸으로 옮기고, 없으면 발밑에 떨어뜨립니다. 잘못된 위치의 스킬 아이템(커서, 왼손, 갑옷, 다른 칸, 다른 동아리)은 지웁니다. 선택한 스킬은 유지합니다.
- 아이템은 PDC `ishsminecraftrpg:skill` = `SkillDef.key()` 로 구별합니다. `isSkillItem(ItemStack)`, `skillKeyOf(ItemStack)`.
- 막는 것: 버리기, 인벤토리 클릭/숫자키/왼손 교체/드래그, 상자·액자·갑옷 거치대, 먹기·설치·던지기 등 바닐라 사용, 내구도 감소, 죽을 때 떨어짐.
- 레시피 책/거래 자동 채우기로 제작·거래 칸에 들어간 스킬 아이템은 결과를 못 가져가게 하고 지운 뒤 핫바를 다시 맞춥니다. 책 편집, 바닥에 떨어진 스킬 아이템 생성도 막습니다.
- 우클릭: 시전. Shift+우클릭: **스태프 키트만** 같은 칸에 2개 이상이면 다음 스킬로 전환(`skill.cycled`). 축제 동아리는 칸 하나에 스킬 하나라 Shift+우클릭도 그냥 시전.
- `config.yml skills.show-locked-skills: true`(기본값) 면 아직 잠긴 스킬도 이름 앞에 🔒 를 달고 핫바에 보입니다 (쓰면 `skill.locked-time`). 풀린 궁극기는 반짝입니다.
- 사이드바 `{cooldown}` 과 PlaceholderAPI `%ishsrpg_skill%`, `%ishsrpg_skill_cooldown%`, `%ishsrpg_skill_status%` 는 손에 든 스킬 기준입니다.

## 13. 테스트

- `./gradlew build test` 가 통과해야 합니다.
- `ConfigIntegrityTest`: 7개 파일 존재, 알 수 없는 최상위 항목 없음, 로드 경고 없음, 모든 type 등록됨.
- `SkillBalanceTest`: 축제 여섯 동아리의 등급/칸, 마나·쿨타임 순서, 킬 속도(피해 상한) 기준, 해로운 효과, 거점 피해 스킬. 수치를 바꾸고 이 테스트가 실패하면 기준을 벗어난 것.
- `SkillTiersTest` (해금 계산), `festival/SkillSiegeTest` (거점 피해 한도, 경기 시작 시각 저장).
- 동아리 테스트 예시 (서버 없이):

```java
class LogicSkillsTest {
    @Test
    void ymlLoadsAndTypesAreRegistered() {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = SkillConfig.parse("LOGIC", TestSupport.plugin("skills/logic.yml"), SkillConfigTest.capture(warnings));
        assertTrue(warnings.isEmpty(), "" + warnings);
        SkillRegistry r = new SkillRegistry();
        LogicSkills.register(r);
        assertNotNull(r.activeHandler(f.skills.get("proof").type));
    }
}
```

서버가 필요한 동작(실제 피해, 이동)은 단위 테스트로 확인하기 어렵습니다. 계산은 순수 static 메서드로 빼서 테스트하세요 (`TerrainSafety`, `SkillLoadout` 처럼).
`org.bukkit.Sound`/`Particle` 같은 레지스트리 상수는 서버 없이 클래스 초기화가 안 되므로 테스트에서 직접 쓰지 마세요.

## 14. 키트와 스태프 키트

- 플레이어가 쓰는 스킬 묶음을 **키트**라고 합니다 (`SkillService.kitOf`). 보통은 자기 동아리 파일입니다.
- `staff-kit: true` 인 파일(`raibit.yml`)은 **스태프 키트**입니다. 그 동아리원에게는 주지 않고, `/스태프스킬 지급 <이름>` 으로 받은 스태프(`ishsrpg.skill.staff`, 기본 OP)에게 동아리와 상관없이 줍니다. 표시는 플레이어 PDC(`staff_skill_kit`)에 남고, 권한이 없어지면 키트도 사라집니다.
- 진행 중인 경기에 참가자로 등록된 스태프는 스태프 키트 대신 자기 동아리 스킬을 씁니다 (경기 편과 스킬 편이 어긋나지 않게). `/축제 초기화` 뒤에 다시 스태프 키트가 됩니다.
- 스태프 키트는 등급이 없어(해금 시간 없음) 모두 쓸 수 있고, 같은 칸 전환(Shift+우클릭)을 허용합니다. 패시브도 스태프 키트 것이 적용됩니다.
- 안전 규칙은 같습니다. 경기 참가자가 아닌 스태프는 축제 월드에서 참가자를 공격·방해·조종할 수 없습니다 (`canHarm` 은 공격자도 참가자여야 함).

## 15. 경기 시간 해금 (`SkillTier`, `SkillTiers`)

- 등급: `BASIC`, `SIGNATURE`, `ULTIMATE`. 풀리는 시각은 `config.yml skills.tiers.<id>.unlock-minutes` (기본 0 / 10 / 20).
- 경과 시간은 `FestivalMatch.elapsedMillis(now)`: 진행 중인 경기의 시작 시각(`started-at`, 경기 기록에 저장)부터. 대기/끝남은 0. `/축제 시간` 은 끝나는 시각만 바꿉니다. 예전 기록(시작 시각 없음)은 서버가 불러온 시각부터 셉니다.
- `SkillTiers.unlocked(tier, elapsed)`, `millisLeft`, `stage(elapsed)` 는 서버 없이 테스트할 수 있는 순수 계산입니다.
- `SkillService.tickUnlocks` 가 1초마다 단계를 보고, 바뀌면 핫바를 다시 맞추고 새로 풀린 등급을 그 동아리원에게 알립니다 (`skill.unlock-title`, `skill.unlock-subtitle`, `skill.unlocked`, `unlock-sound`).

## 16. 거점 피해 (`FestivalSiege.skillStrike`, `SkillSiegeLimit`)

- `ctx.damageBases(center)`: `params.base-damage.amount` 만큼, center 에서 `radius` 블록 안의 적 거점 신호기에 피해. 강제 시전, 학교에서 쓴 스킬, 비참가자는 없음.
- `festival.yml skill-base-damage`: `max-per-hit`(한 번 최대), `per-player-per-minute`(한 사람이 최근 60초 동안 최대). `per-player-per-minute` 는 `core-health` 보다 작아야 설정이 읽힙니다.
- 방어 태세(`SiegeGuard.hitWait`)인 거점은 건너뛰고, 맞으면 방어 태세를 켭니다. 정복·알림·보스바는 특수 아이템과 같은 `strike` 를 씁니다.
- 한도 기록은 메모리에만 있고 `/축제 초기화` 때 지웁니다. (서버를 다시 켜면 그 1분 기록은 사라집니다)

