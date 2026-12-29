"""곰솔제 TNT 전용 상인 두 명의 클래식 4px 스킨."""
from generate_skins import Skin


def build(dagyeong):
    colors = {
        # 피부, 홍조, 입, 눈
        's':'f3bf99','S':'ffd4ae','d':'de9e77','D':'ba745e','r':'f5a68e',
        'm':'bf6860','e':'3d2326','w':'fff5e8','g':'201c29','G':'565263',
        # 머리카락
        'x':'19151b','h':'272027','H':'383035','k':'574249','K':'715553',
        # 새하얀 운동화, 네이비 패딩
        'b':'2a334b','B':'3d4d68','v':'1c2236','V':'596981',
        'o':'f3eae2','O':'dad5d7','a':'aeaebe',
    }
    if dagyeong:
        colors.update(dict(s='f1bfaa',S='ffd2b5',d='d89d89',D='b77768',r='eea596',
                           x='1b1820',h='2a242c',H='413840',k='574c54',
                           j='d6c7b6',J='e9dfd0',q='b5a595',Q='998676',c='faf5ea',
                           z='f2f0f0',Z='cccdd6',u='888c9b',i='454557',
                           p='2d2a38',P='393848',t='1d1b29',T='514d60',
                           o='22212e',O='161622',a='4c4b5a',l='72616b',L='aa877a'))
    else:
        colors.update(dict(j='b57d80',J='d39897',q='965f64',Q='794951',c='e8b7b0',
                           p='808e9d',P='9da9b5',t='59697a',T='b8c3cb'))
    s=Skin({key:tuple(bytes.fromhex(code)) for key,code in colors.items()})

    def paint(part,face,rows):
        s.grid(part,face,rows.split())

    def sides(part,rows):
        paint(part,'right',rows)
        s.mirror_face(part,'right','left')

    def flat(part,face,ch):
        s.fill(part,face,lambda i,j,w,h: ch)

    # 두상과 얼굴. 안경 렌즈 자리에는 눈을 드러낸다.
    paint('head','top','hhHHHhhh hHHhhHHh HHhxxhHh hHhhhhhH hhhHhHHh HhhxhHhh hHHxhHHH hhHhhHhh')
    paint('head','bottom','xxxhhxxx xhhhhhxx xhhxxhhx xhDDDDhx xhDddDhx xddssddx ddsSSsdd ddsSSsdd')
    if dagyeong:
        paint('head','front','hhHhhhHh hHhddhHh hdsSSsdh dddSSddd swessews LrsSdsrL dssmmssd DdsSSsdD')
        paint('hat','front','hHHkhHHh HkH..hHh H......H .gG..Gg. g..GG..g .ll..ll. ........ ........')
        sides('head','hhhHHHHh HHHhhHhH hHHHHhhH hhhHhhhh xhxhdsdh xhxhdsDx xxhhxddd xxxxhhDD')
        sides('hat','hHHhhhHh HhhkkHHH HhHHhhHh h......G h...gggg h....... h....... x.......')
        paint('head','back','hHHhhHHh HhhHHhhH hHHhhHHh xhhHHhhx xHhxxhHx xhhhhhxx hxhhhhxh xxhxxhxx')
        paint('hat','back','hhhHHhhh HHh..hHH hH....Hh .h....h. ..hhhh.. .hHHHHh. .HkhhhH. .hhhxxh.')
    else:
        paint('head','front','hhHhhHHh hHhddhHh hhdSSsdh hhhsshhh hwessewh hrsSdsrh hssmmssh xdsSSsdx')
        paint('hat','front','hHHhkHHh Hkh..hHH Hh....ch h......H h......h x......h h......h h......h')
        sides('head','hhHHHHhh HhHhhHHH hHHhhHhH hhhHHhhh xhhHxhdh hHhhxdDh hHhxhhxh hhhxhhxx')
        sides('hat','hHhhHHHh HkkHHhhH HHhhhHHh h..h.H.H h..h.h.h hh.x.h.h hH.h.h.h hh.h...h')
        paint('head','back','hhHHHHhh hHHhhHhH hhHHhhHH xhhHHhhh hhxhHhhh hhxhhxHh hHhxhxhh hhxhhxhh')
        paint('hat','back','hhHhhHhh hHHkHHHH HHhhHhkH hh.Hh.hh h..hh..h h...h..h h.h.h..H h.H....h')
    paint('hat','top','hhhHHhhh hHhhhhHH HHhhhHHH HhHhxhxh hHhhxhhh HhhhxhHH hHHhhHkH hHHhhHHh')
    # 니트 또는 플리스 상의
    paint('body','top','qqqqqqqq jqDdddqj jjDssdjj qqddddqq')
    flat('body','bottom','Q')
    if dagyeong:
        paint('body','front','zziddiZz qzziiZzq jjqZZqjj JjjQJjjJ jJjqJjJj jjjqJjjj qqjqJjqq JjjqJjjJ jjqqJqjj jjqqJqjj qqqqJqqq QqqqJqqQ')
        paint('jacket','front','zz....zz ZJZ..ZJZ JJJ..JJJ qqQuJQqq ...zJ... ...uJ... .JJqJJJ. JjqqJqjJ JjqqJqjJ jjqqJqjj qQQqJQQq .jjQJjj.')
        paint('body','back','qqqqqqqq jjjjjjjj jjjJjjjj JjjjjJjj jjjJjjJj jJjjjjjj jjjjJjjj qjjjjjjq jjjjjJjj qjqjjjqj jqqqqqqj QqqqqqqQ')
        paint('jacket','back','ZzuuuuzZ zzzZZzzz ZzzzzzzZ .ZZzzzZ. ..uZZu.. ........ ........ ........ ........ ........ ...jj... jqqqqqqj')
        paint('jacket','top','zzzzzzzz zZ....Zz Z......Z z......z')
        sides('jacket','z..z ...J ...J ...q .... .... .... .qJJ .qJj .qjj .qqq ....')
    else:
        paint('body','front','xhDddDhx xhsssshx hhqqqqhh hHhjjhxh hhhjjhhx hHjjjjhh hjjjjjqh qjjJjjjq bjjjjJjj bvJjjjJj bbbqqqqq vvbbQqQq')
        paint('jacket','front','hh....hh hH....Hh hH....hh hhh..hxh xHh..hHh hH....hH hh....hh h......h B....... bB...... BbBjJjjj bbvB.q.q')
        paint('body','back','hhhxhhxh xhHhhHhh hhhxhxhh hHxhhhhh jhxhHhhx qhxhxhhj jhJhhhHj qjjjjjjq jjjjjJjj qJjjjjJq jqqqqqqj QqqqqqqQ')
        paint('jacket','back','hHhhxhHh hhhHhhHh hhhHhhxh hHhxhHhh .HhhHhxh .hxhHhh. .h.hhhH. ...hh.h. ....h... ........ .jJJjjj. .q.q.q.q')
        sides('jacket','h..h h..h ...h ...h ...h .... .... .... .... .... jjjj .q.q')
    sides('body','qqqq qjjq qjqj jjqj qjjj qjjj jjjq jjjq qjjj jqqq qqqq QqqQ')
    # 팔과 손
    arm='right_arm'
    sleeve='right_sleeve'
    for f in ['front','right','back','left']:
        paint(arm,f,'qjjq jJjj jjJj jjjq jJjj qjjj qjqj jqjj jJjj qqqq QqQq dssd' if dagyeong else 'qjjq jJjj jjjj qjJj jjjj jqjj jjJj qjjj jjjq qQqq dssd dssd')
        paint(sleeve,f,'zJjj Jj.. .jJ. ...j j... .jj. .qqq jjj. .jJj qqqq jqjq ....' if dagyeong else 'jJJj j... .... .j.. .... .... ..j. ...q Jjjj qjqj .... ....')
    paint(arm,'top','qjjq jjjj jJjj Jjjj')
    paint(arm,'bottom','DddD dssd dssd DddD')
    paint(sleeve,'top','jjjj Jjjj jjJj Jjjj')
    s.mirror(arm,'left_arm')
    s.mirror(sleeve,'left_sleeve')
    if not dagyeong:
        # 손에 걸친 감색 패딩
        for face in ('front','right','back','left'):
            paint(sleeve,face,'jJJj .... .... .... ..BV BBbb bbvv vbbb BbBb vvvb bbBb ..bB')
        paint(arm,'right','qjjq jJjj jjjj qjJj bbbb bbvb bvbb vbbb bbbb bbbv vbbv bbvb')
        paint(sleeve,'right','JJjj .... .... .... BBBV bbbb bvbb bbBB vvvb bBBb vbvb bbvv')
        paint(sleeve,'back','jjjj .... .... .... VBBB bbbB bvbv BBbb bbvv bbbB vbvv Bb..')
    # 바지와 신발
    leg='right_leg'
    pants='right_pants'
    paint(leg,'front','pttt pPpt pPPt pPpp pPpp Pppt ptpp pPpp tppt PpPt aooa OOOO')
    paint(leg,'back','tttt pppt pppp ptpp pppt pptt tptp pppt pptp pppp oooo OOOO')
    sides(leg,'tttt pptp pppt pptp pppt ptpp tptp pppt pppt pppp oooo OOOO')
    flat(leg,'top','t')
    flat(leg,'bottom','O')
    for face in ('right','front','left','back'):
        paint(pants,face,'qjjq .... .... .... .... .... .... .... .p.. pptp .ao. OOOO' if dagyeong else '.... .... .... .... .... .... .... .... .P.. pppt .oo. OOOO')
    s.mirror(leg,'left_leg')
    s.mirror(pants,'left_pants')
    if not dagyeong:
        paint(pants,'right','bbvb BbBB vbbb bvvb bBbb bbbv vbbB bbBb bvbv vbv. .oo. OOOO')
        paint(pants,'front','bBBb Bbv. bv.. bB.. bB.. vb.. Bb.. bb.. v... pptp .oo. OOOO')
        paint(pants,'back','..bB ..bv ..vb ..bB ..bb ..vb ..bb ...B ...b ...v .... OOOO')
        paint(leg,'right','bvbb bBbb bvbv bvbb bbbb bbbv bbvv bbvb bbbv vbvp oooo OOOO')
        paint(leg,'front','bbvb bbbt bvtp bbpp bvpp vbpt bbpp bvpp vppp PpPt aooa OOOO')
        paint(leg,'back','ttbb ppbb ppvv ptbb ppbv ppvv tpbb pppb pptb pppv oooo OOOO')
    return s.img
