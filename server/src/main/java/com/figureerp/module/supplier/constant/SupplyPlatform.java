package com.figureerp.module.supplier.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 电商平台（supplier.platform 取值），仅在 {@link SupplierType#PLATFORM} 类型下使用。
 * <p>
 * 编码用 2~3 位字母而不是单字符：单字符容易和 {@link SupplierType} 的 C/I/P/S 撞车，
 * 排查日志时「P 是平台还是拼多多」会成为负担。
 * <p>
 * 新增平台只要在下面加一行，字典接口和前端下拉会自动带上，不需要改表结构。
 */
public final class SupplyPlatform {

    public static final String PDD = "PDD";
    public static final String DY = "DY";
    public static final String TB = "TB";
    public static final String TM = "TM";
    public static final String XY = "XY";
    public static final String OTHER = "OTHER";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(PDD, "拼多多");
        TEXT.put(DY, "抖音");
        TEXT.put(TB, "淘宝");
        TEXT.put(TM, "天猫");
        TEXT.put(XY, "闲鱼");
        TEXT.put(OTHER, "其他平台");
    }

    private SupplyPlatform() {
    }

    public static boolean isValid(String code) {
        return TEXT.containsKey(code);
    }

    public static String labelOf(String code) {
        return TEXT.getOrDefault(code, code);
    }

    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
