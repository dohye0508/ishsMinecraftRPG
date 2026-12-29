"""학생회장 김규원과 LOGIC 배윤의 4px 팔 스킨. 사진 없이도 같은 PNG를 다시 만든다."""

from generate_skins import Skin, FACES


# 옷의 명암은 바깥 레이어를 꺼도 원래 모양과 색이 남도록 밑면에도 넣는다.
BASE = dict(
    x='16131c', h='24212b', H='34303a', k='4b4650', K='5d5660',
    S='ffceac', s='f1b792', d='d99677', D='ae6a55', r='e89a83',
    w='ffebe0', e='33212b', m='ab6357', g='594444', G='a67865', t='86614f',
    p='1a191f', P='26252d', u='34333b', q='101015',
    a='adabae', A='d7d5d2', b='8a8790', C='f6f4ee',
)
KIM = dict(
    z='111119', j='1e1f25', l='28292f', J='35363e', i='454652',
    f='f4efe6', F='d5cfc5', v='bdb8b2', V='847e79',
    o='eaeaf1', O='fffffe', n='b4b5c9', N='86869e',
)
BAE = dict(
    x='1b171e', h='2c252c', H='44393e', k='5a484d', K='755f5d',
    s='efb08c', S='ffcba8', d='d48b6d',
    z='102e27', j='1e4034', l='28533f', J='36654d', i='49775c',
    f='fef6df', F='e9dcc6', v='c8bcae', V='9f9392',
    L='fff1bf', Y='e9c477', y='956c38',
    o='827771', O='a4998b', n='665e5a', N='464343',
)


def draw(s, part, face, data):
    s.grid(part, face, data.split())


def head(s, kim):
    if kim:
        front = 'xhHHhhhh hHHhhHhh hxhxhHhh hhhshhhh dweSSewd drsSsSrd drsmmrsd Ddssssdd'
        fringe = 'hhHHHhHh hHkkHHhH HhHhxhHh h.h..hhx ........ ........ ........ ........'
        side = 'hhhHhhhh hhHHkhhh hHHhHhxH hhhhxxhh xhhxxxdh hhxxdsds hxxDddds xxDddddd'
        volume = 'hhHhhHHh HkHHHHkH HHHhHhhH hhxhhhxh .xhhx..h ...x.... ........ ........'
        back = 'hHhhhhHh HHHhHHHh hHhhHhHh xhhHhhhh hxhxhhxh xxhhxxhx hxDxxDxx xDddddDx'
        # 안경은 관자놀이까지 튀어나오게 두 겹으로 그린다.
        fringe = fringe.split()
        fringe[3:6] = ['hgt.hggx', 't..Gt..t', '.GG..GG.']
        fringe = ' '.join(fringe)
        volume = volume.replace('.xhhx..h', '.xhhgggt')
    else:
        front = 'hhHxhHhh hHhhHhHh hhhdsxhh xhdssdhh hweSsewh dssSdsrd dSsmmssd DdssSsdD'
        fringe = 'hhHxHHhh hHkxHkHh HkHx.HkH hHh..hHh x......x ........ ........ ........'
        side = 'hHhhhhHh HHhkHHHh hhHHhHHH hhhHhhhH xhhhxhxh hhhxdssh hxhhddds xhxxDddd'
        volume = 'hhHHHhHh hHHkHHhH HHkhHHHH hHhhxhHh xhhxx..h .hx....x xx...... ........'
        back = 'hhHHHhhh hHHhHHHh HhHHhHhh hhHhhxhh xhhhhhHh hxhhxhxh xxhxhhxx hxDxxDxh'
    draw(s, 'head', 'front', front)
    draw(s, 'hat', 'front', fringe)
    draw(s, 'head', 'right', side)
    draw(s, 'hat', 'right', volume)
    for part in ('head', 'hat'):
        s.mirror_face(part, 'right', 'left')
    draw(s, 'head', 'back', back)
    draw(s, 'hat', 'back', 'hhHHhhhH hHHkHHhH HHhHHkHh hHhxhHhh xh.hxhxh .x..h.x. ....x... ........')
    draw(s, 'head', 'bottom', 'xxDDDDxx xDddddDx DddddddD Ddssssdd ddssssdd ddssssdd ddsSsssd dssssssd')
    draw(s, 'head', 'top', 'hHhhHhhh hhHhhHhh hhHhhhHh hHhhxhhh hhxxhhHh hhhhhhHh hHhxhHhh hhhhxhHh')
    draw(s, 'hat', 'top', 'HHhhHhhh HhHHhHHh hHkhxHKH HkhhhHkH hHhxhHHh HhhxhHhH hHHxhHHh hhHhHhhh')


def torso(s, kim):
    if kim:
        front = 'lFfdDffl jFfvvfFj jFaAFAAj jvAafAFj zFfvFAfz lFAvfAFj jFAvfAFj jvAvfAvj zvaAfFvz jvFvfFvj jFFvFAFj zvaavavz'
        layer = 'Jff..ffJ JAf..fAJ lz.V..zl lz.f..zl zz....zz lj....jl lj....jl jj....jj zzF..Fzz lj....jl jz....zj z......z'
        back = 'llFFFFll lFFFFFvJ JFFAffFJ llFFFFll jjlFFljj lJllllJl llJllJll jllllllj zjjzzjjz ljjjjjjl jjlllljj zjzzzzjz'
        over = 'lFffffFl JfAAAAfJ lFAAAAFj .vFAAFv. ..vFFv.. lll..lll Jl....lJ lj....jl ........ ll....ll jj....jj z......z'
        side = 'jlFf zjlF zjjj zjjj zzzz jljl jjlj ljjl zzzz jjll jljj zjjz'
        cuff = 'JJFFffJJ JJFffFJJ ljFAAFjl jjfDDfjj'
    else:
        front = 'jlFdDFlj JjvaavjJ JljaajlJ lljaajll ljjAajjl ljjaajjJ jljabjlj jlvaavlj jlAaAalj jlaaAalj zjaaaajz zzAaaAzz'
        layer = 'jFj..jFj JjF..FjJ Jli..LYl llj..Ljl llA..YLl llj..ljl jli..jlj jlj..jlj jl....lj jA....lj Fz....zF jj....jj'
        back = 'jlFFFFlj lJjjjjJl JllJJllJ lJllllJl llJlllJl ljlllljl ljllJjll jjlJJljj jlljjllj jjjlljjj FjzzzzjF zzzzzzzz'
        over = 'jFjjjjFj ll....ll J......J l......l l......l ........ j......j j......j z......z j......j FFFFFFFF jjjjjjjj'
        side = 'JllJ ljjl jjjl jjjl jjlj jljj ljjl jjjj jljj ljjj FFFF jjjj'
        cuff = 'JlFFFFlJ JFjjjjFJ jFjddjFj jFjDDjFj'
    draw(s,'body','front',front)
    draw(s,'jacket','front',layer)
    draw(s,'body','back',back)
    draw(s,'jacket','back',over)
    draw(s,'body','right',side)
    s.mirror_face('body','right','left')
    draw(s,'body','top',cuff)
    draw(s,'body','bottom','zzzzzzzz zqqqqqqz zppppppz zjFFFFjz' if kim else 'zzzzzzzz zqqqqqqz zppppppz zjaaaajz')
    # 옆솔기와 밑단을 등판에 이어 준다.
    draw(s,'jacket','right','ljjl j..j l..l j..j .... ljjl lljl jjjj .... ljjl jjjj zjjz' if kim else 'JllJ l..l j..l j..l j..l j..j l..j j..j j..z j..j FFFF jjjj')
    s.mirror_face('jacket','right','left')


def arms(s, kim):
    if kim:
        front = 'JJll Jllj lljj jjlj zzzz ljll ljjj jjll zzzz lllj ddss Dssd'
        side = 'lJJJ JlJJ lJll jljj zjjz Jlll llJl jljj zzzz jllj ddss dssd'
        inner = 'jjjj jjjj zjjj jjjz zzzz jjjj jjlj jjjj zzzz jjjj ddss dssd'
        layer = 'iJJl Jl.j l..j jj.l .... l..l J..j jllj .... lllj .... ....'
        edge = 'lJiJ lJJl l..l jljj .... JllJ l..l jjlj .... jllj .... ....'
        top = 'ljll lJJl JJiJ JJll'
    else:
        front = 'fFFv ffFv FfFv FfFF FFvv vFFF ffFv FFfv vFFv jjjj FFFF dssd'
        side = 'Ffff ffFf fFff FFFf vvFF FFFv FffF ffFv FvFF jjjj FFFF dssd'
        inner = 'vvvF vFFF vFvF Fvvv vFFF vvFv FFvv vFFv vvvv jjjj FFFF dssd'
        layer = 'ffFv f..v F..v F..F vv.. .FFv F..v FF.. .F.v jjjj FFFF ....'
        edge = 'Ffff f..f F..F F..f vF.. ..Fv F..F F..f FvFF jjjj FFFF ....'
        top = 'FFFv FffF fffF fFFv'
    draw(s,'right_arm','front',front)
    draw(s,'right_arm','right',side)
    draw(s,'right_arm','left',inner)
    draw(s,'right_arm','top',top)
    draw(s,'right_arm','bottom','Dddd dssd dssd dssd')
    s.mirror_face('right_arm','front','back')
    draw(s,'right_sleeve','front',layer)
    draw(s,'right_sleeve','right',edge)
    draw(s,'right_sleeve','top',top)
    s.mirror_face('right_sleeve','front','back')
    draw(s,'right_sleeve','left','.... .... .... .... .... .... .... .... .... jjjj .... ....' if kim else '.... .... .... .... .... .... .... .... .... jjjj FFFF ....')
    for part in ('arm','sleeve'):
        s.mirror('right_'+part,'left_'+part)
    if not kim:
        draw(s,'left_sleeve','left','fffF fYYf yFLY fYyF ..Fv vF.. F..F f..F FFvF jjjj FFFF ....')


def legs(s, kim):
    for face,rows in {
        'front': 'ppqq pPpq PPpq pPpp pPpq pppq pPpq Pppq ppPp pppq oOOo nooo',
        'back': 'qppp ppPp qpPp qppp qpPp qppP qppp qppP ppPp qppp nooo Nnnn',
        'right': 'ppPp pPPp ppuP pPpP pPpp pppP Pppp pPPp pppP ppPp nooO Nnno',
        'left': 'qqqq pqqq ppqq pqqq pppq pqqp ppqp ppqq pqpq pppp noon nnnn',
        'top': 'ppqq pppq pppq ppqq', 'bottom':'NNNN NnnN NnnN NNNN'
    }.items():
        draw(s,'right_leg',face,rows)
    draw(s,'right_pants','front','.... .... .... .... .... .... .... .... p..p pPpq .OO. ....' if kim else '.... .... .... .... .... .... .... .... Pp.. ppPp oOOo nnnn')
    draw(s,'right_pants','right','.... .P.. pP.. .... .... .... .... .... .pp. pPpp .noo ....')
    draw(s,'right_pants','back','.... .... .... .... .... .... .... .... .ppp qppp .oon ....')
    for part in ('leg','pants'):
        s.mirror('right_'+part,'left_'+part)
    draw(s,'left_leg','front','qqpp qpPp qppP qpPp qpPp ppPp qppp qpPp ppPp pppp oOOo ooon')


def make(kim):
    palette={c:tuple(bytes.fromhex(v)) for c,v in (BASE | (KIM if kim else BAE)).items()}
    s=Skin(palette)
    for fn in (head, torso, arms, legs):
        fn(s,kim)
    return s.img
