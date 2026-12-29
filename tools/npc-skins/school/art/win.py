"""WIN 세 명. 64×64, 클래식 팔."""
from generate_skins import Skin, FACES, face_rect

NAMES = ['jo_hanbi','jeong_taeung','jeon_songhyeon']

def colors(chars, spec):
    return {ch:tuple(bytes.fromhex(h)) for ch,h in zip(chars, spec.split(), strict=True)}

def make(i):
    # 머리, 피부, 눈, 옷감, 바지, 신발
    palette = colors('xhkK',[
        '19151c 28232d 403742 5e535b',
        '1b171e 30252a 463637 64504a',
        '171926 272a37 3b3e4a 535560'][i])
    palette.update(colors('DdsS',[
        '85513f aa6b50 cb8965 e5a782',
        'a65d45 c98260 e9a478 f9bd91',
        'a46249 d68862 efaa7c ffc195'][i]))
    palette.update(colors('ewmrgu','30202a fff6e8 ae5d55 e69081 937366 c89c7d'))
    if i == 0:
        palette.update(colors('mr','874339 c6745c'))
    palette.update(colors('zqjJH',[
        '0e0f15 18191f 24262d 33363f 454853',
        '0c0d11 16171d 222329 303139 45474f',
        '101014 1b1c21 27282e 37383f 4e5056'][i]))
    palette.update(colors('abcv',[
        '88808b b7abb0 e6dbd7 fff5ed',
        '40291f 62432c 89613e ac8355',
        '555b67 727b89 a6b1bc d8dfe0'][i]))
    palette.update(colors('tTpP',[
        '28374e 3e5273 556f96 6e8bb0',
        '998f84 bfb4a3 e0d5c1 f7eedc',
        '676468 858387 a3a2a5 b9b8ba'][i]))
    palette.update(colors('oOyY',[
        '353744 676d80 a6acb7 dee1e5',
        '131423 272b35 494e58 818b92',
        '575561 a8a7ad d7d5d2 f7f5ed'][i]))
    s=Skin(palette)
    def paint(part,face,rows):
        s.grid(part,face,rows.split())
    def flat(part,face,c):
        s.fill(part,face,lambda x,y,w,h:c)
    def pair(part,rows):
        paint(part,'right',rows)
        s.mirror_face(part,'right','left')

    # 머리. 조한비는 긴 앞머리와 등에 내려오는 머리끝을 분리한다.
    face = [
        'hhhhhhhh hhxssxhh hxdSSdxh xhdssdhx xweSSewx xsrsdsrx hdsmmsdh xddssddx',
        'hhhhhhhh hhhddhhh hhdssdhh xhdssdhx dweSSewd sssSdsss dsrmmrsd Ddssssdd',
        'hhhhhhhh hhhhhhhh xhhdhdhh dhhSShhd sweSSews dssSdssd dsSmmsSd Ddssssdd'][i]
    front = [
        'hhkxxhkh hkk..hkk hk....hk kh....hk h......h x......h hk....hk kx....xh',
        'hhkkhhkh hkkh.hKk khkh.hKk hkx..hhk h......h x......x ........ ........',
        'hkhkhhkh hkKhhKkh hkh.h.hk hgg..ggx g..uu..g .uu..uu. ........ jq....qj'][i]
    paint('head','front',face)
    paint('hat','front',front)
    flat('head','top','h')
    flat('head','bottom','D')
    paint('hat','top',[
        'hhhkhhhh hkhhkkhh khhxhkkh hkhxhkhk hkhxxhkk hkkxxhkh hkKxxhkh hhkhxhkh',
        'hkhhhhxh hhhkkhxh hkhhkhhh hhkhkkhh hkKhxhkh hkhhxhKk hkkhxhkh hhkhhhkh',
        'hkhhhkhh hhkhhkhk kkhhkhhh hhhkKhkh hkkhhkhh kkhkhhkh hkhhkhkh hkhkhhkh'][i])
    if i==0:
        pair('head','hhhhhhhh xhhhhhhh hhhhhhxh hhhxhxhh hhxhhhhh xhhxhhxh hxhxhhxh hxhxhhxh')
        pair('hat','hhhhkhkh hkkkhkhk khhkKhkh hhkhkhhk hkhkhhkh xkhhkhxh hhhxkhhk khhkhkhx')
        paint('head','bottom','hhhhhhhh hxhhhxhh hhdDDdhh hxddddxh hxddsdxh hxddddxh hhxDDxhh hhxssxhh')
        paint('hat','back','hhhkkhhh hhkkhkhh hkhhkhkh khKkhhkh hkkhkkhh hkxhkhkh xhhhkxhk hhkhhhkh')
    else:
        pair('head','hhhhhhhh hkhhhhhh hhhkhhhh xhhhxxhh hxxddxhd hhdsSssd xhddssds ddssssdD')
        pair('hat',[
            '', 'hhkhhkhh hkkhkhkh khhkKkhh hkhhhhkh xhh...xh hhh....x hx...... x.......',
            'hkhkhhkh khhkkhkh hkkhhhhh xhh..... hx..gggg x....... qj...... jJjj....'][i])
        paint('hat','back',['',
            'hhkhhhhh hkkhkkhh hkhkhhkh kkhhkhkk hhhkhhhk xhkhhkhh h.hhhxh. ..x..x..',
            'hhkhhkhh hkhkkhkh hkkhhkkh xhhkhhhx hxhhhxh. .xh.x... jjJjjJjj JjJjjJjJ'][i])
    paint('head','back','hhhhhhhh hhhhhhhh hxhhhhxh hhhxhhhh hxhxhhxh xhhhhxhh '+('hxhxhhxh xhhxxhhx' if i==0 else 'dxhhhhxd ddxxxxdd'))

    # 몸통과 겉옷
    paint('body','front',[
        'qjddsDjq jjcsscjj jjvccvjj qjbccbjq Jjvccvjj jjvccvjq qqvccvqq jjbcvbjj qjjccjjq JjqvcjJj qjjcbjjq zqqzqjqz',
        'qjbddbjq jjazzajj jjazqajj jqazzjqj jJqzqjJj jqjzqjjq JjjzqjJj qjjzqjjq qqjzqjqq jjqzqqjq qjqzqqjq zqqzqqqz',
        'jJdDddJj qjjssjjq jqqzzqqj qjqqzjjq jjjjzjJj Jjjjzjjj qqjqzqqq qjjjzjjq JjjjzjJj jjjjzjjj qjjqzjjq zqqqzqqz'][i])
    paint('jacket','front',[
        'hkh..hkh khx..hKk hkk..xkh xhkh.hkx .hk..xh. .hx..hJ. Jqk..xqz .jb..zj. .Jq..jj. .qj..jq. zjq..jJz ..jqzj..',
        'bcv..vcc cvb..bcv .cb..bc. .ba..aY. ..b..j.. ...Y.... H.....J. ........ .q...z.. z..Y..q. ..j..j.. qzqzqzqq',
        'jJq..qJj qJJ..Jjq .qJaJjq. zqqzbqqz .Jj.aJj. Jj..q..J .q.zq.q. qzzqzqzq j..jq..j zq..q.qz qjj.qjjq zzqqzqzz'][i])
    flat('body','top','q')
    flat('body','bottom','z')
    pair('body','qjjq jqjj jjjj zqqz Jjjj jjqq qjqj zqqz jJjj jjjq qjjq zqqz')
    pair('jacket',['JjJj qjJJ .qj. zzzz .... .... .... zzzz .... .... .... qqqq',
                   'vccb bcba .... .... .... .... .... .... qqqq .... .... zqzq',
                   'qJjj jjjq .... zzzz .... .... .... zzzz .... .... .... zzzz'][i])
    paint('body','back','qjjjjjjq jJJjjJJj jjjJjjjj qqjjjjqq JjjjjjjJ jjJjjjjj qjjjjjjq qqqjjqqq jjjJJjjj jJjjjjJj jjjjjjjj qqqqqqqq')
    paint('jacket','back',[
        'khhhkhhk hhkxkhkh hhkhkhxh xhkkhkhh .hkhxhkx .xhkhhk. ..kh.xh. z.hxq.hz .jx...j. ........ ........ qqjjjjqq',
        'ccvvccvc bccccccb .abbbba. ........ qqqzzqqq .j....j. ........ ........ .......q j.....j. ........ qzqqqqzq',
        'JjJjjJjJ qjjjjjjq .qqqqqq. qzzqqzzq .jj..jj. ........ .q....q. qzzzzzzq J.J....J ........ q.....jq zzzqqzzz'][i])

    # 한쪽 소매와 손. 양쪽을 대칭으로 맞춘다.
    flat('right_arm','top','j')
    flat('right_arm','bottom','d')
    for side in ['front','back','left','right']:
        rows=['JJjj','Jjjq','jjjq','qqqq','jJjj','jjjq','qjjq','qqqq','jJjq','jqqz','dssd','sssd']
        if i==1:
            rows=['JJjq','Jjjq','Jjjq','Jjjz','qjjq','jqzz','jjjq','Jjjq','jjqz','zzzz','dssd','sssd']
        elif i==0:
            rows[10]='qqqz'
        if side=='left': rows=[r.replace('J','j').replace('j','q') for r in rows]
        if side=='right':rows[-1]='dssd'
        s.grid('right_arm',side,rows)
        paint('right_sleeve', side, [
            'Jjjq ..j. .... qzzq .j.. .... .... zqqz .J.. .q.. zqzq ....',
            'jJj. .j.. .... .... q... .j.. .zq. ...j .... zqzq .... ....',
            'jJjj .j.. .... zqqz .J.. .... .... zqqz jj.. qqzz .... ....'][i])
    paint('right_sleeve','top','jjjj jJJj JJjj Jjjj')
    s.mirror('right_arm','left_arm')
    s.mirror('right_sleeve','left_sleeve')
    if i==0:
        paint('right_sleeve','front','Jjhx ..kk ...h qzzh .j.. .... .... zqqz .J.. .q.. zqzq ....')
        paint('left_sleeve','front','hkjJ kh.. x... qzzq ..j. .... .... zqqz ..J. ..q. qzqz ....')
        paint('right_sleeve','back','xkjj hh.. h... hzzq xj.. .... .... zqqz ..J. ..q. qzqz ....')
        paint('left_sleeve','back','jjkh ..kh ...h qzzx .j.. .... .... zqqz .J.. .q.. zqzq ....')
    # 바지와 신발
    flat('right_leg','top','t')
    flat('right_leg','bottom','o')
    for side in ('front','back','right','left'):
        rows=['TTTt','pPpT','pppT','PppT','pppT','ppTp','TppT','pPpT','pTpt','TTtt','OyyO','oOOo']
        if side=='back':rows[:6]=['TppT','tTTt','ppTp','pPpp','pppT','pTpT']
        if side=='right':rows[:7]=['Tppt','TpTP','TpTp','TpTp','TppP','TpTp','TppT']
        if i==1:rows[-2:]=['OyOO','oooo']
        if i==2:
            rows = {
                'front': 'TTpt pPpT pPpT pppT pppT pPTp pTpT PppT ppPT TpTT YyyY OyyO',
                'right': 'pTTT ppTp PpTp ppTp pPTp pTpT pppT ppTp PTpp TTpp yyyy OyyO',
                'left': 'tTtt TTTp TTpp TTpT TppT TTTT tTTp TppT TppT tTTT yyyO OyyO',
                'back': 'tTTp tppp Tppp TppP Tppp pTTT TpPp Tppp TppP tTTT yyOO OyyO'
            }[side].split()
        s.grid('right_leg',side,rows)
        cuff = '.... .... .... .... .... .... .... .... .TT. TppT .... ....'
        if i==2: cuff = '.... .... .... .... .... .... .... .... .pp. TppT .... ....'
        paint('right_pants',side,cuff)
    paint('right_pants','front',['.... .... .... .... .... .... .... .... p... TppT OyYO yyyO','.... .... .... .... .... .... .... .... ...T pTpT .OO. ....','.... .... .... .... .... .... .... .... .pP. TpTT .YY. yyyy'][i])
    if i==0:
        paint('right_pants','front','qjjz jjJq qjjz zqqz jjjq jJj. qjj. zqz. q... TppT OyYO yyyO')
        paint('right_pants','right','jjJj jjjj qjjq zqqz jjjj jJjj qjjj zqqq qqj. Tppp .... yyyy')
        paint('right_pants','back','jjjq jjJj qjjq zqqz jjjj jJJj qjjq zqqz qjjq TTpT .... yyyO')
    s.mirror('right_leg','left_leg')
    s.mirror('right_pants','left_pants')
    if i==0:
        paint('left_pants','front','zjjq qJjj zjjq zqqz .jjj .jJj ..jj ..qz ...q TppT OYyO Oyyy')
        # 움직일 때 겉감 사이로 드러나는 밑면까지 외투 자락을 잇는다.
        for side in ('left','right'):
            for face in ('front','back',side):
                x,y,_,_=face_rect(side+'_pants',face)
                u,v,_,_=face_rect(side+'_leg',face)
                for dy in range(9):
                    for dx in range(4):
                        if s.img.getpixel((x+dx,y+dy))[3]:
                            s.img.putpixel((u+dx,v+dy),s.color('q' if dy%4 !=3 else 'z'))
    for part in ('head','body','right_arm','left_arm','right_leg','left_leg'):
        for face in FACES:
            x,y,w,h=face_rect(part,face)
            assert s.img.crop((x,y,x+w,y+h)).getchannel('A').getextrema()==(255,255)
    return s.img
