"""김경민 선생님과 김일규 선생님. 클래식 4픽셀 팔을 쓰는 64×64 스킨."""
from generate_skins import Skin, FACES, face_rect

# 머리, 피부, 눈과 입, 상의, 하의, 신발, 가슴 자수와 반지
KEYS = 'xhHkK dsSDpr ewbm jJaQt uUvVz fFgGo RBY'.replace(' ', '')
KYUNG = """
151512 24231f 34322d 49443c 665f55
d49d7e efba9e ffd1b1 ba8165 e8a087 ca8c72
3a2725 f9efe2 6f4534 a96354
292927 353632 464742 1d1e1a 10110e
353945 434756 272c38 202330 575d67
2d2222 453632 1f191b 614a3c 171316
a53439 293346 d4b079
"""
IL = """
100f13 1b181d 2e272b 423538 5f4e4c
c88664 e0a17b f4b996 a96248 d98d73 bd7958
2d1b1c f5e6d8 58372c 8e473d
e8e0d6 f9f4e9 fffdf2 d2c8bc b6a79a
263043 33405a 1c2435 141929 43516b
302f37 43424b 201f28 55555e 100f16
b83b42 503342 d6af6f
"""

def paint(s, part, face, data):
    s.grid(part, face, data.split())

def head(s, il):
    h = lambda face, data: paint(s, 'head', face, data)
    cap = lambda face, data: paint(s, 'hat', face, data)
    h('bottom', 'xhhxxhhx xxdDDdxx dDddddDd ddsddssd dssssssd dssSSssd ddssssdd DddddddD')
    if il:
        h('front', 'hhHHHhhh HhHHhHHh xhdddhhx hbbsdbbh dwessewd pssSdssp dsdmmssd DddssddD')
        h('top', 'hhhhhHhh hHHHhHHh HHhHkHhh hHHkHHhh hhHhhHhH HhHhhHHh HhHHHhHH hhHHHhhh')
        h('right', 'hhHhHHhh hHHHHHhH hHhkhhHx hhHhxhxh xhhddshd hhxsdDsd xhDdDdss DdddddDd')
        h('back', 'hhhHHhhh hhHHHhHh HHhHHhhH hhhHhhHh xhhxhxhh hxxhxxhx xDxxDxDx DddddddD')
        cap('front','hHkHHhhh HhhHkkHh xh..hHkH h....xhh ........ ........ ........ ........')
        cap('right', 'hHHhhHhh hhHkHhHH hHhkHhhx hhhH.hhx .x....x. ........ ........ ........')
        cap('back', 'hhhHHhhh hHHhkHHh HHhHHhHH hhhHhhhH xhh.h.hh ..x...x. ........ ........')
        cap('top', 'hhhHHhhh hHHhhHhh hhHkHHhH hHhHkkHh HhhHHHkh HHkHHhhH hHHkkHhh hHkHHhhh')
    else:
        h('front', 'hhhxhHhh hHhddhHh hhdsSdhh hbbsSbbh xwessewx psSSdsSp dssmmssd DdsSSsdD')
        h('top', 'hhHHHhhh hHHhHHHh hHhhxHhH HHhxhhHH hHHxhHhh hhhxhHhH hHhxxHHh hhhxhHhh')
        h('right', 'hhhHhHhh hHHkHHhh HHkhhHHh hHHhxhHx xhhdsshx hhxsDssd xxDdDdds Dxdddddd')
        h('back', 'hHHhhHHh hhHHHHhh HHhHhHhH hhHhhhHh hhhxhxhh xhhhhhxh xxxxhhxx DDxDDxDD')
        cap('front','hHkxHkHh HkH..hKH kh....Hk H.....hH h......x ........ ........ ........')
        cap('right','hHHhHHhH hHkkHHhk HhHHhHHk hhh..hHH xh....hh .x....x. ........ ........')
        cap('back','hHHhhHHh HHHhHkHh HHhHHHhH hhHHhHHh xhhhhhxh .xh.xx.h ........ ........')
        cap('top','hHHhhHHh HkhHHHkH hHHhhHHh hHhxhHkH HhHxhhHH HkhxHkhh hHkxHkHh hHkxHkHh')
    for part in ('head','hat'):
        s.mirror_face(part,'right','left')

def clothes(s, il):
    b=lambda face,data:paint(s,'body',face,data)
    j=lambda face,data:paint(s,'jacket',face,data)
    b('top','jQddddQj jDdsdsDj jDdssdDj jjDddDjj')
    b('bottom','tQQQQQQt QtQQQQtQ tQtQQtQt tQQQQQQt')
    if il:
        b('front','jQDdddQj JjQddQjJ jJJQQJJj jJJJJJJj QjJJJJjj QjJJJJjQ jjJJJjjQ QjJJJJjj jJJJjjjQ jjQQjjJj QjjjJJjQ QQQjjQQQ')
        b('back','JjQttQjJ jJJjjJJj jJJJJJJj QjJJJJjQ QjJJJjjQ jjJJJJjj QjJJJJjQ jjJJJJjj jJJJjjQj QjjQQjjJ jJJjjJJj QQQjjQQQ')
        j('front','.j....j. ..Q..Q.. ...jj... ........ ......B. ........ ........ ........ .....jJ. Jj...JJj jjJJjjjj QjQjjQjQ')
        j('back','..QjjQ.. ........ ........ ........ ........ ........ ........ ........ ....jjJ. .JJj..jj jjJJjjjj QjQjjQjQ')
    else:
        b('front','jQDDddQj JtQsdQtJ jJtjtJJj jjJtQJjQ QjJtQjjQ QjJtQjjj jJJtQJjQ QjJtQJjQ QjjQQjJj jJjjjjjQ jjjjQjjj QQQjQQQQ')
        b('back','jjQQQQjj jaJJJJaj jJJJJJJj QjjJJjjQ QjjJJjjQ QJjJJjJQ jjJJjjJj QjjjjJJQ QjJJjjjQ JjjjjjjJ jjJjjJjj QQQjjQQQ')
        j('front','.t....t. .Qj..jQ. ..Q.jQ.. ...tj... ...QJ... ...tJ... ...Qj... ...Qj... ........ j.....J. jjjjJjjj QjQjjQjQ')
        j('back','.JJjjJJ. ..QQQQ.. ........ ........ ........ ........ ........ ........ ........ ....jJJ. jjjJJjjj QjQjjQjQ')
    b('right','QjJj QQjj QQQj tQQQ ttQQ tQtQ QQQj jQQj QQjQ QjQj jQjj QQQQ')
    j('right','.... .... .... .... .... .... .... .... .... .jj. jjjj QjQj')
    for part in ('body','jacket'):s.mirror_face(part,'right','left')

def limbs(s,il):
    a=lambda face,data:paint(s,'right_arm',face,data)
    sleeve=lambda face,data:paint(s,'right_sleeve',face,data)
    a('top','jjJj JJJj JaJJ JJJj')
    a('bottom','Dddd dsdd ddds dddD')
    a('front','JJJj jJJj jJJQ jJjQ JJjQ jjjQ jJjj QjjQ jJjj QQjQ dssd dssD')
    a('back','jJJJ QJJj QjJj QjjJ QjJj QjjQ jjJJ Qjjj jjJj QjQQ dssd Dssd')
    a('right','JJJJ jJaJ jJJj jJjJ JJjj jjjQ QjjJ JJjj jjJJ QQjQ dSss ddss')
    a('left','jjjj jjQQ QQQQ tQQt QQtt tQQQ QjQj jQQQ QjjQ QjQQ ddss dssd')
    sleeve('top','jjJj JJJj JaJJ JJJj')
    sleeve('front','JJJj JJj. Jj.. .... .... ..jQ jJj. J.jj jJJj QjjQ .... ....')
    sleeve('right','JJJJ JJaJ ..JJ .... .... Q.jj .jJ. jJj. jJJj QjjQ .... ....')
    sleeve('back','jJJJ .jJJ ..jJ .... .... jJ.. jjjJ .J.j jJJj QjjQ .... ....')
    sleeve('left','jjjj .j.. .... .... .... .... .... .... jjjj QQQQ .... ....')
    l=lambda face,data:paint(s,'right_leg',face,data)
    cuff=lambda face,data:paint(s,'right_pants',face,data)
    l('top','vuuv uuuu uvuv vuuv')
    l('bottom','gooo oggo oggo ooog')
    l('front','vuvV Uuuv uUuv uUuv UuuV uuUv vuuv uUuv vvuv vuvv fFFf gffg' if not il else 'vuvV Uuuv uUUv uUuv Uuuv uvUV vuuv uUuv vvuU VvvV fFFf goof')
    l('right','vvuv uuuu uvuu uuvu uuuv vuuu uvuu vuuv uvuu vvvv ffFg gfgg')
    l('left','Vvvv vuvv vvvv VvvV vvuv vvvv vVvv vvuv uvvv vvvv ggfg gggg')
    l('back','Vvuv vuUu vuvv vuuU vuuu Vvuv vvvU vuuU vuuv vuvv ffff gffg')
    # 슬리퍼 앞의 열린 부분과 뒤꿈치 쪽 양말. 정장 구두는 앞코에만 광택을 둔다.
    shoes = (('vuUv .... fGFf goog', 'Uuuv .... ..fF oooo', 'vuuU .... Ff.. oooo', 'vUuv .... .... oooo') if il else
             ('.... uuuv fGFf oggo', '.... uuuv fffF oggo', '.... vuuu Ffff oggo', '.... vuuu gffg oooo'))
    if il:
        for face in ('right', 'left', 'back'):
            x,y,w,h=face_rect('right_leg',face)
            for i in range(w):
                s.img.putpixel((x+i,y+9),s.color('VvvV'[i]))
                s.img.putpixel((x+i,y+10),s.color('gffg'[i]))
    for face, shoe in zip(('front', 'right', 'left', 'back'), shoes):
        cuff(face, '.... ' * 8 + shoe)
    cuff('bottom','gooo oggo oggo ooog')
    for part in ('arm','sleeve','leg','pants'):
        s.mirror('right_'+part,'left_'+part)
    if il:
        x,y,_,_=face_rect('left_arm','front')
        s.img.putpixel((x+1,y+11),s.color('Y'))

def make(il):
    colors=(IL if il else KYUNG).split()
    s=Skin({key: tuple(bytes.fromhex(value)) for key,value in zip(KEYS,colors,strict=True)})
    head(s,il)
    clothes(s,il)
    limbs(s,il)
    for part in ['head','body','right_arm','left_arm','right_leg','left_leg']:
        for face in FACES:
            x,y,w,h=face_rect(part,face)
            assert s.img.crop((x,y,x+w,y+h)).getchannel('A').getextrema()==(255,255)
    return s.img
