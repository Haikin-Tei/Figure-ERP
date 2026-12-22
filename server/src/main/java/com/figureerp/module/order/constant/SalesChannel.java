package com.figureerp.module.order.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 销售渠道常量（与 {@code sales_order.channel} 的 varchar 一一对应）。
 * <p>
 * 一个渠道 = 一笔订单从哪卖出去的。这里存的是**渠道编码**而不是中文名：
 * 中文名以后要改（比如「抖音直播」改成「抖音商城」）只改这张表里的展示文案，
 * 不用去刷历史订单的字符串。
 * <p>
 * 新增渠道只要在下面加一行并放进 {@link #TEXT}，字典接口和前端下拉会自动带上，
 * 不用改表结构。
 */
public final class SalesChannel {

    /** 拼多多 */
    public static final String PDD = "PDD";
    /** 抖音直播 */
    public static final String DOUYIN = "DOUYIN";
    /** 微信小程序 */
    public static final String MINIAPP = "MINIAPP";
    /** 淘宝 / 天猫 */
    public static final String TAOBAO = "TAOBAO";
    /** 京东 */
    public static final String JD = "JD";
    /** 小红书 */
    public static final String XHS = "XHS";
    /** 微信私域（群接龙、朋友圈、老客直购） */
    public static final String WECHAT = "WECHAT";
    /** 线下门店 / 展会 */
    public static final String OFFLINE = "OFFLINE";
    /** 其他渠道 */
    public static final String OTHER = "OTHER";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(PDD, "拼多多");
        TEXT.put(DOUYIN, "抖音直播");
        TEXT.put(MINIAPP, "微信小程序");
        TEXT.put(TAOBAO, "淘宝 / 天猫");
        TEXT.put(JD, "京东");
        TEXT.put(XHS, "小红书");
        TEXT.put(WECHAT, "微信私域");
        TEXT.put(OFFLINE, "线下门店");
        TEXT.put(OTHER, "其他");
    }

    private SalesChannel() {
    }

    public static boolean isValid(String code) {
        return code != null && TEXT.containsKey(code);
    }

    /** 渠道中文名；未知编码原样返回，避免历史脏数据显示成空白 */
    public static String labelOf(String code) {
        return TEXT.getOrDefault(code, code);
    }

    /** 渠道字典，供前端下拉与字典接口使用（有序，按常见程度排） */
    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
