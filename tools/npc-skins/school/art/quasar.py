"""QUASAR의 백지훈과 정도윤."""
from generate_skins import Skin, FACES, flip



def draw(s, part, face, pattern):
    s.grid(part, face, pattern.split())


def both(s, part, pattern):
    draw(s, part, "right", pattern)
    s.mirror_face(part, "right", "left")


def block(s, part, color):
    for face in FACES:
        s.fill(part, face, lambda x, y, w, h: color)


def portrait(glasses):
    colors = {
        'x':'16161f','h':'242433','H':'363645','k':'504e5b',
        'S':'fbd0a9','s':'edb991','d':'d69a77','D':'ae6a52',
        'c':'e6a286','w':'fff3da','e':'35222a','b':'482c2b','m':'b56751',
        'g':'766262','G':'b38d76','v':'a88473',
        'W':'fff8e6','u':'e6e1d8','U':'bdbbc1','o':'898998','R':'dc5159',
    }
    if glasses:
        colors.update({'z':'222538','n':'2c324c','l':'3d4564','a':'4c557b','A':'626c94',
                       'P':'999284','p':'bcb6a8','t':'d1cbbd','T':'e2dccf',
                       'W':'fff8e8','u':'f2eadc','U':'dcd3c2','o':'b8afa1'})
    else:
        colors.update({'z':'131316','n':'222224','l':'323133','a':'434244','A':'59595b',
                       'P':'0c0d16','p':'151622','t':'1d1e2a','T':'2a2b38',
                       'k':'54474b','H':'392e32','h':'292329','x':'19161d',
                       's':'f1b78e','S':'ffcea6','d':'d8936c','c':'e79a79',
                       'Z':'ccc1ae','V':'adaba9','q':'cdcac6','i':'545051',
                       'j':'7e7b79','r':'f6f4ec','f':'dfdcda','B':'9e987f'})
    s = Skin({c:tuple(bytes.fromhex(rgb)) for c,rgb in colors.items()})
    block(s, "head", "h")
    draw(s,"head","bottom","DDddddDD DddddddD ddssssdd dssssssd dssssssd dssssssd ddssssdd DddssdDD")
    draw(s,"head","top","hhhHHhhh hhHHhHhh hHHhhHHh hhHhhHHh hHhhxhhH hHhxhHhH hhhxhHhh hhhxhhhh")
    both(s,"head","hhHhhhHh hHhhHHhh hhxhxhxh hxxhdhhs xhxsdhds xhhdDsds dxhddssd DddssssD")
    draw(s,"head","back","hhhhhhHh hHhHhHhh HhhHhhHh hhhxhxhh xhxhxhhx hxxhhxxx dxxhxxxd DddddddD")
    if glasses:
        draw(s,"head","front","hhhhhhhh hHhhHhhH hhhhhdhh xhdddhhx sweSSews csSSdSsc dssmmssd DdsSSsdD")
        draw(s,"hat","top","hhHhHhhh hHhHHHhh hhHHhhHh hHhkHhHh hHhHHhHh hhHHHhHh hHhHHHhh hhHhHHhh")
        draw(s,"hat","front","hhHhHHhh hHkHhHkH hHhh.HHh xgg.hggx g..gv..g .Gv..vG. ........ ........")
        both(s,"hat","hhHhhHHh hHhhHHHh HHhhHhHh hhhh..hh xhx..Gvg hh...... .x...... ........")
        draw(s,"hat","back","hhHhHhhh hHHhHHhH HHhhHhHH hhhHhhhH xhhhhhhh hxhxhxhx ..xx.h.. ........")
    else:
        draw(s,"head","front","hHhhhhhh hhxhhhdh hxdshdhh dbbSSbbd sweSSews csSSdSsc dscmmcsd DdsSSsdD")
        draw(s,"hat","top","hHHhHHhh hHhhhkHh hHhHHhHh hhxhHhhH hHhxhhHH HkhxhHhH HHhxhHkH hHhhhHHh")
        draw(s,"hat","front","hHhhhHHh HHh.HHkH hx..h.hx h......h ........ ........ ........ ........")
        both(s,"hat","hhHhhHhh hHHHhHHH hhHhhhhh hhh...xh xh...... h....... ........ ........")
        draw(s,"hat","back","hhHHhHHh hHhHhhHh hhhhhHHh hxhHHhhh .hhxhxh. ..h..x.. ........ ........")
    return s


def trousers(s, dark):
    block(s, 'right_leg', 'p')
    draw(s,'right_leg','front','pppP pttp ttTp ttTt ttTt tttt tttp tttp pttp tppP uWWu UUUo')
    draw(s,'right_leg','right','Pppp pptt ptTp pttp pttt ptpt pptp pttp pttp ppPp Uuuu oUUo')
    draw(s,'right_leg','left','PppP pppP pppP pptp ptpp tppP pppp pppt pppp PppP uuuU oUUo')
    draw(s,'right_leg','back','Pppp pttp ptTp tttt pttp ttpt pptt tttp tptp PppP UuUu oUUo')
    draw(s,'right_leg','bottom','oUUo oUUo oUoo oooo')
    draw(s,'right_pants','front','.... .... .t.. .T.. .... .... .... ..t. pttt tppt uWWu ....')
    draw(s,'right_pants','right','.... ..pt ..p. .... .... .... .... .... pptp pPpp UuUu ....')
    draw(s,'right_pants','back','.... .... .... .... .... .... .... .... ptpt ppPp Uuuu ....')
    draw(s,'right_pants','left','.... .... .... .... .... .... .... .... pppp PppP uuuU ....')
    if dark:
        draw(s,'right_pants','front','nnll znnn .... .T.. .... .... .... ..t. pttt tppt uWWu .R..')
        draw(s,'right_pants','right','nlll znzn .... .... .... .... .... .... pptp pPpp UuUu ....')
        draw(s,'right_pants','back','llnl nnnz .... .... .... .... .... .... ptpt ppPp Uuuu ....')
        draw(s,'right_pants','left','l... n... .... .... .... .... .... .... pppp PppP uuuU ....')
    s.mirror('right_leg','left_leg')
    s.mirror('right_pants','left_pants')
    if dark:
        draw(s,'left_pants','front','Bnll onnn .Z.. .j.. .... .... .... .... tptp tptt uWWu ..R.')
    else:
        draw(s,'left_pants','front','.... .... .... .... ..T. .... .... .... tptp tptt uWWu ....')


def sleeves(s, dark):
    block(s,'right_arm','l')
    draw(s,'right_arm','bottom','dddd dssd dssd ddDd')
    if dark:
        front='laal aaal llln nnnz aaal llln nnzn laal llln znnz lnln dsSd'
        edge='laal aaal lall nnnn alaa llll nnln laaa llll znnn nlnn dssd'
        outer='laal aaal lall .... aaAl llln .... laal llln .... nlnn ....'
        side='laal aAal lall .... alaa llll .... laaa llll .... nlnn ....'
    else:
        front='aaln aaal laal aall laan llan nlal alll nlla llnl nnnn dsSd'
        edge='lall aAaa aaAl alaa lall aala lall llaa laln alll nlnn dssd'
        outer='aaan aAal .aal ..ll ..a. ..a. ..al all. nlla llnl nnnn ....'
        side='lall aAaa aaAl alaa .al. aa.. lall llaa laln alll nlnn ....'
    for face, rows in [('front',front),('right',edge),('back',' '.join(flip(front.split()))),('left',edge)]:
        draw(s,'right_arm',face,rows)
    for face, rows in [('front',outer),('right',side),('back',' '.join(flip(outer.split()))),('left',side)]:
        draw(s,'right_sleeve',face,rows)
    draw(s,'right_sleeve','top','laal aaal aAal laal')
    s.mirror('right_arm','left_arm')
    s.mirror('right_sleeve','left_sleeve')


def make(dark):
    s = portrait(not dark)
    trousers(s, dark)
    sleeves(s, dark)
    block(s,'body','l')
    if not dark:
        draw(s,'body','front','alDdddla alnnnnla laaaaaal aaaaaaal laaaalla laaallaa llaalaal nlaaaall laalaaln nllallln nnnnnnnn nnllnlnn')
        draw(s,'body','back','alnnnnla laaaaaal aaaaaaaa laaaaaal llaaaall alllaaaa laalllal nlaalall nlaaalal lnllllln nnnnnnnn nnlnnlnn')
        both(s,'body','nlan nlan lall nlll llln lall nall nlll nlln nlln nnnn nlnn')
        draw(s,'jacket','front','al....la .lnnnnl. .aAllAa. ..a..... .....la. ....la.. ...la... .l..a..l l.allaln nllallln nnnnnnnn nnllnlnn')
        draw(s,'jacket','back','alnnnnla .aaaaaa. ..AAa... ........ .l...... .....aa. ..a..... .l....ll nlaaala. .nllllln nnnnnnnn nnlnnlnn')
        both(s,'jacket','nlan .la. .... .... .... .... .... .... nlln nlln nnnn nlnn')
        draw(s,'body','top','alnnnnla laDdddal laDdddal alDdddla')
    else:
        draw(s,'body','front','lqVddVql laquuqal llVqqVll nnUffUnn lVqiijVl lajqiial lViijill nnijqinn llVqqqll laqffVal llVqqVll nnVUUUnn')
        draw(s,'body','back','luUUUUul alUUUUla llaaaall nnnnnnnn laaaaaal llllllll nnnnnnnn aaalalaa llllllll nnnnnnnn laaaaaal llllllll')
        both(s,'body','llal llaa llll nnnn laal llll nnnn alal llll nnnn llaa llll')
        draw(s,'jacket','front','lq....ql aVf..fVA lnj..jnl .lr..ra. alr..rla llf..rll .nj..f.. al...jla lnA..nll .n...A.. nlo..Aan alZ..Bll')
        draw(s,'jacket','back','lVqffqVl aVqffqVa lVqqfqVl .jVqqVj. laVUUVal llnoonll ........ alaaalaa llalllll ........ lalalaal llnllnll')
        both(s,'jacket','laal aala llll .... llaa llll .... aall llll .... llal llll')
        draw(s,'body','top','lUUuuUUl lUddddUl lUddddUl llUddUll')
        draw(s,'jacket','top','lUUuuUUl aU....Ua lU....Ul lU....Ul')
    return s.img
