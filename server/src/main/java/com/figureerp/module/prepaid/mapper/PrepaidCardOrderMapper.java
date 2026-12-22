package com.figureerp.module.prepaid.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.figureerp.module.prepaid.entity.PrepaidCardOrder;
import com.figureerp.module.prepaid.vo.PrepaidAfterSaleSummaryVO;
import com.figureerp.module.prepaid.vo.PrepaidOrderSummaryVO;
import com.figureerp.module.prepaid.vo.PrepaidTemplateUsedVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 售卡订单（储值卡购买记录）Mapper。
 * <p>
 * 自定义 SQL 都显式带 {@code deleted = 0}（自定义 SQL 不会被逻辑删除改写）；
 * 取号 SQL 例外：<b>要包含已删除记录</b>（已删订单占用过的号不再复用，避免对账串号）。
 */
@Mapper
public interface PrepaidCardOrderMapper extends BaseMapper<PrepaidCardOrder> {

    /** 取某天已用过的最大订单流水号（含已删除记录，按数字比较） */
    @Select("SELECT COALESCE(MAX(CAST(SUBSTRING(order_no, #{prefixLen} + 1) AS UNSIGNED)), 0) "
            + "FROM prepaid_card_order "
            + "WHERE order_no LIKE CONCAT(#{prefix}, '%') "
            + "  AND order_no REGEXP CONCAT('^', #{prefix}, '[0-9]+$')")
    int maxOrderNoSeq(@Param("prefix") String prefix, @Param("prefixLen") int prefixLen);

    /** 取某天已用过的最大卡号流水号（含已删除记录，按数字比较） */
    @Select("SELECT COALESCE(MAX(CAST(SUBSTRING(card_no, #{prefixLen} + 1) AS UNSIGNED)), 0) "
            + "FROM prepaid_card_order "
            + "WHERE card_no LIKE CONCAT(#{prefix}, '%') "
            + "  AND card_no REGEXP CONCAT('^', #{prefix}, '[0-9]+$')")
    int maxCardNoSeq(@Param("prefix") String prefix, @Param("prefixLen") int prefixLen);

    /**
     * 批量统计各模板被未删除售卡订单引用的数量（模板列表 usedCount / canDelete 用，避免 N+1）。
     */
    @Select("""
            <script>
            SELECT template_id, COUNT(*) AS used_count
            FROM prepaid_card_order
            WHERE deleted = 0
              AND template_id IN
              <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            GROUP BY template_id
            </script>
            """)
    List<PrepaidTemplateUsedVO> countByTemplateIds(@Param("ids") List<Long> ids);

    /**
     * 购买记录顶部统计。
     * <p>
     * 生效中 / 已过期 / 长期有效按「展示状态」口径（与列表筛选一致）：
     * status = A 且 expire_time 为空 = 长期有效；expire_time 与当前时间比较分生效中 / 已过期；
     * status = C 为已作废。累计实收 / 赠送只算未作废（status = A）的卡。
     */
    @Select("""
            SELECT COUNT(*)                                                                  AS total,
                   COALESCE(SUM(CASE WHEN status = 'A' AND expire_time IS NOT NULL
                                       AND expire_time > NOW() THEN 1 ELSE 0 END), 0)         AS activeCount,
                   COALESCE(SUM(CASE WHEN status = 'A' AND expire_time IS NOT NULL
                                       AND expire_time <= NOW() THEN 1 ELSE 0 END), 0)        AS expiredCount,
                   COALESCE(SUM(CASE WHEN status = 'A' AND expire_time IS NULL
                                       THEN 1 ELSE 0 END), 0)                                 AS longTermCount,
                   COALESCE(SUM(CASE WHEN status = 'C' THEN 1 ELSE 0 END), 0)                 AS cancelledCount,
                   COALESCE(SUM(CASE WHEN status = 'A' THEN pay_amount ELSE 0 END), 0)        AS totalPayAmount,
                   COALESCE(SUM(CASE WHEN status = 'A' THEN bonus_amount ELSE 0 END), 0)      AS totalBonusAmount,
                   COALESCE(SUM(CASE WHEN status = 'R' THEN 1 ELSE 0 END), 0)                 AS refundedCount,
                   COALESCE(SUM(CASE WHEN status = 'R' THEN COALESCE(refund_amount, 0) ELSE 0 END), 0)
                                                                                             AS refundedAmount
            FROM prepaid_card_order
            WHERE deleted = 0
            """)
    PrepaidOrderSummaryVO summary();

    /**
     * 储值卡售后顶部统计（未删除且未作废：status IN A / R，含已过期与已退卡）。
     * <p>
     * 待退口径只算「生效可用（status = A 且未过期）且余额 &gt; 0」的卡：
     * consumed_amount &lt;= returned_amount = 未消费（全额退）；consumed_amount &gt; returned_amount = 已消费（按比例退）。
     */
    @Select("""
            SELECT COUNT(*)                                                                        AS total,
                   COALESCE(SUM(CASE WHEN status = 'A'
                                       AND (expire_time IS NULL OR expire_time > NOW())
                                       AND consumed_amount <= returned_amount
                                       AND (pay_amount + bonus_amount - consumed_amount + returned_amount) > 0
                                     THEN 1 ELSE 0 END), 0)                                    AS unusedPending,
                   COALESCE(SUM(CASE WHEN status = 'A'
                                       AND (expire_time IS NULL OR expire_time > NOW())
                                       AND consumed_amount > returned_amount
                                       AND (pay_amount + bonus_amount - consumed_amount + returned_amount) > 0
                                     THEN 1 ELSE 0 END), 0)                                    AS usedPending,
                   COALESCE(SUM(CASE WHEN status = 'R' THEN 1 ELSE 0 END), 0)                      AS refundedCount,
                   COALESCE(SUM(CASE WHEN status = 'R' THEN COALESCE(refund_amount, 0) ELSE 0 END), 0)
                                                                                                   AS refundedAmount
            FROM prepaid_card_order
            WHERE deleted = 0
              AND status IN ('A', 'R')
            """)
    PrepaidAfterSaleSummaryVO afterSaleSummary();
}
