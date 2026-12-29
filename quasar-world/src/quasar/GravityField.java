package quasar;

import static java.lang.Math.*;

/** Pure movement model. All positions use feet coordinates, speeds are blocks per tick. */
final class GravityField {
    static final double X=.5, Y=Scene.CY+.5, Z=Scene.CZ+.5;
    static final double RANGE=136, HORIZON=Scene.R+2, WARNING=HORIZON+6;
    // Terminal speeds in still space. Drag retains 85% of the previous world-space velocity.
    static final double CRUISE=.235, BOOST=.285, MAX_PULL=.13, DRAG=.85;
    static final int CAPTURE_TICKS=12;

    static double distance(double x,double y,double z){
        double dx=X-x, dy=Y-(y+.9), dz=Z-z;
        return sqrt(dx*dx+dy*dy+dz*dz);
    }
    static double strength(double r){
        if(r>=RANGE)return 0;
        if(r<=HORIZON)return 1;
        // A long, gentle tail gives a perceptible drift as soon as the player leaves the deck.
        return (RANGE-r)*HORIZON/(r*(RANGE-HORIZON));
    }

    // Match the solid platform footprint in Scene.observatory(), excluding the glass path.
    static boolean onDeck(double x,double y,double z,boolean flying){
        int i=(int)floor(x),k=(int)floor(z);
        return y>=Scene.FLOOR-.05 && y<=Scene.FLOOR+(flying?.2:3)
            && abs(i)<=10 && k>=-9 && k<=6 && abs(i)+abs(k)<=15
            && !(k>3 && i>=-2 && i<7);
    }
    static boolean launchAt(double x,double y,double z){
        return y>=99 && y<=102.2 && z>=4 && z<=31.5 && abs(x-X)<=2.5;
    }

    enum Phase { FLIGHT, WARNING, CAPTURE, DIVE }
    record Step(Phase phase,double strength,double vx,double vy,double vz) {}

    static final class Motion {
        private boolean launching;
        private int captured;
        private double vx,vy,vz;
        Motion(boolean launch){launching=launch;}

        Step advance(double x,double y,double z,double yawDegrees,
                     int forward,int left,int up,boolean boost){
            double r=distance(x,y,z);
            // Crossing this sphere is irreversible, even if a delayed move packet crosses back.
            // End on a timer too: the solid, voxelated surface can stop motion before contact.
            if(captured>0 || r<=HORIZON){
                if(r<.001 || ++captured>CAPTURE_TICKS)return new Step(Phase.DIVE,1,0,0,0);
                double speed=min(.12+.055*captured, max(0,r-(Scene.R+.9)));
                return new Step(Phase.CAPTURE,1,(X-x)*speed/r,(Y-(y+.9))*speed/r,(Z-z)*speed/r);
            }
            double g=strength(r), pull=MAX_PULL*g;
            double nx=(X-x)/r,ny=(Y-(y+.9))/r,nz=(Z-z)/r;
            double yaw=toRadians(yawDegrees), c=cos(yaw), s=sin(yaw);
            double speed=(boost?BOOST:CRUISE)/max(1,sqrt(forward*forward+left*left+up*up));
            // Turning the camera affects new strokes only, never the momentum already carried.
            double tx=(left*c-forward*s)*speed+nx*pull;
            double tz=(forward*c+left*s)*speed+nz*pull;
            double ty=up*speed+ny*pull;
            if(up!=0 || y>=107 || z<4 || z>40 || abs(x-X)>4)launching=false;
            if(launching){
                // Gentle buoyancy follows the glass ramp. Leave the player in control as soon
                // as they adjust height, instead of launching them straight up seven blocks.
                double target=min(107,100.9+(z-4)*.24);
                ty+=min(.16,max(0,(target-y)*.12));
            }
            // Outside the horizon, braking outward can always arrest an approach in time.
            // Limit only the inward component near the surface, preserving sideways drift.
            if(r<WARNING && tx*nx+ty*ny+tz*nz<0){
                double limit=max(0,r-HORIZON-.25)*(1-DRAG);
                double excess=max(0,vx*nx+vy*ny+vz*nz-limit);
                vx-=excess*nx; vy-=excess*ny; vz-=excess*nz;
            }
            vx+= (tx-vx)*(1-DRAG);
            vy+= (ty-vy)*(1-DRAG);
            vz+= (tz-vz)*(1-DRAG);
            return new Step(r<=WARNING?Phase.WARNING:Phase.FLIGHT,g,vx,vy,vz);
        }
    }
}
