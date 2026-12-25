"""월드 파일을 읽어 건물 층마다 실 안내도 그림을 만든다. 쓰는 법은 같은 폴더의 README.md"""
import io, math, os, struct, sys, zlib
import numpy as np
import yaml
from PIL import Image, ImageDraw, ImageFont
from scipy import ndimage

SCALE = 4            # 확대 그림: 한 블록이 몇 픽셀인지 (FloorPlans.SCALE 과 같아야 한다)
TITLE = 13           # 확대 그림 맨 위 제목 줄의 높이 (FloorPlans.TITLE 과 같아야 한다)
FONT = 'C:/Windows/Fonts/gulim.ttc'

# 게임 지도가 낼 수 있는 색만 쓴다
WALL, SOLID, DOOR, PATH, ROOM = (53, 57, 72), (112, 112, 112), (216, 127, 51), (220, 217, 211), (255, 252, 245)
VOID, VOID2, STEP, LIFT, INK = (171, 171, 171), (140, 140, 140), (167, 167, 167), (102, 153, 216), (25, 25, 25)
KIND = {'': ROOM, '1': (247, 233, 163), '1T': (250, 238, 77), '2': (92, 219, 213), '2T': (79, 188, 183),
        '3': (160, 160, 255), '3T': (138, 138, 220), 'T': (164, 168, 184), 'WC': (199, 199, 199), 'P': PATH}

# 층: 바닥 블록의 Y, 건물 둘레 [x0, z0, x1, z1] 들, 이름을 따로 적는 방, 막힌 곳, 계단, 승강기
#   turn=True 는 그림을 180도 돌려 남쪽을 위로 둔다. plans.yml 에도 turned: true 를 적는다
#   방은 (이름, 종류, x, z) 로 그 칸이 든 방을 가리키거나, (이름, 종류, x0, z0, x1, z1) 로 네모를 직접 적는다
MAIN = [(266, 105, 335, 149), (236, 108, 335, 149)]
MAIN_STEP = [(270, 118, 274, 133), (326, 118, 330, 133)]
MAIN_LIFT = (332, 114, 334, 116)
NEW = [(130, 79, 187, 109), (187, 83, 204, 97), (187, 91, 210, 97), (199, 97, 210, 104)]
PORCH = [(187, 97, 198, 109)]
NEW_LIFT, LAB_LIFT = (203, 97, 206, 100), (297, 71, 300, 73)
LAB = [(226, 69, 301, 75), (226, 69, 296, 86), (229, 64, 239, 69)]
LAB_STEP = [(230, 65, 238, 68), (290, 77, 295, 85)]
WC = lambda who, *r: (who, 'WC') + r
FLOORS = {
    'main_1': dict(title='본관 1층', base=-35, mask=MAIN + [(335, 118, 346, 141)], step=MAIN_STEP, lift=MAIN_LIFT, solid=[(331, 108)],
                   rooms=[('등사실', '', 268, 110), ('중정', 'P', 297, 122, 313, 134), ('현관', 'P', 301, 141, 311, 148)]),
    'main_2': dict(title='본관 2층', base=-30, mask=MAIN, step=MAIN_STEP, lift=MAIN_LIFT, solid=[(331, 109), (240, 120), (258, 110), (258, 120)],
                   void=[(278, 120), (320, 120)], rooms=[('중정', 'V', 299, 122, 311, 134), WC('화장실', 288, 123, 296, 131)]),
    'main_3': dict(title='본관 3층', base=-25, mask=MAIN, step=MAIN_STEP + [(288, 118, 290, 123)], lift=MAIN_LIFT, solid=[(331, 109), (257, 142), (298, 111)],
                   void=[(278, 126), (300, 124), (319, 126)],
                   rooms=[('AI 융합실', '', 236, 108, 255, 129), ('진로활동실', '', 240, 132), ('위클래스', '', 240, 142),
                          ('중정', 'V', 298, 123, 312, 134), ('그룹토의실', '', 302, 108, 318, 114), WC('화장실', 288, 131, 296, 134)]),
    'main_4': dict(title='본관 4층', base=-20, mask=MAIN, step=[(270, 118, 274, 133), (326, 118, 330, 131), (288, 122, 298, 131)], lift=MAIN_LIFT,
                   solid=[(331, 109), (275, 135)],
                   rooms=[('면학실', '', 280, 110), ('면학실', '', 310, 110), ('면학실', '', 280, 145), ('면학실', '', 310, 145),
                          ('노트북실', '', 320, 136), WC('여자 WC', 306, 119, 312, 123), WC('남자 화장실', 318, 119, 325, 131)]),
    'new_1': dict(title='신관 1층', base=-46, mask=NEW + PORCH, step=[(131, 86, 137, 96), (200, 99, 208, 103)], lift=NEW_LIFT,
                  rooms=[('시청각실', '', 139, 80, 167, 108), ('로비', 'P', 170, 88, 186, 99), ('입학 관리부', 'T', 188, 98, 197, 107), ('현관', 'P', 176, 101, 186, 104),
                         WC('여자 WC', 190, 85, 193, 90), WC('남자 WC', 200, 85, 203, 90)]),
    'new_2': dict(title='신관 2층', base=-40, mask=NEW + PORCH, step=[(131, 86, 137, 96), (200, 99, 208, 103)], lift=NEW_LIFT,
                  rooms=[('3-4', '3', 139, 98, 149, 108), ('테라스', 'P', 188, 98, 197, 108), WC('여자 WC', 190, 85, 193, 90), WC('남자 WC', 200, 85, 203, 90)]),
    'new_3': dict(title='신관 3층', base=-35, mask=NEW, step=[(131, 80, 137, 92), (131, 104, 137, 108), (200, 99, 208, 103)], lift=NEW_LIFT,
                  rooms=[('융합C', '', 139, 98, 149, 108), WC('여자 WC', 190, 85, 193, 90), WC('남자 WC', 200, 85, 203, 90)]),
    'new_4': dict(title='신관 4층', base=-30, mask=[(130, 79, 187, 109), (187, 91, 210, 97), (199, 97, 210, 104)], step=[(131, 80, 137, 83), (131, 104, 137, 108), (200, 99, 208, 103)], lift=NEW_LIFT,
                  solid=[(133, 90)], rooms=[('체육관', '', 139, 86, 174, 103), ('샤워 실 (남)', 'WC', 175, 80, 179, 90), ('샤워 실 (여)', 'WC', 181, 80, 186, 90),
                                            ('체육기구실', '', 175, 98, 179, 108), ('화장실', 'WC', 181, 98, 186, 108)]),
    'lab_1': dict(title='실험동 1층', base=-30, mask=LAB, step=LAB_STEP, lift=LAB_LIFT, rooms=[WC('남자 화장실', 253, 77, 258, 84)]),
    'lab_2': dict(title='실험동 2층', base=-25, mask=LAB, step=LAB_STEP, lift=LAB_LIFT, rooms=[WC('여자 화장실', 255, 77, 258, 84)]),
    'lab_3': dict(title='실험동 3층', base=-20, mask=LAB, step=LAB_STEP, lift=LAB_LIFT, rooms=[WC('남자 화장실', 252, 77, 256, 84)]),
    'cafeteria': dict(title='식당', turn=True, base=-26, mask=[(378, 90, 415, 143)], step=[], lift=None,
                      rooms=[('식당', '', 378, 90, 406, 136), ('조리실', '', 408, 90, 414, 121), ('탁구장', '', 408, 123, 414, 136), ('현관', 'P', 378, 138, 414, 142)]),
}
# 이름표에 적힌 이름 -> (안내도에 적을 이름. 빈칸에서 줄을 바꾼다, 종류)
NAMES = {
    '다목적교실': ('다목적 교실', ''),
    '물리준비실': ('물리 준비실', ''), '지능형물리실': ('지능형 물리실', ''), '물리세미나실': ('물리 세미나실', ''), '생물세미나실': ('생물 세미나실', ''), '생물현미경실': ('생물 현미경실', ''),
    '수학실 (필즈실)': ('수학실 (필즈실)', ''), '수학실 (아벨실)': ('수학실 (아벨실)', ''), '수학연구실': ('수학 연구실', ''), '운영위원회실': ('운영 위원회실', ''),
    '무한상상실': ('무한 상상실', ''), '전자현미경실': ('전자 현미 경실', ''), '지혜의샘 (도서관)': ('지혜의샘 (도서관)', ''), '장애인 화장실': ('WC', 'WC'),
    '입학홍보실': ('입학 홍보실', ''), '보건실': ('보건실', 'T'), '교장실': ('교장실', 'T'), '행정실': ('행정실', 'T'), '본교무실': ('본교무실', 'T'),
    '여교사휴게실': ('여교사', ''), '남교사휴게실': ('남교사', ''), '지구과학실험실Ⅰ': ('지구과학 실험실Ⅰ', ''), '지구과학실험실Ⅱ': ('지구과학 실험실Ⅱ', ''),
    '지구과학준비실': ('지학 준비 실', ''), '지구과학연구실': ('지학 연구 실', 'T'), '편광현미경실': ('편광', ''), '암석박편실': ('암석', ''),
    '1학년교무실': ('1학년 교무실', '1T'), '2학년교무실': ('2학년 교무실', '2T'), '3학년교무실': ('3학년 교무실', '3T'), '스튜디오': ('', 'T'),
    '태봉관(큰방)': ('태봉관', '3'), '태봉관(작은 방)': ('태봉관', '3'), '입학관리부': ('입학 관리부', 'T'), '창의정보부': ('창의 정보부', 'T'),
    '초고속카메라실': ('초고 속카 메라 실', ''), '풍동실험실': ('풍동 실험 실', ''), '과제연구A': ('과제 연구 A', ''), '과제연구B': ('과제 연구 B', ''),
    '과제연구C': ('과제 연구 C', ''), '과제연구D': ('과제 연구 D', ''), '화학약품실': ('화학 약품 실', ''), '창의융합형화학 세미나실': ('창의 융합형 화학 세미나실', ''),
    '화학연구실': ('화학 연구 실', 'T'), '심화화학기기실': ('심화화학 기기실', ''), '과학교육부 물리연구실': ('과학 교육부', 'T'), '심화물리실험실': ('심화물리 실험실', ''),
    '생물약품실': ('생물 약품실', ''), '생물연구실': ('생물 연구 실', 'T'), '생물실험실 연구실': ('생물 실험실 연구실', ''), '생물실험실': ('생물 실험 실', ''),
}
SKIP = ('1F', '2F', '3F', '4F', '지혜의샘', 'AI융합실', 'AI 융합실', '진로활동실', '위클래스', '그룹토의실', '샤워실(남)', '샤워실(여)', '체육기구실', '화장실', '입학관리부', '남자화장실', '장애인화장실 (여)', '장애인화장실 (남)')


# ---------- 월드 읽기 ----------
FMT = {1: '>b', 2: '>h', 3: '>i', 4: '>q', 5: '>f', 6: '>d'}


def nbt(f, t):
    if t in FMT: return struct.unpack(FMT[t], f.read(struct.calcsize(FMT[t])))[0]
    if t == 8: return f.read(struct.unpack('>H', f.read(2))[0]).decode('utf8', 'replace')
    if t == 9:
        et, n = struct.unpack('>bi', f.read(5)); return [nbt(f, et) for _ in range(n)]
    if t == 10:
        d = {}
        while True:
            tt = f.read(1)[0]
            if not tt: return d
            k = nbt(f, 8); d[k] = nbt(f, tt)
    n, = struct.unpack('>i', f.read(4))
    return f.read(n) if t == 7 else np.frombuffer(f.read(n * (4 if t == 11 else 8)), '>i4' if t == 11 else '>u8')


def read_world(region, x0, y0, z0, x1, y1, z1):
    """-> 블록 번호 [y, z, x], 블록 이름 목록, 이름표 [(x, y, z, 글)]"""
    names = {'air': 0}; A = np.zeros((y1 - y0 + 1, z1 - z0 + 1, x1 - x0 + 1), np.uint16); signs = []
    for cx in range(x0 >> 4, (x1 >> 4) + 1):
        for cz in range(z0 >> 4, (z1 >> 4) + 1):
            with open(os.path.join(region, 'r.%d.%d.mca' % (cx >> 5, cz >> 5)), 'rb') as f:
                f.seek(((cx & 31) + (cz & 31) * 32) * 4); off = int.from_bytes(f.read(3), 'big')
                if not off: continue
                f.seek(off * 4096); n, kind = struct.unpack('>ib', f.read(5)); raw = zlib.decompress(f.read(n - 1)) if kind == 2 else f.read(n - 1)
            b = io.BytesIO(raw); b.read(3); c = nbt(b, 10)
            for e in c.get('block_entities', []):
                if 'sign' in e.get('id', '') and 'front_text' in e:
                    t = [m if isinstance(m, str) else m.get('text', '') or m.get('', '') for m in e['front_text']['messages']]
                    signs.append((e['x'], e['y'], e['z'], ' '.join(q for q in t if q).strip()))
            for s in c['sections']:
                y = s['Y'] * 16
                if 'block_states' not in s or y > y1 or y + 15 < y0: continue
                pal = np.array([names.setdefault(p['Name'][10:], len(names)) for p in s['block_states']['palette']], np.uint16)
                if len(pal) == 1: S = np.full((16, 16, 16), pal[0])
                else:
                    d = s['block_states']['data'].astype(np.uint64); bits = max(4, (len(pal) - 1).bit_length()); per = 64 // bits
                    ix = np.stack([(d >> np.uint64(bits * k)) & np.uint64((1 << bits) - 1) for k in range(per)], 1).reshape(-1)[:4096]
                    S = pal[ix.astype(np.int64)].reshape(16, 16, 16)
                a0, a1, b0, b1, c0, c1 = max(cx * 16, x0), min(cx * 16 + 15, x1), max(cz * 16, z0), min(cz * 16 + 15, z1), max(y, y0), min(y + 15, y1)
                A[c0 - y0:c1 - y0 + 1, b0 - z0:b1 - z0 + 1, a0 - x0:a1 - x0 + 1] = S[c0 - y:c1 - y + 1, b0 - cz * 16:b1 - cz * 16 + 1, a0 - cx * 16:a1 - cx * 16 + 1]
    return A, list(names), signs


# ---------- 한 층 ----------
THIN = ('torch', 'sign', 'button', 'lever', 'carpet', 'banner', 'fern', 'tulip', 'short_grass', 'item_frame', 'head', 'candle', 'potted', 'flower_pot', 'rail', 'ladder', 'vine', 'pressure')
FURNITURE = ('bookshelf', 'barrel', 'chest', 'stairs', 'slab', 'trapdoor', 'cauldron', 'loom', 'lectern', 'leaves', 'fence', 'cartography', 'composter', 'hay', 'copper_bulb', 'note_block', 'jukebox')


class Floor:
    def __init__(s, key, spec, world, origin, names, signs):
        s.key, s.spec = key, spec; m = spec['mask']; s.x0, s.z0 = min(r[0] for r in m), min(r[1] for r in m)
        s.w, s.d = max(r[2] for r in m) - s.x0 + 1, max(r[3] for r in m) - s.z0 + 1
        ox, oy, oz = origin; lay = lambda y: world[y - oy, s.z0 - oz:s.z0 - oz + s.d, s.x0 - ox:s.x0 - ox + s.w]
        is_ = lambda f: np.array([bool(f(n)) for n in names])
        air = is_(lambda n: n in ('air', 'cave_air', 'light')); door = is_(lambda n: n.endswith('_door'))
        wall = is_(lambda n: n not in ('air', 'cave_air', 'light', 'water', 'bubble_column', 'barrier') and not n.endswith('_door') and not n.endswith('_wall')
                   and ('lantern' not in n or n == 'sea_lantern') and not any(k in n for k in THIN + FURNITURE))
        f = spec['base']; a, b, c = lay(f + 1), lay(f + 2), lay(f + 3)
        s.inside = np.zeros((s.d, s.w), bool)
        for r in m: s.inside[r[1] - s.z0:r[3] - s.z0 + 1, r[0] - s.x0:r[2] - s.x0 + 1] = True
        s.door = door[b] & (door[a] | door[c]) & s.inside
        s.wall = wall[b] & wall[c] & ~s.door & s.inside
        s.void = air[lay(f)] & air[lay(f - 1)] & air[a] & s.inside
        s.lab, n = ndimage.label(~s.wall & ~s.door & s.inside)
        s.kind = {}; s.labels = []; s.solid = np.zeros_like(s.wall); s.size = np.bincount(s.lab.ravel(), minlength=n + 1)
        hall = int(np.argmax(s.size[1:])) + 1
        for x, z in spec.get('solid', []): s.solid |= s.lab == s.at(x, z)
        for x, z in spec.get('void', []): s.void |= s.lab == s.at(x, z)
        s.fill = np.full((s.d, s.w), -1); s.kinds = [PATH]; done = set(); byhand = {r[0].replace(' ', '') for r in spec['rooms']}
        for r in spec['rooms']:
            name, kind = r[:2]
            if len(r) == 4: cells = s.lab == s.at(r[2], r[3])
            else:
                cells = np.zeros_like(s.wall); cells[r[3] - s.z0:r[5] - s.z0 + 1, r[2] - s.x0:r[4] - s.x0 + 1] = True; cells &= ~s.wall & ~s.door
            s.room(cells, name, kind)
        for x, y, z, t in signs:
            if not t or t in SKIP or t in byhand or not f < y <= f + 4 or not (0 <= x - s.x0 < s.w and 0 <= z - s.z0 < s.d): continue
            i = s.behind(x - s.x0, z - s.z0)
            if i is None: print('  ! 문을 못 찾은 이름표', key, (x, y, z), t); continue
            if i in done or s.fill[s.lab == i].max() > 0: continue            # 위에서 직접 적은 방이면 그 이름을 쓴다
            done.add(i)
            if i == hall: print('  ! 복도와 뚫려 있는 방', key, (x, y, z), t); continue
            name, kind = NAMES.get(t, (t, 'WC' if '화장실' in t or '샤워' in t else t[0] if t[:2] in ('1-', '2-', '3-') else ''))
            s.room(s.lab == i, name.replace('화장실 ', '화장실'), kind)

    def turn(s):
        """180도 돌려 남쪽을 위로 (plans.yml 의 turned 와 같아야 한다)"""
        if s.spec['step'] or s.spec['lift'] or s.w * SCALE < 128: sys.exit(s.key + ': 계단·승강기가 있거나 폭이 32블록보다 좁은 층은 돌릴 수 없습니다')
        for a in ('inside', 'door', 'wall', 'void', 'solid', 'fill'): setattr(s, a, getattr(s, a)[::-1, ::-1].copy())
        s.labels = [(name, cells[::-1, ::-1].copy()) for name, cells in s.labels]

    def at(s, x, z):
        i = s.lab[z - s.z0, x - s.x0]
        if not i: sys.exit('%s: (%d, %d) 는 벽이라 방을 가리키지 못합니다' % (s.key, x, z))
        return i

    def room(s, cells, name, kind):
        if kind != 'V':
            s.kinds.append(KIND[kind]); s.void &= ~cells
            blob, n = ndimage.label(s.wall, np.ones((3, 3)))
            for i in range(1, n + 1):                               # 방 안에 따로 서 있는 기둥·전시대는 벽으로 그리지 않는다
                b = blob == i; ring = ndimage.binary_dilation(b, np.ones((3, 3))) & ~b
                if b.sum() <= 20 and cells[ring].all(): s.wall &= ~b; cells = cells | b
            s.fill[cells] = len(s.kinds) - 1
        if name: s.labels.append((name, cells))

    def behind(s, x, z):
        """이름표에서 가장 가까운 문의 건너편 방"""
        best = None
        for dz in range(-3, 4):
            for dx in range(-3, 4):
                i, j = z + dz, x + dx
                if 0 <= i < s.d and 0 <= j < s.w and s.door[i, j] and (best is None or abs(dx) + abs(dz) < best[0]): best = (abs(dx) + abs(dz), i, j)
        if best is None: return None
        _, i, j = best
        near = [int(s.lab[p, q]) for p, q in ((i + 1, j), (i - 1, j), (i, j + 1), (i, j - 1)) if 0 <= p < s.d and 0 <= q < s.w and s.lab[p, q]]
        near = [k for k in near if k != s.lab[z, x]] or near
        return min(near, key=lambda k: s.size[k]) if near else None

    def colors(s):
        """칸마다 색 (벽·문 포함, 글자 없음)"""
        im = np.array(s.kinds, np.uint8)[np.maximum(s.fill, 0)]
        zz, xx = np.mgrid[0:s.d, 0:s.w]
        im[s.void] = VOID; im[s.solid] = SOLID; im[s.wall] = WALL; im[s.door] = DOOR
        if s.spec['lift']:
            x0, z0, x1, z1 = s.spec['lift']; c = np.s_[z0 - s.z0:z1 - s.z0 + 1, x0 - s.x0:x1 - s.x0 + 1]; im[c] = LIFT
        return im

    def close(s):
        """한 블록 = SCALE 픽셀. 벽은 가는 선, 방 이름 포함"""
        k = SCALE; cell = s.colors(); W, H = s.w * k, s.d * k
        # 벽 칸은 옆 방 색으로 채운 뒤 가운데에 선을 긋는다
        base = cell.copy(); open_ = ~s.wall & ~s.door & s.inside
        idx = ndimage.distance_transform_edt(~open_, return_distances=False, return_indices=True); base = cell[idx[0], idx[1]]
        im = np.repeat(np.repeat(base, k, 0), k, 1)
        steps = np.zeros_like(s.wall)
        for x0, z0, x1, z1 in s.spec['step']:                      # 계단: 줄무늬
            steps[z0 - s.z0:z1 - s.z0 + 1, x0 - s.x0:x1 - s.x0 + 1] = True
            for z in range(z0 - s.z0, z1 - s.z0 + 1):
                for x in range(x0 - s.x0, x1 - s.x0 + 1):
                    if 0 <= x < s.w and 0 <= z < s.d and open_[z, x] and not s.solid[z, x]:
                        im[z * k:z * k + k, x * k:x * k + k] = PATH
                        if z1 - z0 >= x1 - x0: im[z * k + 1, x * k:x * k + k] = STEP; im[z * k + 3, x * k:x * k + k] = STEP
                        else: im[z * k:z * k + k, x * k + 1] = STEP; im[z * k:z * k + k, x * k + 3] = STEP
        v = np.repeat(np.repeat(s.void & open_ & ~steps, k, 0), k, 1); yy, xx = np.mgrid[0:H, 0:W]; im[v & ((xx + yy) % 6 == 0)] = VOID2
        wall = s.wall; a, b = k // 2 - 1, k // 2 + 1               # 선 두께 2
        thick = np.zeros_like(wall); q = wall[:-1, :-1] & wall[1:, :-1] & wall[:-1, 1:] & wall[1:, 1:]
        for i, j in ((0, 0), (0, 1), (1, 0), (1, 1)): thick[i:i + q.shape[0], j:j + q.shape[1]] |= q
        for z, x in zip(*np.where(wall | s.door)):
            c = WALL if wall[z, x] else DOOR; Z, X = z * k, x * k; g = wall | s.door
            r = x + 1 < s.w and g[z, x + 1]; l = x and g[z, x - 1]; d = z + 1 < s.d and g[z + 1, x]; u = z and g[z - 1, x]
            if not wall[z, x]:                                      # 문: 벽 방향으로 놓인 짧은 줄
                if l or r: im[Z + a:Z + b, X:X + k] = c
                else: im[Z:Z + k, X + a:X + b] = c
                continue
            im[Z + a:Z + b, X + a:X + b] = c
            if r: im[Z + a:Z + b, X + b:X + k] = c
            if l: im[Z + a:Z + b, X:X + a] = c
            if d: im[Z + b:Z + k, X + a:X + b] = c
            if u: im[Z:Z + a, X + a:X + b] = c
        for z, x in zip(*np.where(q)): im[z * k + a:z * k + k + b, x * k + a:x * k + k + b] = SOLID
        for z, x in zip(*np.where(thick)):                          # 두꺼운 벽 덩어리의 테두리
            Z, X = z * k, x * k
            for (dz, dx, sl) in ((-1, 0, np.s_[Z + a:Z + b, X:X + k]), (1, 0, np.s_[Z + a:Z + b, X:X + k]), (0, -1, np.s_[Z:Z + k, X + a:X + b]), (0, 1, np.s_[Z:Z + k, X + a:X + b])):
                p, r = z + dz, x + dx
                if not (0 <= p < s.d and 0 <= r < s.w) or not wall[p, r]: im[sl] = np.where((im[sl] == SOLID).all(-1, keepdims=True), WALL, im[sl])
        img = Image.fromarray(im); d = ImageDraw.Draw(img); d.fontmode = '1'
        for name, cells in s.labels: s.write(d, img, name, cells)
        if s.spec['lift']:
            x0, z0, x1, z1 = s.spec['lift']; x0, z0, x1, z1 = (x0 - s.x0) * k, (z0 - s.z0) * k, (x1 - s.x0 + 1) * k - 1, (z1 - s.z0 + 1) * k - 1
            d.rectangle((x0, z0, x1, z1), fill=LIFT, outline=WALL); ft = ImageFont.truetype(FONT, 9)
            bb = d.textbbox((0, 0), 'EL', font=ft); d.text(((x0 + x1 + 1 - bb[2] - bb[0]) // 2, (z0 + z1 + 1 - bb[3] - bb[1]) // 2), 'EL', font=ft, fill=(255, 255, 255))
        out = Image.new('RGBA', (max(W, 128), H + TITLE), (0, 0, 0, 0)); rgba = img.convert('RGBA')
        big = lambda c: np.repeat(np.repeat(c, k, 0), k, 1); inside = np.pad(big(s.inside), 1)
        line = (im == WALL).all(-1) | (im == DOOR).all(-1) | (im == SOLID).all(-1)
        inside &= ~(np.pad(big(s.wall | s.door) & ~line, 1) & (ndimage.distance_transform_cdt(inside, 'chessboard') <= a))
        rgba.putalpha(Image.fromarray((inside[1:-1, 1:-1] * 255).astype(np.uint8)))
        out.paste(rgba, (0, TITLE)); d = ImageDraw.Draw(out); d.fontmode = '1'
        d.rectangle((0, 0, 127, TITLE - 1), fill=WALL + (255,)); ft = ImageFont.truetype(FONT, 12)
        d.text(((128 - d.textlength(s.spec['title'], font=ft)) // 2, 0), s.spec['title'], font=ft, fill=(255, 255, 255, 255))
        return out

    def write(s, d, img, name, cells):
        k = SCALE; zz, xx = np.where(cells); x0, x1, z0, z1 = xx.min(), xx.max(), zz.min(), zz.max()
        w, h = (x1 - x0 + 1) * k, (z1 - z0 + 1) * k; words = name.split(' '); pick = None
        chars = name.replace(' ', ''); cut = lambda n: [chars[i:i + n] for i in range(0, len(chars), n)]
        cuts = [cut(n) for n in (4, 3, 2, 1)]
        tries = [([chars], 11), (words, 11), (words, 10)] + [(c, 11) for c in cuts] + [(c, 10) for c in cuts] + [(words, 9)] + [(c, 9) for c in cuts]
        for lines, size in tries:
            ft = ImageFont.truetype(FONT, size); wide = max(d.textlength(t, font=ft) for t in lines)
            step = next((p for p in (size + 1, size) if len(lines) * p - 1 <= h + 4), None)
            if step and wide <= w + (5 if len(lines) == 1 else 6): pick = (ft, size, lines, step); break
        if not pick: print('  ! 자리가 모자란 이름', s.key, name, (w, h)); return
        if size < 11: print('  작은 글씨', s.key, name, size, lines, '자리', w, 'x', h)
        ft, size, lines, step = pick; top = round((z0 + z1 + 1) * k / 2 - (len(lines) * step - 1) / 2) - 1; ink = Image.new('1', img.size); q = ImageDraw.Draw(ink); q.fontmode = '1'
        for i, t in enumerate(lines): q.text((round((x0 + x1 + 1) * k / 2 - d.textlength(t, font=ft) / 2 + .5), top + i * step), t, font=ft, fill=1)
        ink = np.array(ink); im = np.array(img); halo = ndimage.binary_dilation(ink, np.ones((3, 3))) & ((im == WALL).all(-1) | (im == DOOR).all(-1))
        im[halo] = s.kinds[max(s.fill[cells].max(), 0)]                  # 글자가 벽 선에 닿으면 그 자리의 선을 지운다
        im[ink] = INK; img.paste(Image.fromarray(im))

    def whole(s):
        """한 블록 = 한 픽셀. 웅크렸을 때 보는 층 전체"""
        out = Image.fromarray(s.colors()).convert('RGBA'); out.putalpha(Image.fromarray((s.inside * 255).astype(np.uint8))); return out


# ---------- 학교 실외 ----------
CAMPUS = (118, 26, 424, 194)
GRASS, PAVE, ROAD, FIELD, LINE, BRIDGE, EDGE, WATER_ = (127, 178, 56), (220, 217, 211), (167, 167, 167), (213, 201, 140), (255, 255, 255), (216, 127, 51), (153, 90, 36), (64, 64, 255)
BUILDINGS = {'new_wing': '신관', 'main': '본관', 'lab': '실험동', 'cafeteria': '식당', 'dormitory': '기숙사'}      # zones.yml 의 구역 ID
BRIDGES = [(211, 92, 262, 97), (260, 87, 264, 107), (290, 88, 341, 92), (336, 82, 341, 131), (342, 97, 366, 103), (342, 83, 348, 89), (336, 131, 376, 138)]
PLACES = [('운동장', 168, 148), ('주차장', 398, 172), ('SPAWN', 312, 167)]
PLANTS = ('leaves', 'log', 'air', 'light', 'lantern', 'fence', 'vine', 'chain', 'rod', 'bush', 'flower', 'grass', 'fern', 'sign', 'torch', 'tulip', 'petals', 'poppy', 'dandelion', 'bluet', 'daisy', 'allium', 'button', 'carpet')


def campus(region, zones):
    """실외 지도: 땅·길은 월드에서, 건물은 zones.yml 의 둘레로, 다리는 BRIDGES 로 그린다. -> (확대, 전체)"""
    x0, z0, x1, z1 = CAMPUS; A, names, _ = read_world(region, x0, -50, z0, x1, -5, z1); W, D = x1 - x0 + 1, z1 - z0 + 1
    see = np.array([n == 'grass_block' or not any(k in n for k in PLANTS) for n in names]); top = np.where(see[A], np.arange(A.shape[0])[:, None, None], 0).max(0)
    top = np.take_along_axis(A, top[None], 0)[0]
    kind = np.array([3 if n in ('lime_terracotta', 'green_terracotta', 'green_concrete', 'sandstone') else 2 if n.startswith('gray_concrete') or n in ('deepslate_tile_slab',) else 4 if n == 'water'
                     else 1 if n in ('stone_bricks', 'cracked_stone_bricks', 'stone_brick_slab', 'dirt_path', 'polished_andesite', 'smooth_stone', 'smooth_stone_slab', 'bricks', 'brick_slab', 'spruce_planks', 'white_concrete', 'polished_diorite')
                     else 0 for n in names])[top]
    vote = np.stack([ndimage.uniform_filter((kind == i).astype(float), 5) for i in range(5)]); kind = vote.argmax(0)      # 자잘한 점을 없앤다
    for i in (1, 2, 3, 4, 0):
        lab, n = ndimage.label(kind == i); size = np.bincount(lab.ravel()); small = (size < 60)[lab] & (kind == i); kind[small] = 0 if i else 1
    im = Image.fromarray(np.array([GRASS, PAVE, ROAD, FIELD, WATER_], np.uint8)[kind]); d = ImageDraw.Draw(im)
    at = lambda pts: [(x - x0, z - z0) for x, z in pts]
    d.rectangle((131 - x0, 116 - z0, 205 - x0, 178 - z0), fill=FIELD, outline=LINE)                                       # 축구장 선
    d.line(at([(168, 116), (168, 178)]), fill=LINE); d.ellipse((160 - x0, 139 - z0, 176 - x0, 155 - z0), outline=LINE)
    for r in BRIDGES: d.rectangle((r[0] - x0, r[1] - z0, r[2] - x0, r[3] - z0), fill=EDGE)
    for r in BRIDGES: d.rectangle((r[0] - x0 + 1, r[1] - z0 + 1, r[2] - x0 - 1, r[3] - z0 - 1), fill=BRIDGE)
    school = Image.new('L', im.size, 0); q = ImageDraw.Draw(school); labels = []
    for key, zone in zones.items():
        for poly in zone['polygons']:
            pts = [(x - x0, z - z0) for x, z in poly]
            if key in BUILDINGS or key == 'school_outside': q.polygon(pts, fill=255)
            if key in BUILDINGS:
                xs, zs = [p[0] for p in pts], [p[1] for p in pts]; d.polygon([(min(x, W), min(z, D)) for x, z in pts], fill=ROOM, outline=WALL)
                cx, cz = {'dormitory': (366 - x0, 47 - z0)}.get(key, ((min(xs) + max(xs)) / 2, (min(zs) + max(zs)) / 2)); labels.append((BUILDINGS[key], cx, cz))
    labels += [(t, x - x0, z - z0) for t, x, z in PLACES]; mask = np.array(school) > 0

    def finish(k, title):
        w, h = round(W * k), round(D * k); base = im if k == 1 else im.resize((w, h), Image.NEAREST); base = base.copy(); q = ImageDraw.Draw(base); q.fontmode = '1'; ft = ImageFont.truetype(FONT, 11)
        for t, x, z in labels:
            if k < 1 and t == '주차장': continue                                  # 전체 보기에서는 자리가 없다
            tw = q.textlength(t, font=ft); X, Z = min(max(round(x * k - tw / 2 + .5), 1), w - round(tw) - 4), round(z * k - 6) + (4 if k < 1 and t == 'SPAWN' else 0)
            for a in (-1, 0, 1):
                for b in (-1, 0, 1): q.text((X + a, Z + b), t, font=ft, fill=ROOM)
            q.text((X, Z), t, font=ft, fill=INK)
        rgba = base.convert('RGBA'); rgba.putalpha(Image.fromarray((mask * 255).astype(np.uint8)).resize((w, h), Image.NEAREST))
        if not title: return rgba
        out = Image.new('RGBA', (w, h + TITLE), (0, 0, 0, 0)); out.paste(rgba, (0, TITLE)); q = ImageDraw.Draw(out); q.fontmode = '1'; q.rectangle((0, 0, 127, TITLE - 1), fill=WALL + (255,)); ft = ImageFont.truetype(FONT, 12)
        q.text(((128 - q.textlength(title, font=ft)) // 2, 0), title, font=ft, fill=(255, 255, 255, 255)); return out
    return finish(1, '학교 실외'), finish(128 / W, None)


if __name__ == '__main__':
    if len(sys.argv) != 3: sys.exit('쓰는 법: python make_plans.py <서버의 region 폴더> <그림을 둘 폴더>')
    region, out = sys.argv[1:]; box = (125, -48, 60, 425, -10, 152)
    world, names, signs = read_world(region, *box); os.makedirs(out, exist_ok=True)
    for key, spec in FLOORS.items():
        fl = Floor(key, spec, world, box[:3], names, signs)
        if spec.get('turn'): fl.turn()
        fl.close().save(os.path.join(out, key + '.png'), optimize=True); fl.whole().save(os.path.join(out, key + '_all.png'), optimize=True)
        print('%-10s corner: [%d, %d]   %d x %d 블록, 이름 %d개' % (key, fl.x0, fl.z0, fl.w, fl.d, len(fl.labels)))
    near, far = campus(region, yaml.safe_load(open(os.path.join(out, '..', 'zones.yml'), encoding='utf-8'))['zones'])
    near.save(os.path.join(out, 'campus.png'), optimize=True); far.save(os.path.join(out, 'campus_all.png'), optimize=True)
    print('%-10s corner: [%d, %d]   %d x %d 블록' % ('campus', CAMPUS[0], CAMPUS[1], near.width, near.height - TITLE))
