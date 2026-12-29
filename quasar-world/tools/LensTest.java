package quasar;
import static quasar.LensStory.*;

/** Run with the same JDK as the test server. No server, login or Minecraft account required. */
public final class LensTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        check(use(IDLE,false)==Use.TALK && use(IDLE,true)==Use.TRAVEL);
        check(supplies(IDLE).slots()==0);
        for(boolean replay:new boolean[]{false,true}){
            for(int n=0;n<=TOTAL;n++){
                Supplies s=supplies(n);
                check(s.paper()==3-n && s.wet()==n && s.slots()==((n==0||n==3)?1:2));
                check(use(n,replay)==(n==3?Use.RESUME:Use.WIPE));
            }
        }
        for(int start=0;start<128;start+=2){
            var one=new LensStory();
            var other=new LensStory();
            for(int n=0;n<3;n++){
                int now=start+12*n;
                check(one.accept(now));
                for(int i=0;i<12;i++)check(!one.accept(now+i));
            }
            int last=start+24;
            one.start(last);
            check(other.accept(last) && !other.playing());
            double previous=0;
            for(int t=0;t<CROSS;t+=2){
                one.start(last+t);
                check(!one.accept(last+t) && one.elapsed(last+t)==t);
                if(t<GLITCH)check(name(t).equals("렌즈 닦기"));
                check(name(t).equals("???")== (t>=UNKNOWN));
                check(radius(t)>=previous && Double.isFinite(radius(t)));
                previous=radius(t);
            }
            check(previous>2.5 && one.elapsed(last+96)==CROSS);
            check(use(3,false)==Use.RESUME && !new LensStory().playing());
        }
        System.out.println("PASS: 3 conversions, replay, 64 independent clocks, click suppression, resume, title and aperture sequence.");
    }
}
