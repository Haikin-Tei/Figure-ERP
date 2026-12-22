package com.figureerp.module.recycle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.figureerp.module.recycle.entity.RecycleOrder;
import com.figureerp.module.recycle.vo.RecycleSummaryVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 回收单 Mapper。
 * <p>
 * 两条自定义 SQL 都<b>直接读表并显式带 {@code deleted = 0}</b>（自定义 SQL 不会被
 * MyBatis-Plus 的逻辑删除改写）：一条用于取号（要含已删除记录），一条用于顶部统计。
 */
@Mapper
public interface RecycleOrderMapper extends BaseMapper<RecycleOrder> {

    /**
     * 取某天已用过的最大回收单流水号。
     * <p>
     * 用原生 SQL 有两个原因：
     * <ol>
     *   <li>要按数字比大小，不能按字符串：{@code RC202612199999} 字典序小于 {@code RC2026121910000}；</li>
     *   <li><b>逻辑删除的记录也要算进去</b>：已删单占用过的号不再复用，避免回收单号重复
     *       导致对账 / 客服查单时指到另一张单。</li>
     * </ol>
     * 只统计「前缀 + 纯数字」的编号，手填的非规范单号不参与取号。
     *
     * @param prefix    形如 {@code RC20261219}
     * @param prefixLen 前缀长度
     */
    @Select("SELECT COALESCE(MAX(CAST(SUBSTRING(recycle_no, #{prefixLen} + 1) AS UNSIGNED)), 0) "
            + "FROM recycle_order "
            + "WHERE recycle_no LIKE CONCAT(#{prefix}, '%') "
            + "  AND recycle_no REGEXP CONCAT('^', #{prefix}, '[0-9]+$')")
    int maxNoSeq(@Param("prefix") String prefix, @Param("prefixLen") int prefixLen);

    /**
     * 顶部统计卡：总数 / 待收货 / 待验货 / 已收购单数 / 累计打款金额。
     * <p>
     * 累计打款只统计「已收购」（D）的单：退回（J）与取消（X）没付钱，待收货 / 待验货还没谈定。
     */
    @Select("""
            SELECT COUNT(*)                                                                  AS total,
                   COALESCE(SUM(CASE WHEN status = 'P' THEN 1 ELSE 0 END), 0)                AS pendingReceive,
                   COALESCE(SUM(CASE WHEN status = 'R' THEN 1 ELSE 0 END), 0)                AS pendingInspect,
                   COALESCE(SUM(CASE WHEN status = 'D' THEN 1 ELSE 0 END), 0)                AS purchasedCount,
                   COALESCE(SUM(CASE WHEN status = 'D' THEN pay_amount ELSE 0 END), 0)       AS purchasedAmount
            FROM recycle_order
            WHERE deleted = 0
            """)
    RecycleSummaryVO summary();
}
