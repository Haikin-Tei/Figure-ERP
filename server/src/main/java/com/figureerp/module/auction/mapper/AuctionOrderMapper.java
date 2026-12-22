package com.figureerp.module.auction.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.figureerp.module.auction.entity.AuctionOrder;
import com.figureerp.module.auction.vo.AuctionSummaryVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 拍卖订单 Mapper。
 * <p>
 * 两条自定义 SQL 都<b>直接读表并显式带 {@code deleted = 0}</b>（自定义 SQL 不会被
 * MyBatis-Plus 的逻辑删除改写）：一条用于取号（要含已删除记录），一条用于顶部统计。
 */
@Mapper
public interface AuctionOrderMapper extends BaseMapper<AuctionOrder> {

    /**
     * 取某天已用过的最大拍卖单流水号。
     * <p>
     * 逻辑删除的记录也要算进去：已删单占用过的号不再复用，避免对账 / 客服查单时指到另一张单；
     * 只统计「前缀 + 纯数字」的编号，手填的非规范单号不参与取号。
     *
     * @param prefix    形如 {@code AU20261220}
     * @param prefixLen 前缀长度
     */
    @Select("SELECT COALESCE(MAX(CAST(SUBSTRING(auction_no, #{prefixLen} + 1) AS UNSIGNED)), 0) "
            + "FROM auction_order "
            + "WHERE auction_no LIKE CONCAT(#{prefix}, '%') "
            + "  AND auction_no REGEXP CONCAT('^', #{prefix}, '[0-9]+$')")
    int maxNoSeq(@Param("prefix") String prefix, @Param("prefixLen") int prefixLen);

    /**
     * 顶部统计卡：总数 / 待发货 / 已完成单数 / 累计成交额。
     * <p>
     * 累计成交额只统计未取消（P / S / D）的订单：取消单没产生成交，不计入。
     */
    @Select("""
            SELECT COUNT(*)                                                                  AS total,
                   COALESCE(SUM(CASE WHEN status = 'P' THEN 1 ELSE 0 END), 0)                AS pendingShip,
                   COALESCE(SUM(CASE WHEN status = 'D' THEN 1 ELSE 0 END), 0)                AS finishedCount,
                   COALESCE(SUM(CASE WHEN status IN ('P', 'S', 'D') THEN total_amount ELSE 0 END), 0) AS totalAmount
            FROM auction_order
            WHERE deleted = 0
            """)
    AuctionSummaryVO summary();
}
