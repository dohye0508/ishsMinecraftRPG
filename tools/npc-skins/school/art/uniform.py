"""기존 64×64 스킨의 얼굴과 머리를 유지한 채 두 교복의 UV를 그린다."""
from generate_skins import Skin, face_rect

# 재킷, 파이핑, 셔츠, 넥타이, 교표, 단추, 바지, 구두와 체크 직물
fabric = dict(
    H='e2e7e1',L='d5dcd6',C='c4cec9',M='b6c2bf',S='a4b2b0',D='8d9d9d',R='738688',
    p='46585a',q='596d6b',w='fffff6',v='edf0e8',u='d6dedb',
    t='272b32',T='3c4248',r='545a5d',i='166562',j='2f8c80',k='79bc9e',b='3f4c4b',
    a='171921',c='1e212a',e='252932',f='303540',g='11141b',
    o='14161d',O='24272e',X='343840',B='090c10',W='f7f6ec',G='c2c7c7',
    P='262d32',N='1e2429',A='313b3f',Y='505957',F='71786a',K='545e56',Z='3b4343',
)
def grid(s,part,**sides):
    for side,rows in sides.items():
        s.grid(part,side,rows.split())

def coat(s):
    grid(s,'body',
        front='MCvddvCM CLwtTwLC CLvTtvLC CLptTpii CCMtTMkj LCLpqLMC CLCbSCMC CCCMSCCM MSSMSMSS CLLbSCCM MCCMSCCM SSMDDMSS',
        top='MCpqqpCM LpvddvpL LpvddvpL CLvwwvLC',
        right='SMCL SMCC SMCL SMCC SMCM DSMC DSSM DSSM SDSM SMCM SMCM DSSM',
        back='MCqqqqCM CLLCCLLC LCLCCLCL MCLCMCCM MCCCMCCM MCCMMCCM SCMMSCMM SMCCMCMS SCMMSMCS MCCMSCCM MCCMSCCM SSMRDMSM',
        bottom='DDDRRDDD DccggccD DacggcaD SSDppDSS')
    grid(s,'jacket',
        front='LpH..HpL Cqw..wqC CLp..pLC .Hq..qij .CL..Lki ..HpqLi. ...bS... ....S... LC..S.CL SS.b..SS .C.SMC.. CMDRRDMC',
        top='CSpqqpSC Cp....pC LC....CL Lq....qL',
        right='MCCL .ML. ...C .... .... ...M ..M. .... ...L S..S .M.. SSSM',
        back='CSpqqpSC .C....C. L......L C......M .C....C. ...M.... ....M... ...S.... ..M.M... .M..S.M. M..SD..M SSMRDMSS')
    for part in ['body','jacket']:
        s.mirror_face(part,'right','left')
    grid(s,'right_arm',
        front='MLLC CLCC CLCC MCCM MCCM MSCC CCLM MLMS CMCC SMMS vvvv dssd',
        right='MCLC CLCL CCLC MCCM SMCC SSMM MCLM CMCS MCCM SMMS uvvv dssd',
        left='MMSD MSDS SMSD SDSS SMSD SDMS SMMD SDSM MMSD SSSD vuuu dssd',
        back='CLMC CLCC MCCC MCCC CMMS CMSS LCCM MSLM CLMM SMMS vvvu dssd',
        top='MCCM CLLC CLHL CLLC',bottom='Dddd dssd dssd dssd')
    grid(s,'right_sleeve',
        front='MLHL CL.C C..M M... ...M .SMM .CC. M..S .LCM SMMS .... ....',
        right='CCLL .LC. C... .M.. ...M M.S. .CCM .M.. q.C. qMMS .... ....',
        back='CLMC C.LL ...L ...C M... CM.. .CCL MS.. C.M. SMMS .... ....',
        left='CMM. ...M .... .... .... .... .... .... .... SMSD .... ....',
        top='MCCC CLLC CLHL CLLC')
    for p in ('arm','sleeve'):
        s.mirror('right_'+p,'left_'+p)

def legs(s,skirt):
    if skirt:
        # 체크 무늬는 양쪽 다리가 만나는 지점과 옆면에서 이어진다.
        grid(s,'right_leg',
            front='PZNK YFYF PKPZ YFYF PZNK dddd sssd sssd dssd oooO WGGW OBBO',
            right='KNZP FYFY ZPKP FYFY KNZP dddd dssd dssd dssd ooOo OWGO BBBB',
            back='PZNK YFYF PKPZ YFYF PZNK dddd dssd dssd dssd oOOo OGOO BBBB',
            left='KNZP FYFY ZPKP FYFY KNZP dddd ddsd ddsd ddsd oooo OGGO BBBB',
            top='NPKP KYFY NPKA NPKP',bottom='BBBB BOOB BOOB BBBB')
        grid(s,'right_pants',
            front='PZNK YFYF PKPZ YFYF PZNK .... .... .... .... .... OWGO GWWG',
            right='KNZP FYFY ZPKP FYFY KNZP .... .... .... .... .... OGGW GGGG',
            back='PZNK YFYF PKPZ YFYF PZNK .... .... .... .... .... OGOO GGWW',
            left='KNZP FYFY ZPKP FYFY KNZP .... .... .... .... .... OGGO GGGG')
    else:
        grid(s,'right_leg',
            front='aaag cecg ceaa aeca ceaa ccca acaa aeca ceca caag OXXO oooB',
            right='agac aace acce acca acac acac caac acac aaca ccaa OOOX BBBo',
            back='gaaa aaec aaca aaca aaea aaac acae aeac aacc gaaa OOOO BBBB',
            left='aggg gaag aagg aagg gaga gaga agga gaag aaga gaga oOOO BBBB',
            top='gaaa acca acca gaaa',bottom='BBBB Booo Booo BBBB')
        grid(s,'right_pants',
            front='.... .... .... .... .... .... ..c. .... ce.a aacg .XXO ....',
            right='.... .... .... .... .... .... ..c. .... .ca. acaa ..OX ....',
            back='.... .... .... .... .... .... .... .... a.cc ggaa OOO. ....')
    for p in ('leg','pants'):
        s.mirror('right_'+p,'left_'+p)
    if not skirt:
        grid(s,'left_leg',front='gaaa gaec aacc aace aace caec acaa ccea acec gaac OXXO Booo')

def build(key,ref,skirt):
    x,y,_,_=face_rect('right_arm','bottom')
    colors={c:tuple(bytes.fromhex(v)) for c,v in fabric.items()}
    colors['d']=ref.getpixel((x,y+2))[:3]
    colors['s']=max([ref.getpixel((x+1,y+2))[:3],ref.getpixel((10,15))[:3],ref.getpixel((11,15))[:3]],key=sum)
    s=Skin(colors)
    s.img.paste(ref.crop((0,0,64,16)),(0,0))
    # 사복의 목도리와 올라온 패딩 깃만 걷어낸다.
    if key in ('kim_seungchan','jeon_songhyeon'):
        for f in ('front','back','right','left'):
            x,y,w,h=face_rect('hat',f)
            s.img.paste((0,0,0,0),(x,y+(7 if f=='front' else 6),x+w,y+h))
    coat(s)
    legs(s,skirt)
    if key == 'park_chaewon':
        # 머리카락만 그려 둔 겉 레이어를 교복 위에 겹친다.
        for face in ('front','back'):
            x,y,w,h=face_rect('jacket',face)
            hair=ref.crop((x,y,x+w,y+h))
            s.img.paste(hair,(x,y),hair)
    if key in ('park_serin','jo_hanbi'):
        # 긴 머리끝을 재킷의 양 어깨와 등에 잇고 가슴 교표는 드러낸다.
        for f in ('front','back'):
            x,y,w,h=face_rect('jacket',f)
            for j in range(9):
                for i in range(w):
                    p=ref.getpixel((x+i,y+j))
                    if p[3] and p[:3] in ({(39,32,39),(56,48,53),(25,21,27)} if key=='park_serin' else {(40,35,45),(64,55,66),(25,21,28),(94,83,91)}):
                        if f=='back' or (i in (0,1,6,7) and j<3) or (i in (0,1) and j<7) or (i==7 and j<5):
                            s.img.putpixel((x+i,y+j),p)
    return s.img
