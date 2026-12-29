package quasar;

import static java.lang.Math.*;
import static quasar.GravityField.*;

/** Movement regression suite. Uses the production voxel layout, without a Minecraft account. */
public final class GravityTest {
    private static final Scene scene=new Scene();
    private static int paths,escapes,captures;
    private static void require(boolean ok,String detail){if(!ok)throw new AssertionError(detail);}

    private static boolean clear(double x,double y,double z){
        for(int i=(int)floor(x-.29999);i<=floor(x+.29999);i++)
            for(int j=(int)floor(y+.00001);j<=floor(y+1.79999);j++)
                for(int k=(int)floor(z-.29999);k<=floor(z+.29999);k++){
                    int block=scene.get(i,j,k);
                    if(block!=0 && block!=Scene.LIT && block!=Scene.DIM)return false;
                }
        return true;
    }

    private static void approach(double x,double y,double z,int forward,boolean boost){
        require(launchAt(x,y,z) && !onDeck(x,y,z,false),"Expected automatic takeoff");
        Motion m=new Motion(true);
        for(int t=0;t<2000;t++){
            Step s=m.advance(x,y,z,0,forward,0,0,boost);
            if(s.phase()==Phase.CAPTURE){paths++;return;}
            if(t==0)require(s.vy()>0,"No initial lift");
            for(int i=1;i<=8;i++){
                double a=x+i*s.vx()/8,b=y+i*s.vy()/8,c=z+i*s.vz()/8;
                if(!clear(a,b,c))throw new AssertionError("Collision at "+a+" "+b+" "+c+" tick "+t);
            }
            x+=s.vx(); y+=s.vy(); z+=s.vz();
            require(!onDeck(x,y,z,true),"Premature landing");
        }
        throw new AssertionError("Did not reach the horizon");
    }

    private static void checkEscape(double x,double y,double z,double yaw,int forward,int left,int up){
        Step s=new Motion(false).advance(x,y,z,yaw,forward,left,up,false);
        require(s.phase()==Phase.FLIGHT || s.phase()==Phase.WARNING,"Premature capture");
        require(distance(x+s.vx(),y+s.vy(),z+s.vz())>distance(x,y,z),"Cannot fly outward");
        escapes++;
    }

    private static void directions(){
        // For each camera angle, one key or key combination must be able to escape at every
        // latitude, even when the strongest permitted pull is acting directly against it.
        for(double radius:new double[]{36.001,36.5,40,48,61.5,72,90,103}){
            for(int longitude=0;longitude<360;longitude+=5){
                double angle=toRadians(longitude);
                for(int latitude=-90;latitude<=90;latitude+=5){
                    double phi=toRadians(latitude),horizontal=cos(phi);
                    double x=X-sin(angle)*horizontal*radius,y=Y-.9+sin(phi)*radius,z=Z+cos(angle)*horizontal*radius;
                    for(int side=0;side<4;side++){
                        int forward=side==0?1:side==2?-1:0,left=side==1?1:side==3?-1:0;
                        checkEscape(x,y,z,longitude+side*90,abs(latitude)>60?0:forward,
                                abs(latitude)>60?0:left,abs(latitude)<30?0:latitude>0?1:-1);
                    }
                    Step drop=new Motion(false).advance(x,y,z,0,0,0,0,false);
                    if(radius<RANGE)require(distance(x+drop.vx(),y+drop.vy(),z+drop.vz())<radius,"Pull is not radial");
                }
            }
        }
        // Coasting off either side of the planet must not trigger the previous Y=95 rescue.
        for(double y:new double[]{Y-85,Y+85}){
            for(int az=0;az<360;az+=5){
                double x=X+42*cos(toRadians(az)),z=Z+42*sin(toRadians(az));
                require(clear(x,y,z),"Blocked polar viewpoint");
                checkEscape(x,y,z,0,0,0,y<Y?-1:1);
            }
        }
    }

    private static void lock(){
        for(int yaw=0;yaw<360;yaw+=10)for(int f=-1;f<=1;f++)for(int l=-1;l<=1;l++)for(int up=-1;up<=1;up++){
            Motion m=new Motion(false);
            for(int t=0;t<CAPTURE_TICKS;t++){
                Step s=m.advance(X,Y-.9,Z+(t==0?HORIZON:HORIZON+1),yaw,f,l,up,true);
                require(s.phase()==Phase.CAPTURE && s.vx()==0 && s.vy()==0 && s.vz()<0,"Escaped capture");
            }
            require(m.advance(X,Y-.9,Z+35,yaw,f,l,up,true).phase()==Phase.DIVE,"No transition at solid shell");
            captures++;
        }
        require(new Motion(false).advance(X,Y-.9,Z,0,0,0,0,false).phase()==Phase.DIVE,"Singularity");
    }

    private static void inertia(){
        Motion m=new Motion(false);
        double previous=0,first=0;
        for(int t=0;t<60;t++){
            Step s=m.advance(X,Y-.9,Z+150,0,1,0,0,false);
            if(t==0)first=s.vz();
            require(s.vz()>previous && s.vz()<=CRUISE,"Thrust must ease in");
            previous=s.vz();
        }
        require(first<CRUISE*.2 && previous>CRUISE*.99,"Instant or stalled acceleration");
        double coast=0;
        for(int t=0;t<60;t++){
            Step s=m.advance(X,Y-.9,Z+150,90,0,0,0,false);
            require(s.vx()==0 && abs(s.vz()-previous*DRAG)<1e-9,"Turning rotated or erased momentum");
            coast+=s.vz();
            previous=s.vz();
        }
        require(coast>1 && coast<2 && previous<.001,"Coasting distance");
        Motion drift=new Motion(true);
        double y=100,z=4.01;
        for(int t=0;t<100;t++){
            Step s=drift.advance(X,y,z,0,0,0,0,false);
            require(s.vz()>.003,"Gravity must start on the first tick out");
            require(s.vy()<.17,"Launch must be gentle");
            y+=s.vy();z+=s.vz();
        }
        require(z>5.5 && z<8,"Unexpected drift just beyond deck");
        System.out.printf("First stroke %.3f, coast %.2f blocks, idle drift in 5s %.2f blocks%n",first,coast,z-4.01);
        for(double r:new double[]{36.001,36.1,36.5,37,38,40,42}){
            for(int yaw:new int[]{0,90,180,270}){
                Motion brake=new Motion(false);
                for(int t=0;t<60;t++)brake.advance(X,Y-.9,Z+r,0,-1,0,0,true);
                double at=r;
                for(int t=0;t<60;t++){
                    Step s=brake.advance(X,Y-.9,Z+at,yaw,yaw==0?1:yaw==180?-1:0,yaw==90?1:yaw==270?-1:0,0,false);
                    at+=s.vz();
                    require(at>HORIZON,"Inertia crossed horizon despite braking from "+r);
                }
                require(at>r,"Braking did not lead to escape");
            }
        }
    }

    public static void main(String[] args){
        require(HORIZON==Scene.R+2,"Horizon must be at black surface");
        require(onDeck(.5,100,.5,false) && onDeck(.5,100,3.99,true),"Deck not safe");
        require(!onDeck(.5,100,4,false) && !onDeck(.5,93,.5,true),"Flight threshold");
        require(!onDeck(.5,120,.5,true) && !onDeck(-12,100,0,false),"Lateral flight");
        require(strength(0)==1 && strength(RANGE)==0 && strength(1000)==0,"Field endpoints");
        for(double r=HORIZON+.1;r<RANGE;r+=.1)require(strength(r)<strength(r-.1),"Non-monotonic field");
        for(double r:new double[]{100,84,72,61.5,55,47,42,40,36})
            System.out.printf("r=%.1f  gravity=%.2f%%%n",r,100*strength(r));
        for(int up:new int[]{1,-1}){
            Step s=new Motion(true).advance(.5,102,28.5,0,0,0,up,false);
            require(s.vy()*up>.02 && s.vy()*up<.05,"Vertical keys must ease in and override automatic lift");
        }
        inertia();
        for(int i=-5;i<=5;i++)for(int mode=0;mode<3;mode++){
            approach(X+i*.25,102,28.5,mode==0?0:1,mode==2);
            approach(X+i*.25,100,4.01,mode==0?0:1,mode==2);
        }
        directions();
        lock();
        System.out.printf("PASS: %d clear flight paths, %d escapes, %d irreversible captures.%n",paths,escapes,captures);
    }
}
