"""김승찬의 머플러와 배낭, 박영교 선생님의 폴로 셔츠와 손목시계."""
from generate_skins import Skin, face_rect



def make(colors):
    return Skin({k:tuple(bytes.fromhex(v)) for k,v in (p.split(':') for p in colors.split())})


def paint(s, part, **faces):
    for face, lines in faces.items():
        s.grid(part, face, lines.split())
    if 'right' in faces and 'left' not in faces:
        s.mirror_face(part,'right','left')


def legs(s, teacher=False):
    paint(s,'right_leg', top='PPPP PPPP PPPP PPPP', bottom='oooo oOoo oooo oooo',
          front='PppP pppP puup ppuP pppP pPPp uppP ppuP PppP ooOo oOOo oooo',
          right='PPpp Pppp pppp puup pupP Pppp ppPp ppup PPpp Poop oOOo oooo',
          left='PPPP PPPp Pppp pppp ppPP PPPP Pppp pppP PPPp Pooo oooo oooo',
          back='PPpP pppp Pppp Pppu pppp PppP PPpp pppp Pppp oooo oOOo oooo')
    if teacher:
        paint(s,'right_pants',front='.... .... .... .... .... .... .... .... puup .P.. .OO. TTTT',
              right='.... .... .... .... .... .... .... .... ppuu ...P ..OO TTTT',
              back='.... .... .... .... .... .... .... .... pppp .... .... TTTT')
    else:
        paint(s,'right_pants',front='.... .... .... .... .... .... .... .... puup .OO. wOOw wwww',
              right='.... .... .... .... .... .... .... .... ppuu .... OwOO wwww',
              back='.... .... .... .... .... .... .... .... pppp .... .OO. wwww')
    s.mirror('right_leg','left_leg')
    s.mirror('right_pants','left_pants')


def student():
    s=make("""
    x:11101a h:211f2a H:332d36 k:473d45 K:504854
    s:e8b090 S:f3c19c d:cf9074 D:ae6957 r:dc8c7e w:eee7de e:31232d m:ad5d55
    a:171b23 b:21262f c:30333e t:42454e z:0e1019 Z:83786d l:5e606a
    A:697b96 B:8c9fbb C:a8bad4 F:c1cfe3 n:4b5a72 E:98aac6
    p:253049 P:182033 u:313d57 o:181c24 O:474955
    """)
    paint(s,'head',
          front='hhhxxhhh hHHxhhhh hhhdxhhh hxdddxhh dweSSewd drsSSsrd dssmmsSd Ddssssdd',
          top='hhHhhhhh hHkhxhHH hHhhHHhh hhhhxhHh hHHxhHhh hhhhxhHh hhxhxhhh hhxxxhhh',
          bottom='xxxDDxxx xDDDDDDx DDDDDDDD DddddddD DdssssdD ddssssdd ddssssdd ddssssdd',
          right='hhhhhhhh hHHhhHhh hhhxhxhh hxhhhhhx xhhxdShd xxxhdDdS Dxxxdssd DDxddddd',
          back='hhhhhhHh HhHHhhhh hhHhhHhh hhhhHhhh hhxhxhxh xhhxhhxx xxxxxxxx DxDDxxDD')
    paint(s,'hat',
          front='hHhhhHHh HHHxhHKH hkH.Hhhh hH...xHh x....... ........ ........ CE....BC',
          top='hHHhHhhh HhkHHHhh HHHhxhHH hHhhhhhH hhHhhhHh HhhHhHhh hHhhxHHh hHhhhHHh',
          right='hhHhhhhh HhhHhHhH hhHHHkhh hhxHhhhx hhhx..xh .xx..... aa...... aabbbcBC',
          back='hHhhHhhH hhHhhkHh HhhHHHhH hHhhhhhh hhhxxhhh x.hhx.hx aax...aa abcbbbba')
    paint(s,'body',
          top='acaaaaac acDDDDca tcddddct bbAAAAbb', bottom='aaaaaaaa abbbbbba abbbbbba aaaaaaaa',
          front='acnnnnca abAAAAbb battZatb bzbaZazz bzbbZbzb babazzab azbbbaza aabaZbba bbbazaab bbbazbbb aaaaZaaa bbbbZbbb',
          right='aaaa abba abbz azab zzaa aaab abbb abcb bcba abbb aaaa abba',
          back='aabbbbaa cbaaaabc bbzzzzbb bzaaaazb baaaaaab baaaaaab abbbbbba baaaaaab baaaaaab aabbbbaa aaaaaaaa abbbbbba')
    # 목을 감는 머플러 자락과 양쪽 배낭끈.
    paint(s,'jacket',
          top='ctcbbctc tb....bt cB....Bc BCFCCCEB',
          front='CFCCEEBC BEBBCCFE tAABnBBC c.BFCACt a.CECABa t.BECACc aECBFCBa .B.CE.B. ..EC.... ...B.... ........ ........',
          right='bbEC abAB c..t a..c b..a a..t b..a .... .... .... .... ....',
          back='bcbbbbcb ctcttctc accbbcca acttttca acaaaalb acbbbbca abctttcb ataaaacb abtbbtba .aaaaaa. ........ ........')
    paint(s,'right_arm',top='bcbb ccbc bcct abbc',bottom='Dddd dssd dssd dddd',
          front='cbbc cbbb bbba cbba bbba babb abbb cbba bbba aaaa dssd dssd',
          right='bccc bbbc bbcb bcbb bbbb aaba bcbb ccbb bbba aaba dssd dssd',
          left='aaaa aaaa aaaa abba abba aaaa abba aaaa abba aaaa dddd dddd',
          back='bbbb abbc abbb abbb aabb baab abbc abbb abcb aaaa ddsd dssd')
    paint(s,'right_sleeve',top='.ccb bccc .cbc ....',
          front='b..t ..bc ...a ...c ...a ..c. .ba. .... bbbb abba .... ....',
          right='bccc .b.. .... .... .... ..b. .aa. .... bbbb abba .... ....',
          back='bc.. bb.. .b.. .... .... ...b ..aa .... bbbb abba .... ....')
    s.mirror('right_arm','left_arm')
    s.mirror('right_sleeve','left_sleeve')
    paint(s,'left_sleeve',front='t..b cb.. a... lc.. a... .c.. .ab. .... bbbb abba .... ....')
    legs(s)
    return s


def teacher():
    s=make("""
    x:161416 h:262225 H:393237 k:504646
    S:e5ac79 s:d99a68 d:bc7856 D:93543e r:c87d59 e:332422 m:904637 w:f2e1c8
    g:624633 G:946849 i:bb9163 L:ffdb91 f:5d4937 F:fff2de
    j:93364d J:ae4d61 q:782739 Q:571f2a v:c3707b b:612434
    p:25222a P:16151d u:34313b o:211a1d O:51413c T:3a3335
    """)
    paint(s,'head',
          front='hhhhhxhh hHHhhhhh hhxsdhhh dsSssssd dweSsewd drsSsSrd dssmmssd Ddssssdd',
          top='hhhhxhhh hHhhhhhh hhhHhhhh hxhhHHhh hHhHhhhh hhHHxhhh hHHxhHhh hhhxxhhh',
          bottom='xxDDDDxx xDDDDDDx DDDDDDDD DDddddDD DddddddD Ddssssdd ddssssdd ddssssdd',
          right='hhhhhhhh hhhHhHhh hhhhhhxh xhhhhhxh xhhdSdhh xxhdDdsd xxdssddd Dddddddd',
          back='hhhhhhhh hHhhhhHh hhhHhhhh hhxhxhxh hhhhxhhh xhhxhxhx xxxDxxDx DDDddDDD')
    paint(s,'hat',
          front='hHHhhHhh HkHhHHHh hh...hhH gGg..ggg G..gg..G .iG..Gi. ........ ........',
          top='hhhHHhhh hHHhhHHh HhHHhhhh hhhHHhHh hhhhHhhh hHHhhHHh hHHhHHhh hHHhhHhh',
          right='hHHhhhhh hhHHhhHH hhHhHhhh .hhxx..g ....gggG ........ ........ ........',
          back='hHHhhHHh hHhhhhHh hhhHHhhh x.hxh.hx ........ ........ ........ ........')
    paint(s,'body',
          top='jJqqqqJj JJdDDdJJ jJdssdJj JjjddjjJ', bottom='qqqqqqqq qjjjjjjq qjjjjjjq qqqqqqqq',
          front='jJqDDqJj JqjddjqJ jqQbqQqj jjqJqjjj jjjjqjjq qjjjJjjq qjjJJjjq qjjJjjjq qjJjjjjq jjjjjJjq jjjjjjjj qqqqqqqq',
          right='jJJj qjjj qjjq qjjq qjjq qjjq qjjq qjjq qjjj jjjj qjjq qqqq',
          back='jJqqqqJj JJJjjJJJ jjjjjjjj qjjjjjjq qjjjJjjq qjjjjjjq qjjjjjjq qjjjjjjq qjjJjjjq jjjjjjjj jjjjjjjj qqqqqqqq')
    paint(s,'jacket',
          top='..JJJJ.. .J....J. .J....J. .j....j.',
          front='.vJ..Jv. .Jj..jJ. .q.J..q. ...v.... ...j.... ...q.... ........ ........ ........ ........ jjjjjjjj ........',
          right='j... .... .... .... .... .... .... .... .... .... jjjj ....',
          back='.JJjjJJ. ..qqqq.. ........ ........ ........ ........ ........ ........ ........ ........ jjjjjjjj ........')
    paint(s,'right_arm',top='jJjj JJJJ jJJj jjjj',bottom='Dddd dssd dssd dddd',
          front='JJjj Jjjj jjjq jjjq qjjq dddd sssd sSsd sssd sssd dssd sssd',
          right='jJJJ jjJJ jjjj qjjj qjjq dddd dsss sSSs dsss dsss dssd dssd',
          left='jqqq jqqq qqqq qqqq QqqQ DddD dddd dddd dddd dddd dddd dddd',
          back='jjJJ jjjJ qjjj qjjj qjjq dddd dssd dsss dsss dsss dssd dssd')
    paint(s,'right_sleeve',front='J... j... .... jjjj qqqq .... .... .... .... .... .... ....',
          right='jJJJ ..jj .... Jjjj qqqq .... .... .... .... .... .... ....',
          back='...J ...j .... jjjj qqqq .... .... .... .... .... .... ....')
    s.mirror('right_arm','left_arm')
    s.mirror('right_sleeve','left_sleeve')
    # 왼손 금색 시계. 정면에서 시계줄과 테두리가 살짝 보인다.
    for face,watch in [('front','.... LGGL ...G'),('back','.... GLGG G...'),('left','.LL. GFFL .ff.'),('right','.... GGGG ....')]:
        x,y,_,_=face_rect("left_sleeve",face)
        for j,row in enumerate(watch.split(),8):
            for i,c in enumerate(row):
                if c != '.':
                    s.img.putpixel((x+i,y+j),s.color(c))
    legs(s,True)
    return s
