package com.figureerp.module.prepaid.converter;

import com.figureerp.module.prepaid.constant.PrepaidCardStatus;
import com.figureerp.module.prepaid.constant.PrepaidRefundType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * 储值卡余额 / 折扣 / 退卡金额计算器 —— 列表、详情、试算、退卡结算共用同一套口径，
 * 保证「页面看到的应退金额」与「实际落库的退款金额」永远一致。
 *
 * <p>口径（按顺序理解）：
 * <ol>
 *   <li><b>到账金额</b> total = 实付 pay + 赠送 bonus；</li>
 *   <li><b>剩余余额</b> balance = 到账 − 已消费 consumed + 退货回退 returned
 *       （客户用卡消费按到账面额扣，退货回退按消费面额补回）；</li>
 *   <li><b>折扣率</b> = 实付 ÷ 到账（如充 200 送 50 → 200/250 = 0.8，即 8 折）；</li>
 *   <li><b>未消费（净消费 = 已消费 − 退货回退 = 0）</b>：全额退实付金额；</li>
 *   <li><b>已消费（净消费 &gt; 0）</b>：应退 = 剩余余额 × 折扣率，四舍五入保留 2 位。
 *       含义是已经用掉的那部分按原价消费享受了折扣，剩余部分只能按同样的折扣折回现金。</li>
 * </ol>
 */
public final class PrepaidRefundCalculator {

    private PrepaidRefundCalculator() {
    }

    /** null 当 0 */
    public static BigDecimal num(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** 金额统一保留 2 位（HALF_UP） */
    public static BigDecimal money(BigDecimal v) {
        return num(v).setScale(2, RoundingMode.HALF_UP);
    }

    /** 到账金额 = 实付 + 赠送 */
    public static BigDecimal total(BigDecimal pay, BigDecimal bonus) {
        return money(num(pay).add(num(bonus)));
    }

    /** 净消费 = max(已消费 − 退货回退, 0) */
    public static BigDecimal netConsumed(BigDecimal consumed, BigDecimal returned) {
        BigDecimal net = num(consumed).subtract(num(returned));
        return net.signum() > 0 ? money(net) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }

    /** 剩余余额 = max(到账 − 已消费 + 退货回退, 0) */
    public static BigDecimal balance(BigDecimal pay, BigDecimal bonus, BigDecimal consumed, BigDecimal returned) {
        BigDecimal b = total(pay, bonus).subtract(num(consumed)).add(num(returned));
        return b.signum() > 0 ? money(b) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }

    /** 折扣率 = 实付 ÷ 到账（4 位小数 HALF_UP）；到账为 0 时按 1 处理 */
    public static BigDecimal discountRate(BigDecimal pay, BigDecimal bonus) {
        BigDecimal t = total(pay, bonus);
        if (t.signum() <= 0) {
            return BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP);
        }
        return num(pay).divide(t, 4, RoundingMode.HALF_UP);
    }

    /** 折扣文案：0.8000 → 「8 折」，0.9091 → 「9.09 折」 */
    public static String discountText(BigDecimal rate) {
        BigDecimal zhe = num(rate).multiply(BigDecimal.TEN).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        return zhe.toPlainString() + " 折";
    }

    /** 是否全额退：净消费为 0（从未消费，或消费已全部退货回退） */
    public static boolean isFullRefund(BigDecimal consumed, BigDecimal returned) {
        return netConsumed(consumed, returned).signum() == 0;
    }

    /** 当前消费情况判定的退卡方式：FULL / PROPORTIONAL */
    public static String refundMode(BigDecimal consumed, BigDecimal returned) {
        return isFullRefund(consumed, returned) ? PrepaidRefundType.FULL : PrepaidRefundType.PROPORTIONAL;
    }

    /**
     * 应退金额：未消费退实付；已消费退「剩余余额 × 折扣率」。
     * 返回非负、保留 2 位。
     */
    public static BigDecimal refundable(BigDecimal pay, BigDecimal bonus,
                                        BigDecimal consumed, BigDecimal returned) {
        if (isFullRefund(consumed, returned)) {
            return money(pay);
        }
        BigDecimal t = total(pay, bonus);
        if (t.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return num(pay).multiply(balance(pay, bonus, consumed, returned))
                .divide(t, 2, RoundingMode.HALF_UP);
    }

    /** 退卡计算过程文案（列表 / 试算弹窗展示） */
    public static String ruleText(BigDecimal pay, BigDecimal bonus,
                                  BigDecimal consumed, BigDecimal returned) {
        BigDecimal p = money(pay);
        BigDecimal b = total(pay, bonus);
        BigDecimal bal = balance(pay, bonus, consumed, returned);
        BigDecimal refund = refundable(pay, bonus, consumed, returned);
        if (isFullRefund(consumed, returned)) {
            return "未消费（或消费已全部退货回退）：全额退还实付金额 ¥" + p.toPlainString();
        }
        BigDecimal rate = discountRate(pay, bonus);
        return "剩余余额 ¥" + bal.toPlainString()
                + " × 折扣率 " + rate.stripTrailingZeros().toPlainString()
                + "（" + discountText(rate) + "，实付 " + p.toPlainString()
                + " ÷ 到账 " + b.toPlainString() + "）= ¥" + refund.toPlainString();
    }

    /**
     * 业务上能否退卡（不含当前用户权限）。返回 null = 可退；否则返回不可退原因。
     */
    public static String refundBlockReason(String dbStatus, LocalDateTime expireTime,
                                          BigDecimal pay, BigDecimal bonus,
                                          BigDecimal consumed, BigDecimal returned, LocalDateTime now) {
        if (PrepaidCardStatus.REFUNDED.equals(dbStatus)) {
            return "该储值卡已退卡，不能重复退卡";
        }
        if (!PrepaidCardStatus.ACTIVE.equals(dbStatus)) {
            return "已作废的储值卡不能退卡";
        }
        if (expireTime != null && !expireTime.isAfter(now)) {
            return "已过期的储值卡不支持退卡";
        }
        BigDecimal bal = balance(pay, bonus, consumed, returned);
        if (bal.signum() <= 0) {
            return "卡内余额已用完，无可退金额";
        }
        if (refundable(pay, bonus, consumed, returned).signum() <= 0) {
            return "按当前消费与折扣计算，可退金额为 0";
        }
        return null;
    }

    /** 卡当前是否生效可用（未作废、未退卡、未过期；长期有效永远可用） */
    public static boolean usable(String dbStatus, LocalDateTime expireTime, LocalDateTime now) {
        return PrepaidCardStatus.ACTIVE.equals(dbStatus)
                && (expireTime == null || expireTime.isAfter(now));
    }
}
