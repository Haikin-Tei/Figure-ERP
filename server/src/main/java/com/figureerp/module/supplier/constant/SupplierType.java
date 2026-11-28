package com.figureerp.module.supplier.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 进货渠道类型（supplier.type 取值）。
 * <p>
 * 拆这四类的依据是「怎么联系、要不要开发票、能不能退货」这三件事：
 * <ul>
 *   <li>{@link #COMPANY} 企业合作：对公批发，有合同和发票，走对公账户；</li>
 *   <li>{@link #INDIVIDUAL} 个人商户：个体户或同行个人转让，多数只有微信和口头约定；</li>
 *   <li>{@link #PLATFORM} 电商平台：拼多多 / 抖音 / 淘宝等线上店铺，需要记平台与店铺名；</li>
 *   <li>{@link #STORE} 线下门店：实体店、漫展、逛街顺手买的，需要记在哪里买的。</li>
 * </ul>
 * 后两类的共同点是「一次性、难复购」，所以额外要求填购买地点，方便追溯。
 */
public final class SupplierType {

    /** 企业合作：公司对公司批发 */
    public static final String COMPANY = "C";

    /** 个人商户：个体户 / 个人转让 */
    public static final String INDIVIDUAL = "I";

    /** 电商平台：拼多多 / 抖音 / 淘宝等 */
    public static final String PLATFORM = "P";

    /** 线下门店：实体店 / 漫展 / 逛街购入 */
    public static final String STORE = "S";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(COMPANY, "企业合作");
        TEXT.put(INDIVIDUAL, "个人商户");
        TEXT.put(PLATFORM, "电商平台");
        TEXT.put(STORE, "线下门店");
    }

    private SupplierType() {
    }

    public static boolean isValid(String type) {
        return TEXT.containsKey(type);
    }

    public static String labelOf(String type) {
        return TEXT.getOrDefault(type, type);
    }

    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }

    /** 是否需要填「购买地点 / 店铺名」：线上店铺和线下门店都要 */
    public static boolean needsPlace(String type) {
        return PLATFORM.equals(type) || STORE.equals(type);
    }

    /** 是否必须选具体电商平台：只有平台类型需要 */
    public static boolean needsPlatform(String type) {
        return PLATFORM.equals(type);
    }
}
