"""공작실의 안욱현, 이도윤. 클래식 4픽셀 팔, 바깥 옷과 머리카락은 별도 레이어."""

from generate_skins import Skin, FACES, face_rect


BASE = {
    'x':'15141b', 'h':'25232a', 'H':'36323a', 'k':'4c4548',
    'S':'ffceaa', 's':'f2b68c', 'd':'da916b', 'D':'b66a50',
    'e':'39232a', 'w':'fff4de', 'b':'503632', 'm':'a9584b', 'r':'e59779',
    'W':'fffdf7', 'C':'efeff2', 'c':'d8dce8', 'f':'b4bdce',
    'B':'497cc1', 'A':'70addd', 'R':'d85669', 'P':'8b71b2',
    'J':'444554', 'j':'272938', 'q':'181924', 'z':'0f1018', 'K':'626474',
    'p':'b6bbc7', 'L':'cdd1db', 'l':'dfe1e3', 'a':'969cac', 'n':'757b8c',
    'G':'cfbfb6', 'g':'a48f8f', 'v':'77707c', 'u':'cd9f8b', 't':'423c3d', 'i':'d9d8d3',
}


def paint(skin, part, **faces):
    for face, pattern in faces.items():
        skin.grid(part, face, pattern.split())


def both(skin, part, side):
    skin.grid(part, "right", side.split())
    skin.mirror_face(part, 'right', 'left')


def hair(s, curls):
    paint(s, 'head',
          top='hhHhhhhx hHhHhhHh hhhHHhHh hHhkHHhH HhHHhhHH hHHhhHHh hhHxhHhh xhhxhhxh',
          bottom='xhhhhhxx hhhhxhhh xxdDDdhx hDddddDx dDdssdDd dddssddd Ddssssdd DddssddD',
          back='xhhhhhhx hhhhHHhh hhHHhHhh hHHhhHHh hhhHhhhh xhhhhxhx hxxhhxxx xxxxxxxx' if curls else
               'xhhhhhhx hhhhHHhh hhHHhHhh hHHhhHHh hhhhxhhh xxhxxhxx DxxxxxxD dDDxxDDd')
    both(s, 'head', 'xhhHhhhh hhHhhHhh hhhhxhhh xhhhhxhh xhxdddhx xxdsSdxs hhxdddDs hxxxDdds' if curls else
                    'xhhhhhHh hhHhhhHh xhhhhhhh xhxxhxhd xxhdddxs xxdsSdds Dxddddds dDDddssd')
    paint(s, 'hat', top='xhhhhhhx hHhHhhHh hHkHHhHh hhHHhHHh xhhHhhHh hHhhhHkh hHhxhHHh hhHhhhHh',
          back='xhHhhHhx xhHhkHHh hHHhhHhH hhhHhhhx hHxhHhhh hhhhhh.h .xhh.xh. h.x..x.x' if curls else
               'xhhhhhhx xhhHhHHh hHkhhhHh .HhhHhh. xh..h.hh ..x..... ........ ........')
    both(s,'hat', 'xhhHhhhh xhHhhHHh hhHkHhHh hHhhHhxh xhh..hhx hh.....h xhx...x. .x......' if curls else
                  'xhhHHhhh hhHhHkhh xhHHhHHh .hh.h.h. ..x..... ........ ........ ........')
    if curls:
        paint(s, 'head',front='hhHhhhhh HhHhhHhH hdsdddhh xbbdsbbh sweSSews dusSssud dssmmssd DdssssdD')
        paint(s, 'hat',top='xhhHxhhx hHhHhxHh xhkhHkHh hhHxhhHx HhxHkhhH hHhHhHkk hkhxhHhH hhHhHkhx',
              right='xhHHhHhh hhkhHkhH hxhhHxhh xhhHx.hh hHh....x xh.....h xhh..x.. h.x.....',
              left='xhhHHhhx hHkHxhHH xhhxHHkh Hx.hxhhx x....xHh h.....hh .x..hhh. ......x.')

        # 무테에 가까운 옅은 안경. 눈동자 위는 비워 둔다.
        paint(s, 'hat',front='hhHhHkhx hHkHxhHh Hh.xhh.x xgG.gxhH g..vg..g .gu..ug. ........ ........')
        for side in ('right', 'left'):
            x,y,w,h=face_rect('hat',side)
            for i,ch in enumerate('gvgg'):
                s.img.putpixel((x+(4+i if side=='right' else 3-i),y+4),s.color(ch))
    else:
        paint(s,'head',front='hhhhhhhh hhhddhhh hdsSSsdh dbbSSbbd sweSsews drsSsSrd dssmmssd Ddssssdd')
        paint(s,'hat',front='hHHhhHHh HHh..hHk hh....HH x......h ........ ........ ........ ........')


def trousers(s,short):
    if short:
        paint(s,'right_leg',top='pppa pLLp pppa aaaa',bottom='qqqq qjjq qjjq zqqz',
              front='qjjj qqqq lLLp lLlp LlLp lLip iLLp LLip sssd ddss jJJq fccc',
              back='aapp pLLp pLLp LpLp LLLp pLLp pLLp LLpp dssd dsdd jjJj fccf',
              right='paLq pLpq pLlL LLpl LLLp pLpl iLLp pLLL dssd dssd qjJJ fccc',
              left='appp appp papp ppap papa apap pppa aapp ddsd dddd qjjq ffcf')
        paint(s,'right_pants',right='.... .... .... .... .... .... ..pL LLLL .... .... .B.. .WW.',
              back='.... .... .... .... .... .... p... LLLp .... .... .... .WW.')
    else:
        paint(s,'right_leg',top='aaaa aapp appa aapp',bottom='zzzz zqqz zqqz zzzz',
              front='paap pLpa pLpa pppa paLn ppan pLpa pppa aLpa ppaa jJJj qqqz',
              right='aapp papL appp pLpp pppL aapp aLpp pppa apLp aapa qjjJ zqqq',
              back='aaap papa pppa pLpa papa papp pLpa aapa papa paaa qjjq zqqz',
              left='nnaa aaap anap anap paan paan anap apaa aana aann qjjq zqqz')
        paint(s,'right_pants',front='jq.l j.l. q.l. .... .... .... .... .... .Lp. appp .KJ. jjjq',
              right='jjjj jqjq qqqq .... .... .... .... .... .a.. appa ..jJ qjjj',
              back='jjjj qjjq qqqq .... .... .... .... .... .... aapp .... qjjq')
    s.mirror('right_leg','left_leg')
    s.mirror('right_pants','left_pants')
    if not short:
        paint(s,'left_pants',front='l.qj l..j .l.q .c.. .... .... .... .... .pL. pppa .JK. qjjj')


def summer(s):
    paint(s,'body',top='cccccccc cddDDddc cddssddc cccddccc',
          bottom='ffffffff fccccccf fccccccf ffffffff',
          front='ccDddDcc CWcddcWC CWWccWWC CWBBWcWC CcAWBWaC CWABAWRC cAWWBBRC cBcCWRcC qJJJJJJq jjjjjjJj qjjjJjjj qjjjjjjq',
          back='cccccccc CWCCCCWC CWWWWWWC CWCCWWWC CWWWWWWC CWWWCCWC cWCWWWWC cCWWWWCc CWCCWWWC CWWWWCWC cWCCCWWC cccccccc')
    both(s, 'body','fccf cCCc cWCc cWCc cCCc fCCc cCcC fCcC cCcc cCCc ccCc fccf')
    paint(s, 'jacket',
          front='.j...... .q...... .j...... .j...... .t...... .j...... .K..tt.. .j.q..q. qJtjjJKt jKJJJJtq jJjtjtjq jtjtjjJq',
          top='.j...... .q...... .j...... .q......',
          back='......j. ......q. ......j. ......q. ......j. ......q. ......j. ......q. ......q. .......j .......q ........',
          right='.... .... .... .... .... .... .... .... ...q ...j ..tq .qtq',
          left='.... .... .... .... .... .... .... .... q... j... tq.. qt..')
    paint(s,'right_arm',top='ccCC cCWW CWWW cCCW',bottom='Dddd dssd dssd Dddd',
          front='cCCC CWWW CWWC WWCW cccc dddd sSSs dSSd sSsd sSsd dssd dsdd',
          right='cccC cCWC CWWC CWCW cccc dddd sssS dsSs dssS ssSs dssd dddd',
          back='CCCC CWWC CCWW CWCC cccc dddd sSsd ssSd dssd sssd sssd dddd',
          left='fccc cfcc cCCc cccc ffff DDDD dsdd dssd Dssd dssd dsdd dddd')
    paint(s,'right_sleeve',front='cCC. C.WW W..C CC.. CCCC .... .... .... .... .... .... ....',
          right='.CCc CW.W W... ...C CCCC .... .... .... .... .... .... ....',
          back='.CCc CC.C ...C ...W cCCC .... .... .... .... .... .... ....')
    s.mirror('right_arm','left_arm')
    s.mirror('right_sleeve','left_sleeve')
    trousers(s,True)
    paint(s,'right_pants',front='qjtj zqqq .... .... .... .... i..l liLp .... .... .ff. ..WW')
    paint(s,'left_leg',front='tJJq zqLp pLLp pLLl pLiL LLiL pLil pLLL dssS ssdd qJJj cccf')
    paint(s,'left_pants',front='tJJq zq.. .... .... .... .... l..L pLli .... .... .ff. WW..')


def winter(s):
    paint(s,'body',top='qqjjjjqq jcdDDdcj jcddddcj jqccccqj',bottom='qqqqqqqq jjjjjjjj jjjjjjjj jjjjjjjj',
          front='jcDddDcj jcJddJcj jcKJJJcj jcJJJJcj jcJJJJcj jcJJjJcj jjJJJjjj jjJJJJjj jjJjJJqj jjjJJJqj qjJJJjqj qqjjjjqq',
          back='jjjjjjjj jJJJJJJj jjJJJJjj qjjjjjjq jjJjjJjj jjjjjjjj qqjjjjjq jjjjjjjj jqjjjjqj jjjjjjjj qjqjjqjq qqqqqqqq')
    both(s,'body','qjjq jJJj jjjj qjjj jjjq qjjq qjjj jjjq qjjj jqjq qjjj qqqq')
    paint(s,'jacket',top='JpLLLLpJ jL....Lj jC....Cj jC....Cj',
          front='jC....Cj jWC..CWj jWC..CWj jPC..CPL cWP..PWa jCW..WCL j.C..C.j jqC..Cqj jp....jj jq....cj jq.....j jp....qj',
          back='jLllllLj .LcCCcL. .pLccLp. .aLLLLp. ..appa.. ...aa... ........ ........ ........ ........ ........ qj....jq',
          right='p..j L..q p..j ...j ...q ...j ...q ...j ...j ...j ...j ...q',
          left='j..p q..L j..p j... q... j... q... j... j... j... j... q...')
    paint(s,'right_arm',top='jjjj jJJj jJJj jjjj',bottom='Dddd dssd dssd Dddd',
          front='jjqj Jjjq jjjq jjJj Jjjq jjqq qJJj jjqj Jjjq qjjj qqqq dssd',
          right='jjjj JjjJ jjJj qjjJ jjjq JJjj jjjq qjjJ jJJj jjqq qqqq dssd',
          back='jjjj qJjJ jjJj jjjJ qjjq qjjj jjJJ qjjj jJjj jjjq qqqq dssd',
          left='jjjq jjjq qjjq qqjj qjjq qjjq jjqq qjjq qjjq jjjq qqqq dssd')
    paint(s,'right_sleeve',front='jJjj J..j j... ...j ..q. .q.. ...j jJ.. ...q j... qjqq ....',
          right='jJJj j..J .Ka. pJKp KLpa .na. .... j... ..Jj q... qjjq ....',
          back='jjJj j..j ..q. .... .j.. ...q J... j... .q.. ..jj jjqq ....')
    s.mirror('right_arm','left_arm')
    s.mirror('right_sleeve','left_sleeve')
    paint(s,'left_sleeve',left='jJJj J..j .... .pp. .cc. .... .... ...j jJ.. ...q qjjq ....',
          front='jjJj j..J ...j Lp.. Kp.. La.. n... ..Jj q... ...j qqjq ....')
    trousers(s,False)


def designs():
    for key, clothes, skin in (
        ('an_ukhyeon', summer, {'s':'e8a479','d':'cb805d','S':'f6b68b','D':'ae654a','r':'df8968','J':'655e5b','j':'504949','q':'302c30','z':'242126','p':'bfbfc0','L':'d9d9d7','l':'e2e1de','B':'3d77b2','A':'88afd4','R':'cb6176'}),
        ('lee_doyun', winter, {'s':'efbaa1','S':'ffcfb1','d':'d18e73','r':'e69c88','m':'ac635a','h':'2a2429','H':'43383c','k':'605055'}),
    ):
        s = Skin({k:tuple(bytes.fromhex(hexcode)) for k,hexcode in (BASE|skin).items()})
        hair(s, clothes == winter)
        clothes(s)
        for part in ['head','body','left_arm','right_arm','left_leg','right_leg']:
            for face in FACES:
                x,y,w,h = face_rect(part,face)
                assert s.img.crop((x,y,x+w,y+h)).getchannel('A').getextrema() == (255,255)
        yield key, s.img
