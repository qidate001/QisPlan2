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
        double ceiling = 100;
        for (int n = 1; n <= 10; n++, ceiling *= 3) {
            check(GhostDomainGrowth.stackedStrength(100,n) == ceiling, "stack multiplier");
            check(GhostDomainGrowth.gradeFor(ceiling) == n, "inclusive ceiling");
            check(GhostDomainGrowth.gradeFor(Math.nextUp(ceiling)) == n+1, "next grade");
        }
        check(GhostDomainGrowth.gradeFor(GhostDomainGrowth.stackedStrength(10,3)) == 1, "three layers can be grade one");
        check(GhostDomainGrowth.gradeFor(GhostDomainGrowth.stackedStrength(301,1)) == 3, "one layer can be grade three");
        check(new GhostEyeModule().getInitialData().intensity()==100, "eye strength");
        check(new GhostMistModule().getInitialData().intensity()==1000 && new GhostFireModule().getInitialData().intensity()==1000
                && GhostDomainGrowth.gradeFor(1000)==4, "mist and fire");
        check(GhostPaintingModule.INITIAL_INTENSITY==30000 && new GhostUmbrellaModule().getInitialData().intensity()==30000
                && GhostDomainGrowth.gradeFor(30000)==7, "painting and umbrella");
    }
}
