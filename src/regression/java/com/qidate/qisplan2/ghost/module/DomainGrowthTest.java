package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.domain.GhostDomainGrowth;
import com.qidate.qisplan2.ghost.module.implementation.eye.GhostEyeModule;
import com.qidate.qisplan2.ghost.module.implementation.fire.GhostFireModule;
import com.qidate.qisplan2.ghost.module.implementation.mist.GhostMistModule;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import com.qidate.qisplan2.ghost.module.implementation.umbrella.GhostUmbrellaModule;

public final class DomainGrowthTest {
    private DomainGrowthTest() {}
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    public static void run() {
        var eye = new GhostEyeModule();
        for (int index=1; index<=10; index++) {
            int threshold = index==10 ? 99 : 2*index;
            var before = new GhostRevival(Math.nextDown((double)threshold),100);
            var at = new GhostRevival(threshold,100);
            check(GhostEyeModule.eyes(before)==index-1 && GhostEyeModule.eyes(at)==index, "eye unlock "+index);
            check(GhostEyeModule.eyes(new GhostRevival(2*threshold,200))==index,"scaled eye unlock");
            check(eye.unlockedDomainLayers(at)==(index<6?0:index),"domain threshold "+index);
        }
        check(eye.form().parts().total()==10,"ten parts in one form");
        check(eye.actualStrength(100,new GhostRevival(10,100))==50,"five eyes at ten percent");
        check(eye.actualStrength(100,new GhostRevival(1,100))==0,"no eyes before two percent");
        check(eye.actualStrength(100,new GhostRevival(99,100))==990,"last eye at ninety-nine percent");
        check(Math.abs((eye.getNaturalRevivalRate()+eye.domainRevivalPerSecond(1))*1200-100)<1e-9,"twenty minute budget");
        double ceiling = 100;
        for (int n = 1; n <= 10; n++, ceiling *= 3) {
            check(GhostDomainGrowth.stackedStrength(100,n) == ceiling, "stack multiplier");
            check(GhostDomainGrowth.gradeFor(ceiling) == n, "inclusive ceiling");
            check(GhostDomainGrowth.gradeFor(Math.nextUp(ceiling)) == n+1, "next grade");
        }
        check(GhostDomainGrowth.gradeFor(GhostDomainGrowth.stackedStrength(10,3)) == 1, "three layers can be grade one");
        check(GhostDomainGrowth.gradeFor(GhostDomainGrowth.stackedStrength(301,1)) == 3, "one layer can be grade three");
        double ceilingPower = GhostDomainGrowth.stackedStrength(100,10);
        for (int n = 1; n <= 6; n++) {
            double opponent = GhostDomainGrowth.stackedStrength(100,n);
            check(GhostDomainGrowth.firstViableLayer(100,1,opponent,ceilingPower)==Math.max(1,n-1),
                    "smallest viable layer against grade " + n + " ceiling");
        }
        check(GhostDomainGrowth.firstViableLayer(100,1,800,ceilingPower)==2,"grade three mist requires two eye layers");
        check(GhostDomainGrowth.firstViableLayer(100,1,301,ceilingPower)==2,"grade three floor requires two layers");
        check(GhostDomainGrowth.firstViableLayer(100,1,300,ceilingPower)==1,"grade two allows one layer");
        check(GhostDomainGrowth.firstViableLayer(100,1,900,0)==0,"no automatic stacking without projection");
        check(GhostDomainGrowth.firstViableLayer(100,1,ceilingPower*9,ceilingPower)==0,"even ten layers would break");
        check(GhostDomainGrowth.firstViableLayer(100,1,Math.nextDown(ceilingPower*9),ceilingPower)==10,"last viable layer");
        check(new GhostEyeModule().getInitialData().intensity()==100, "eye strength");
        check(new GhostMistModule().getInitialData().intensity()==800 && new GhostFireModule().getInitialData().intensity()==800
                && GhostDomainGrowth.gradeFor(800)==3, "mist and fire");
        check(GhostPaintingModule.INITIAL_INTENSITY==30000 && new GhostUmbrellaModule().getInitialData().intensity()==30000
                && GhostDomainGrowth.gradeFor(30000)==7, "painting and umbrella");
    }
}
