package com.figureerp.module.promo.constant;

import lombok.Getter;

/**
 * 预设客群（优惠券发放对象）。
 * <p>
 * 项目暂无客户标签 / 自定义分群，这里用大客户档案（key_customer）与有效销售订单
 * （sales_order，排除已取消 X 与已驳回 R）实时圈定几类常用客群，供发券时按客群批量选择。
 * 以后增加自定义客群时，把规则落到独立表再在此枚举旁扩展即可。
 */
@Getter
public enum CustomerGroup {

    ALL("ALL", "全部维护中客户", "所有状态为「维护中」的大客户档案"),

    NO_ORDER("NO_ORDER", "未成交客户", "已建档但还没有有效成交的客户（适合发首单券）"),

    HAS_ORDER("HAS_ORDER", "有成交客户", "有过有效成交（排除已取消 / 已驳回订单）的客户"),

    RECENT_30("RECENT_30", "近30天成交客户", "近 30 天内有有效成交的客户"),

    DORMANT("DORMANT", "沉睡客户", "有过成交但近 90 天没有新成交的客户（适合发召回券）"),

    BIRTHDAY("BIRTHDAY", "本月生日客户", "本月过生日的维护中客户（适合发生日礼券）");

    private final String code;
    private final String name;
    private final String description;

    CustomerGroup(String code, String name, String description) {
        this.code = code;
        this.name = name;
        this.description = description;
    }

    public static CustomerGroup of(String code) {
        if (code == null) {
            return null;
        }
        for (CustomerGroup g : values()) {
            if (g.code.equals(code)) {
                return g;
            }
        }
        return null;
    }
}
