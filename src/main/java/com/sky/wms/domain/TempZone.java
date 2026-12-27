package com.sky.wms.domain;

/** 温区：常温 AMBIENT / 冷藏 CHILLED（0~4℃）/ 冷冻 FROZEN（-18℃以下）。上架与拣货温区必须匹配。 */
public final class TempZone {
    public static final String AMBIENT = "AMBIENT";
    public static final String CHILLED = "CHILLED";
    public static final String FROZEN = "FROZEN";
    private TempZone() {}
    public static boolean isValid(String z) {
        return AMBIENT.equals(z) || CHILLED.equals(z) || FROZEN.equals(z);
    }
    public static String label(String z) {
        if (CHILLED.equals(z)) return "冷藏";
        if (FROZEN.equals(z)) return "冷冻";
        return "常温";
    }
}
