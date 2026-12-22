package com.figureerp.module.presale.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.figureerp.module.presale.entity.PresaleOrder;
import com.figureerp.module.presale.vo.PresaleSummaryVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 预售订单 Mapper。
 * <p>
 * 两条自定义 SQL 都<b>直接读表并显式带 {@code deleted = 0}</b>（自定义 SQL 不会被
 * MyBatis-Plus 的逻辑删除改写）：一条用于取号（要含已删除记录），一条用于顶部统计。
 */
@Mapper
public interface PresaleOrderMapper extends BaseMapper<PresaleOrder> {

    /**
     * 取某天已用过的最大预售单流水号（含已删除记录，号不复用；只统计「前缀 + 纯数字」的编号）。
     *
     * @param prefix    形如 {@code PS20261220}
     * @param prefixLen 前缀长度
     */
    @Select("SELECT COALESCE(MAX(CAST(SUBSTRING(presale_no, #{prefixLen} + 1) AS UNSIGNED)), 0) "
            + "FROM presale_order "
            + "WHERE presale_no LIKE CONCAT(#{prefix}, '%') "
            + "  AND presale_no REGEXP CONCAT('^', #{prefix}, '[0-9]+$')")
    int maxNoSeq(@Param("prefix") String prefix, @Param("prefixLen") int prefixLen);

    /**
     * 顶部统计卡：
     * <ul>
     *   <li>total：预售单总数；</li>
     *   <li>pendingDeposit / depositPaid / pendingBalance / finishedCount：四种进行中 / 完成状态单数；</li>
     *   <li>depositReceived：已收定金合计（A / B / D，已收定金但还没取消的订单）；</li>
     *   <li>balancePending：待收尾款合计（A / B，货还没到或已到未付尾款的订单）；</li>
     *   <li>finishedAmount：已完成订单的成交总额（D）。</li>
     * </ul>
     */
    @Select("""
            SELECT COUNT(*)                                                                      AS total,
                   COALESCE(SUM(CASE WHEN status = 'P' THEN 1 ELSE 0 END), 0)                    AS pendingDeposit,
                   COALESCE(SUM(CASE WHEN status = 'A' THEN 1 ELSE 0 END), 0)                    AS depositPaid,
                   COALESCE(SUM(CASE WHEN status = 'B' THEN 1 ELSE 0 END), 0)                    AS pendingBalance,
                   COALESCE(SUM(CASE WHEN status = 'D' THEN 1 ELSE 0 END), 0)                    AS finishedCount,
                   COALESCE(SUM(CASE WHEN status IN ('A', 'B', 'D') THEN deposit_amount ELSE 0 END), 0) AS depositReceived,
                   COALESCE(SUM(CASE WHEN status IN ('A', 'B') THEN balance_amount ELSE 0 END), 0)      AS balancePending,
                   COALESCE(SUM(CASE WHEN status = 'D' THEN total_amount ELSE 0 END), 0)         AS finishedAmount
            FROM presale_order
            WHERE deleted = 0
            """)
    PresaleSummaryVO summary();
}
