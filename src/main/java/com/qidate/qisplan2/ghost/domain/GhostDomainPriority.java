package com.qidate.qisplan2.ghost.domain;

public final class GhostDomainPriority {

    private GhostDomainPriority() {
    }

    public static boolean canOverride(GhostDomain domainA, GhostDomain domainB) {
        return domainA.getStrength() > domainB.getStrength();
    }
}
