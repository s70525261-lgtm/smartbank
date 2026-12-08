package com.fayaz.smartbank.enterprise;

import java.math.BigDecimal;
import java.util.Map;

public record EnterprisePolicy(BigDecimal minAmount, BigDecimal maxAmount, BigDecimal dailyLimit,
                               BigDecimal highAmount, int mediumScore, int highScore,
                               int holdMinutes, boolean dualApproval, boolean aiEnabled) {
    public void validate() {
        if (!money(minAmount) || !money(maxAmount) || !money(dailyLimit) || !money(highAmount)
                || minAmount.compareTo(maxAmount)>0 || maxAmount.compareTo(dailyLimit)>0
                || highAmount.compareTo(maxAmount)>0 || highAmount.compareTo(minAmount)<0
                || mediumScore<1 || mediumScore>40 || highScore<=mediumScore || highScore>70
                || holdMinutes<120 || holdMinutes>10080)
            throw new IllegalArgumentException("Invalid policy: positive amounts; min ≤ high ≤ max ≤ daily, medium 1–40, high up to 70, hold 120–10080 minutes.");
    }
    private static boolean money(BigDecimal n) {
        return n!=null && n.scale()<=2 && n.signum()>0 && n.compareTo(new BigDecimal("10000000"))<=0;
    }
    static boolean bool(Object v){return Boolean.TRUE.equals(v)||v instanceof Number n&&n.intValue()!=0;}
    public static EnterprisePolicy from(Map<String,Object> p) {
        return new EnterprisePolicy((BigDecimal)p.get("min_amount"),(BigDecimal)p.get("max_amount"),
                (BigDecimal)p.get("daily_limit"),(BigDecimal)p.get("high_amount"),
                ((Number)p.get("medium_score")).intValue(),((Number)p.get("high_score")).intValue(),
                ((Number)p.get("hold_minutes")).intValue(),bool(p.get("dual_approval")),bool(p.get("ai_enabled")));
    }
}
