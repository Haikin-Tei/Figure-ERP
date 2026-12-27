package com.figureerp.module.promo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.figureerp.module.promo.entity.PromoCouponIssue;
import com.figureerp.module.promo.vo.CouponIssueSummaryVO;
import org.apache.ibatis.annotations.Select;

/**
 * 已发放优惠券 Mapper。
 * <p>
 * 汇总统计用自定义 SQL 直接读表并显式带 {@code deleted = 0}
 * （自定义 SQL 不会被 MyBatis-Plus 逻辑删除改写）。
 */
public interface PromoCouponIssueMapper extends BaseMapper<PromoCouponIssue> {

    /**
     * 优惠券顶部统计。
     * <p>
     * 未使用 / 已过期按库中状态 U 加到期时间拆分（与列表筛选口径一致）：
     * {@code status='U' AND valid_end >= NOW()} 为未使用，{@code < NOW()} 为已过期。
     */
    @Select("""
            SELECT COUNT(*)                                                                   AS total,
                   COALESCE(SUM(CASE WHEN status = 'U' AND valid_end >= NOW() THEN 1 ELSE 0 END), 0) AS unused,
                   COALESCE(SUM(CASE WHEN status = 'D' THEN 1 ELSE 0 END), 0)                 AS used,
                   COALESCE(SUM(CASE WHEN status = 'U' AND valid_end < NOW() THEN 1 ELSE 0 END), 0)  AS expired,
                   COALESCE(SUM(CASE WHEN status = 'V' THEN 1 ELSE 0 END), 0)                 AS voidCount,
                   COALESCE(SUM(CASE WHEN status = 'D' THEN used_discount_amount ELSE 0 END), 0) AS usedDiscountAmount
            FROM promo_coupon_issue
            WHERE deleted = 0
            """)
    CouponIssueSummaryVO summary();
}
