package quasar;

import static java.lang.Math.*;

/** Rotate a unit 4-cube in XW and YZ, then project from W=3.9 into Minecraft space. */
final class Hypercube {
    record Point(double x,double y,double z){}
    static Point[] frame(double t){
        Point[] points=new Point[16];
        double a=t*.012, b=t*.006+.32, c=.34*sin(t*.004)+.48;
        for(int code=0;code<16;code++){
            double x=(code&1)==0?-1:1,y=(code&2)==0?-1:1;
            double z=(code&4)==0?-1:1,w=(code&8)==0?-1:1;
            double u=x*cos(a)-w*sin(a),v=y*cos(b)-z*sin(b);
            double depth=y*sin(b)+z*cos(b),fourth=x*sin(a)+w*cos(a);
            double k=4.7*3.9/(3.9-fourth);
            points[code]=new Point(k*(u*cos(c)-depth*sin(c)),k*v,k*(u*sin(c)+depth*cos(c)));
        }
        return points;
    }
    // Each vertex connects to the four vertices differing from it in one binary coordinate.
    static int[][] edges(){
        int[][] edges=new int[32][2];
        int i=0;
        for(int mask=1;mask<=8;mask<<=1)for(int v=0;v<16;v++)if((v&mask)==0)
            edges[i++]=new int[]{v,v|mask};
        return edges;
    }
}
