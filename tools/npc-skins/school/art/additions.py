"""세 명의 머리와 손현준 선생님의 과잠을 클래식 스킨 격자에 그린다."""
from generate_skins import Skin

def draw(s, part, **sides):
    for side, rows in sides.items():
        s.grid(part,side,rows.split())
    if 'right' in sides and 'left' not in sides:
        s.mirror_face(part,'right','left')

def head(palette, face, fringe, crown, side, back):
    s=Skin({k:tuple(bytes.fromhex(v)) for k,v in (p.split(':') for p in palette.split())})
    draw(s,'head',
         front=face,
         top='hhHHhhhh xhhHhhHx hhhxhHHh hHhhxhhh hhhxhHhh HhhxhHhh hhhxhhHh hhhhhhxh',
         right='hhhhhhhh hhHhhhHh hhxhxhhh xhhhhhxh hxhhdsxh xxxhdDds Dxxxdssd DDxddddd',
         back='hhHhhHhh HhhHhhHh hhhhHhhh hhhxhhhh hxhhxhxh xhhxxhhx xxxhxxxx DxDDxxDD',
         bottom='xxxDDxxx xDDDDDDx DDDDDDDD DddddddD DdssssdD ddssssdd ddssssdd ddssssdd')
    draw(s,'hat',front=fringe,top=crown,right=side,back=back)
    draw(s,'right_arm',bottom='Dddd dssd dssd dssd')
    return s

def junwoo():
    # 가운데로 갈라진 앞머리와 두 귀를 따라 내려오는 긴 옆머리.
    return head("""
    x:181620 h:27242c H:393641 K:514b54
    D:b37159 d:ce9276 s:e6ae8d S:f3c19e e:32232b r:e59e88 m:ad6256 w:fff4e7
    """,
    'hhhxxhhh hhhdxhhh hhdsSdhh hdDssDdh hweSSewh drsSSsrd dssmmsSd Ddssssdd',
    'hHHxxHHh HKh..hKH KH....HH hhH...hh x......x ........ ........ ........',
    'hHHhhhhH HHhhHHhh hKHhhHHh HHHxxhHH hHHxxHKH HHhxxHHH HKhxxhHH hHHxxHHh',
    'hHHhhhhh HhhHHhHH HKHhHHKH hHHhhhhH hhhh..xh xhhx...x .xx..... ........',
    'hHHhhhHh HKHHhHKH HHhhHHhh hHHhhHHh hhhhhhxh xhxhhxhh .xx..xx. ........')

def chaewon():
    # 안경테 위에서 앞머리를 나누고 옆머리의 웨이브를 어깨까지 잇는다.
    s=head("""
    x:131019 h:221e28 H:37303d K:514852
    D:a56550 d:c68969 s:e4ab85 S:f5c09a r:df9273 e:2e1d21 m:994738 w:fff7ee
    g:615048 G:88766b l:d0b492
    """,
    'hhhhhhhh hhhhxdhh hhhdSdhh hddsdDdh hweSSewh hrsSSsrh hsmwwmsh xddssddx',
    'hHHHhhHh HKHh..KH Hhh..hHH hGG..GGx g..gg..g hgl..lgH H......h xh....Hx',
    'hhHHhHhh HhHhhHHh hHHxhHKh HKhHhhHH hHHHxhHh HhHhhHHK hHHHhhHH hHHHhhHh',
    'hHHhhHhh HhKhHHHH hhHKHhKH xhhHhhHh hHhhHGgg HKHhhxhH hHHxhHhH hhxhHHhx',
    'hHhhHHhh HHhKhHKh hHHhhHHh hhhHHhhh xhhHhhxh hHhhhHHh HKHxhHHH hHHhhxhH')
    draw(s,'head',
         right='hhhhhhhh hhHhhhHh hhxhxhhh xhhhhhxh hxhhdsxh xhhhdDhh hhhxhxhh xxhhxhxx',
         back='hhHhhHhh HhhHhhHh hhhhHhhh hhhxhhhh hxhhxhxh xhhxxhhx hxhHhhxh xhhhxhhx')
    draw(s,'jacket',
         front='hH....hx Hh....hH hx.....h xH...... .h...... hH...... x....... ........ ........ ........ ........ ........',
         back='xhhHHhhx hHhhHHxh HKHxhHhH hHhhxhHH xhhHHhhx .hHHhxHh .xhhHHh. ..xhh.x. ...x.... ........ ........ ........')
    return s

def teacher():
    s=head("""
    x:161622 h:252532 H:363847 K:4c5060
    D:aa624a d:c88263 s:df9c79 S:efb48e r:d68970 m:994f45 w:fff1dd e:35242b
    a:151522 b:20202e c:2b2c3d f:38384b v:454d59 V:697480 B:a09b8e
    u:202b45 n:293754 N:35496c M:42577b
    i:b0aba6 j:d7d2c9 k:eee9e0 W:fffaf1 L:686f51
    P:243245 p:334559 t:415970 T:536b80 O:10131c o:252731 q:434554
    """,
    'hhhhhhhh hhHxhhHh hhhdhhxh hDhdDhDh dweSSewd drsSSsrd dsDmmDsd Ddssssdd',
    'hhhHhhhh HKhHHKHH hHh.hhHh x.h..hxh .......x ........ ........ ........',
    'hHHhhhHh HHhhhHHh HhHHHHKh hhHhKHHH hHHhHhHH hHhhHhhH HHhHhHHh hhhHhhhh',
    'hHhhHhhH HHhHKHHh hHHHHhHK hhxhHhhH hhhx..xh .hh....x .x...... ........',
    'hhHHhhHh hHHhHHKh HHhhHhhH hhhHhhxh hhhxhhhh xhhhxhhx .xxhhxx. ...x....')
    draw(s,'body',
         front='bcvddvcb bcvnvvcb bbuNNubb bcuMNubb abnNNnba abnNNnba acnNNnba acnNNnbb bbuNMubb bbuNNubb abunnuba aauuuuaa',
         top='bbvvvvbb bcDDDDcb bvddddvb bcVddVcb',bottom='aaauuaaa abunnuba abuppuba aauuuuaa',
         right='abbb abbc abbc aabb abbc abbb aabb abbc abcc abbb aabb aaaa',
         back='bbvvvvbb bccbbccb ccbccbcc bbcbbcbc bbcbbcbb bbbcbbcb abbcbbba abbbbbba bccbbbcb bbbcccbb aabbbbaa aaaaaaaa')
    draw(s,'jacket',
         front='bfV..Vcb bkv..vbc bB...jW. bc...WbW bB...WbW bc...jWk ab...baW cB...cac ba....ab aB....bb ab....ba aa....aa',
         top='bckvvkcb bv....vb bk....vb bV....Vb',
         right='abbc b..b a..b ...a .... ...b ..ab .aca .ab. a..b abba aaaa',
         back='bckvvkcb .bc..cb. b......b c......c b......b ........ .......a .b....b. ..bcbb.. b......b abbbbbba aaaaaaaa')
    draw(s,'right_arm',
         top='jjjj jkkj kWWk jkkj',bottom='Dddd dssd dssd dssd',
         front='jkkj kWWk jkkk jkkj ikkj jjki iijk kkkj jjki abba kjjk dssd',
         right='jkkj kWWk jWkk jkkj jkjk jjik ijjk jkkk ijkj abba jkkj dssd',
         left='ijji ijji iiji iiji ijji ijii iiji ijji ijji aaaa ijji dssd',
         back='jkkj kWkk kkkj jkkj jkjj ijji jjkj jkkk ikjj abba jkkj dssd')
    draw(s,'right_sleeve',
         top='jkkj kWWk kWWk jkkj',
         front='jkkj kW.. k... j..j .k.. j..i .jjk k... jjki abba kjjk abba',
         right='jkkj k..k .... .... .j.. ..ij i..j jvjk ivvj abba kjjk abba',
         back='jkkj ..Wk ...k ...j ..k. ...j jji. ...k ijkj abba kjjk abba',
         left='jjjj .... .... .... .... .... .... .... .... aaaa ijji aaaa')
    for part in ('arm','sleeve'):
        s.mirror('right_'+part,'left_'+part)
    draw(s,'left_sleeve',left='jkkj k..k b.bb .b.b b.bb .LL. j..j k... jijk abba kjjk abba')
    draw(s,'right_leg',
         front='pptP tTtp tptp pttp pttp ptpp tttp pppP ptpp pppP oqqo OOOO',
         right='Pppt pttT pttp ptpp pptp pttp pppt ptpp pttp Pppp oooo OOOO',
         left='PPPP PppP pppP PppP ppPP pppP PppP ppPP pppP PPPP OooO OOOO',
         back='Pppp pttp ptpp pttp pppp pptp pppt pppt ptpp PppP oooo OOOO',
         top='PppP pttp pttp PppP',bottom='OOOO OooO OooO OOOO')
    draw(s,'right_pants',front='.... tT.. .... .... .... .... ..p. .... pt.p pppP .qqo jkkj',
         right='.... ..pt .... .... .... .... .... .... .ptp Pppp ..oo jjjk',
         back='.... ..p. .ptp .pp. .... .... .... .... .ppp PppP .oo. ijji')
    for part in ('leg','pants'):
        s.mirror('right_'+part,'left_'+part)
    return s
