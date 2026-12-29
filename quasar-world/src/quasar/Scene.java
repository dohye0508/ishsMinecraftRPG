package quasar;

import java.util.Random;
import static java.lang.Math.*;

/** Immutable after construction. The origin is the middle of the entrance tile, looking south (+Z). */
public final class Scene {
    public static final int FLOOR = 100, CY = 110, CZ = 90, R = 34;
    static final int X0=-132, X1=132, Z0=-20, Z1=148, Y0=-52, Y1=275;
    static final int NX=X1-X0+1, NZ=Z1-Z0+1, NY=Y1-Y0+1;
    static final String[] TYPES = {
        "air", "black_concrete","black_wool","nether_bricks","red_nether_bricks",
        "magma_block","orange_concrete","shroomlight","glowstone","ochre_froglight",
        "pearlescent_froglight","sea_lantern","light_blue_stained_glass","blue_ice",
        "blue_stained_glass","purple_stained_glass","crying_obsidian","amethyst_block",
        "tinted_glass","glass","white_stained_glass","light_gray_stained_glass",
        "polished_deepslate","deepslate_tiles","polished_blackstone","smooth_basalt",
        "polished_andesite","stone_bricks","polished_tuff","chiseled_tuff_bricks",
        "gray_concrete","iron_block","waxed_cut_copper","waxed_exposed_cut_copper",
        "waxed_oxidized_copper","gold_block","iron_bars","water_cauldron[level=3]",
        "lantern","lodestone","end_rod","copper_grate","obsidian","smooth_quartz",
        "red_stained_glass","orange_stained_glass","yellow_stained_glass","purple_concrete",
        "waxed_chiseled_copper","polished_blackstone_bricks","gray_stained_glass",
        "light_blue_concrete","blue_concrete","gilded_blackstone","light[level=11]",
        "redstone_lamp[lit=true]", "polished_blackstone_slab[type=bottom]", "chain[axis=y]",
        "iron_trapdoor[half=top,open=false]", "light[level=7]", "soul_lantern"
    };
    static final int AIR=0,BLACK=1,WOOL=2,ASH=3,EMBER=4,MAGMA=5,ORANGE=6,FIRE=7,GLOW=8,
        GOLDLIGHT=9,WHITE=10,ICE=11,SKY=12,FROST=13,BLUE=14,PURPLE=15,CRY=16,AMETHYST=17,
        TINT=18,GLASS=19,PEARL=20,SMOKE=21,SLATE=22,TILE=23,ONYX=24,BASALT=25,ANDESITE=26,
        BRICK=27,TUFF=28,CARVED=29,GRAY=30,IRON=31,COPPER=32,PATINA=33,OXIDE=34,GOLD=35,
        RAIL=36,BUCKET=37,LAMP=38,LODE=39,ROD=40,GRATE=41,OBSIDIAN=42,QUARTZ=43,RED=44,
        AMBER=45,YELLOW=46,VIOLET=47,TRIM=48,BLACKBRICK=49,DUSK=50,CYAN=51,INDIGO=52,
        GILT=53,LIT=54,BULB=55,SLAB=56,CHAIN=57,HATCH=58,DIM=59,SOUL=60;
    private final byte[] blocks = new byte[NX*NY*NZ];
    private final Random random = new Random(2117);
    private static final double TILT=.197, C=cos(TILT), S=sin(TILT);
    private static final int[] HEAT = {ASH,EMBER,MAGMA,ORANGE,FIRE,GLOW,GOLDLIGHT,WHITE};
    static int index(int x,int y,int z) { return ((z-Z0)*NX+x-X0)*NY+y-Y0; }
    static boolean inside(int x,int y,int z) {
        return x>=X0 && x<=X1 && z>=Z0 && z<=Z1 && y>=Y0 && y<=Y1;
    }
    public int get(int x,int y,int z) { return inside(x,y,z) ? blocks[index(x,y,z)]&255 : 0; }
    private void set(int x,int y,int z,int n) {
        if (!inside(x,y,z)) throw new IllegalArgumentException(x+" "+y+" "+z);
        blocks[index(x,y,z)]=(byte)n;
    }
    private void fill(int x,int y,int z,int ex,int ey,int ez,int n) {
        for(int a=x;a<=ex;a++) for(int b=z;b<=ez;b++)
            java.util.Arrays.fill(blocks,index(a,y,b),index(a,ey,b)+1,(byte)n);
    }
    private static int rn(double d) { return (int)round(d); }
    private double rnd() { return random.nextDouble(); }
    private int heat(double v) { return HEAT[max(0,min(7,rn(v)))]; }
    public int count() { int n=0; for(byte b:blocks) if(b!=0)n++; return n; }
    public Scene() {
        sky();
        jets();
        shadow();
        arcs();
        disk();
        jetLight();
        observatory();
    }

    private void sky() {
        // Isolated stars on a shell; the stars are blocks, so they are present even with particles off.
        for(int i=0;i<1950;i++) {
            double a=rnd()*2*PI, h=rnd()*2-1;
            double dist=104+rnd()*27, flat=sqrt(1-h*h);
            int x=rn(flat*cos(a)*dist), z=rn(flat*sin(a)*dist), y=rn(108+h*dist);
            if(z<0 || (abs(x)<64 && z<85 && abs(y-CY)<85)) continue;
            double k=rnd();
            set(x,y,z,k<.13?ICE:k<.23?WHITE:k<.285?GOLDLIGHT:k<.57?FROST:k<.77?AMETHYST:CRY);
        }
    }

    private void shadow() {
        // Closed shell, at least two voxels thick. Keeping the middle empty avoids large solid chunks.
        for(int z=-R;z<=R;z++) for(int x=-R;x<=R;x++) for(int y=-R;y<=R;y++) {
            double r2=x*x+y*y+z*z;
            if(r2 <= (R+.4)*(R+.4) && r2>=(R-2.2)*(R-2.2)) set(x,CY+y,CZ+z,BLACK);
        }
    }

    private void jets() {
        for (int side:new int[]{-1,1}) {
            for(int h=25;h<=151;h++) {
                double k=(h-25)/126., radius=2.4+9*k, spread=radius*2.05;
                double axis=1.6*sin(k*6)*side + h*.041*side;
                for(int x=-rn(spread);x<=rn(spread);x++) for(int z=-rn(spread);z<=rn(spread);z++) {
                    double d=hypot(x,z)/radius;
                    double streak=sin(.04*h+atan2(x,z)*7+5*d)+sin(.028*h+3*x-2*z);
                    if(d>1.9 || (d>.9 && streak<(.4+(d-.9)*1.4)) || (d>.55 && rnd()<k*.36))continue;
                    double energy=1.03-d+.078*streak+.09*rnd()-.27*k;
                    int id=energy>.8?WHITE:energy>.58?ICE:energy>.44?SKY:energy>.25?FROST:
                        energy>.02?BLUE:energy>-.20?PURPLE:rnd()<.75?BLUE:AMETHYST;
                    if(abs(x)<=1 && z==-rn(radius*1.55))id=abs(x)==0?WHITE:ICE;
                    set(x+rn(axis),CY+side*h,CZ+z,id);
                }
                set(rn(axis),CY+side*h,CZ-rn(radius*1.68),ICE);
            }
            // Helical plasma filaments running around the poles.
            for(int a=0;a<26;a++) {
                double offset=rnd()*2*PI, turn=.005+rnd()*.012, width=.8+1.7*rnd();
                for(int h=33;h<=143;h++) {
                    double r=width*(2.4+(h-25)*.065);
                    double t=offset+turn*h;
                    if(rnd()<.10) continue;
                    set(rn(cos(t)*r+h*.041*side),CY+h*side,CZ+rn(sin(t)*r),a%7==0?SKY:a%3==0?BLUE:PURPLE);
                }
            }
        }
    }

    // Project bright jet cores onto the front edge of the lens; keep the black silhouette intact.
    private void jetLight() {
        for(int side:new int[]{-1,1}) for(int h=33;h<=110;h++){
            int z=76+(h-33)/8;
            int y=rn(101.62+(CY-101.62)*z/CZ)+side*h;
            int width=1+(h-31)/7;
            for(int x=-width;x<=width;x++){
                if(hypot(x,y-101.62-(CY-101.62)*z/CZ)*CZ/z<38.1)continue;
                double p=abs(x)/(double)width;
                int id=x==0?WHITE:p<=.38?ICE:p<=.68?SKY:BLUE;
                if(p<.65 || (x+h/4)%3!=1)set(x,y,z,id);
            }
        }
    }
    // Bent images of the rear disk. Radial expansion towards either side leaves a dark polar gap.
    private void arcs() {
        for (int j=0;j<95;j++) {
            double q=j/94., phase=rnd()*PI*2;
            double zBase=81+q*17+sin(19*q);
            for(int i=0;i<1800;i++) {
                double a=i*PI/900;
                double sa=sin(a), ca=cos(a);
                double radius=37.65+q*20;
                double spiral=sin(a*3+q*13)+.48*sin(a*7+q*21);
                double da=ca*radius*(1+pow(abs(ca),3)*(.022+1.55*q)) + q*spiral;
                double db=sa*(radius+q*spiral*1.35)*(1-.42*q*ca*ca);
                double z=zBase+q*2*sin(4*a+phase);
                double u=(da*C-db*S)*z/CZ;
                double v=(db*C+da*S)*z/CZ;
                int x=rn(-u),y=rn(101.62+(CY-101.62)*z/CZ+v+.95);
                double glow=sin(47*q-2*a)+.6*cos(89*q+9*a)+.33*sin(5*a+phase);
                if(q>.042 && (glow<-.05+1.54*q || rnd()<.54+.33*q)) continue;
                double power=(q<.042?7.8-86*q:2.2-3.7*q+glow*1.5+rnd()*1.15);
                if(q>.91 && rnd()>.15)continue;
                int id=heat(power);
                if(inside(x,y,rn(z)) && get(x,y,rn(z))!=BLACK)set(x,y,rn(z),id);
            }
        }
    }
    // Thick, tilted equatorial disk. Continuous twisted bands plus broken outer dust rings.
    private void disk() {
        for(int x=-102;x<=102;x++) for(int dz=-59;dz<=51;dz++) {
            double u=-x;
            double d=dz>0?dz/.79:dz;
            double a=atan2(d,u/1.65);
            double r=hypot(u/1.65,d)+.36*sin(4*a)+.21*sin(7*a);
            if(r<37 || r>59)continue;
            double w=r-37;
            double swirl=sin(2.05*w+3*a)+.57*cos(4.7*w-5*a)+.3*sin(15*a+w);
            double h=CY+.202*u+.164*d+.5*sin(2*a+.19*r)+.22*sin(8*a+.27*r);
            double band=sin(.74*w+2*a);
            if(w>10 && (swirl+band*.65<(w-19)*.19 || rnd()<.065*(w-10)))continue;
            double core=exp(-pow((w-4.0)/3.7,2));
            double width=.44+1.44*core+.36*max(0,swirl)+rnd()*.4;
            for(int y=rn(h-width);y<=rn(h+width);y++) {
                double power=4.65+3.8*core+swirl*.72+.55*band + rnd()*1.35
                        - .49*abs(y-h)-max(0,w-7)*.24;
                if(y>=h && w<16)power+=1.4;
                int id=heat(power);
                if(w>12 && rnd()<.25) id=power>2?AMBER:RED;
                set(x,y,CZ+dz,id);
            }
        }
        // Fine, outward curving trails at the rim of the disk.
        for(int i=0;i<64;i++) {
            double a=rnd()*PI*2, r0=46+rnd()*15, lift=rnd()*4-2;
            for(int j=0;j<160;j++) {
                double t=a+j*.0034, r=r0+3*j/160.;
                double u=cos(t)*r*1.58, d=sin(t)*r;
                if(d>54 || d< -55 || abs(u)>101 || rnd()<.32)continue;
                int x=rn(-u),y=rn(CY+.20*u+.164*d+lift),z=CZ+rn(d*.98);
                if(get(x,y,z)==AIR)set(x,y,z,i%8==0?FIRE:i%3==0?MAGMA:AMBER);
            }
        }
    }

    private void observatory() {
        // Shaded deck, copper service strip, inset lights, glass approach and return threshold.
        for(int x=-10;x<=10;x++) for(int z=-9;z<=6;z++) {
            int d=max(abs(x),abs(z));
            if(abs(x)+abs(z)>15 || (z>3 && x>=-2 && x<7))continue;
            int surface=(x%5==0 || (z+2)%5==0)?SLATE:rnd()<.27?TUFF:TILE;
            if(abs(x)==2)surface=ONYX;
            if(abs(x)==8||z==7)surface=ANDESITE;
            if(d>7 && (abs(x)+abs(z)==15 || abs(x)==10 || z==8))surface=PATINA;
            set(x,98,z,BLACKBRICK);
            set(x,99,z,surface);
            if(d>=7)set(x,97,z,SLATE);
            if(abs(x)==2 && (z==6 || z==0 || z==-5)) {
                set(x,98,z,GOLDLIGHT);set(x,99,z,AMBER);
            }
        }
        for(int side:new int[]{-1,1}) {
            for(int z=-7;z<=6;z++){
                int x=side*min(10,15-abs(z));
                set(x,100,z,z%4==0?CARVED:RAIL);
                if(z%4==0)set(x,101,z,z==4?LAMP:SLAB);
            }
            for(int x=7;x<=8;x++)for(int z=4;z<=5;z++){
                fill(x*side,100,z,x*side,107,z,x==7?SLATE:BLACKBRICK);
                if(x==7) {set(x*side,101,z,TRIM);set(x*side,106,z,PATINA);}
            }
            fill(side*6,103,3,side*6,104,3,GOLDLIGHT);
            fill(side*6,103,2,side*6,104,2,AMBER);
            fill(side*7,107,4,side*7,108,5,PATINA);
            for(int h=0;h<4;h++)set(2*side,100+h,-6,h==3?CYAN:SLATE);
            set(2*side,104,-6,ICE);
            for(int z=-4;z<=6;z+=5)set(4*side,99,z,COPPER);
        }
        fill(-7,108,4,7,108,5,SLATE);
        fill(-5,107,4,5,107,4,TRIM);
        fill(-2,105,-6,2,105,-6,BLACKBRICK);
        fill(-1,104,-6,1,104,-6,SKY);
        fill(-1,99,-6,1,99,-6,ICE);
        for(int i=-8;i<=8;i++)set(i,100,-8,abs(i)==8?SLATE:RAIL);
        set(2,100,2,BUCKET);
        set(3,101,2,DIM);
        set(-1,100,3,DIM);
        set(1,100,-2,DIM);
        set(-4,99,5,LODE);
        set(-4,102,5,LIT);
        for(int z=4;z<=27;z++) {
            int level=z<12?99:z<22?100:101;
            int x=z<=7?1:0;
            set(x,level,z,z%3==1?PEARL:GLASS);
            if(z==4||z==7||z==8)set(1-x,level,z,GLASS);
            if(z%4==1)set(x,level-1,z,SKY);
            if(z%4==2)set(x,level-1,z,LIT);
        }
        for(int x=-1;x<=1;x++)for(int z=27;z<=30;z++) {
            set(x,101,z,z==30?SKY:GLASS);
            if(abs(x)==1 && z==29)set(x,100,z,LIT);
        }
    }
}
