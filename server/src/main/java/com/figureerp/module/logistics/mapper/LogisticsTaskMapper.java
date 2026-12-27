package com.figureerp.module.logistics.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 物流单列表「混合任务」查询 Mapper（SQL 在 resources/mapper/LogisticsTaskMapper.xml）。
 * <p>
 * 一条 SQL 把三类行 UNION ALL 起来再分页 / 计数，保证排序与分页在数据库侧一次完成：
 * 销售订单待发货（虚拟行）、物流单（销售来源 / 手工历史单）、回收单待收货 / 待验货。
 * 只读，不写任何表。
 */
@Mapper
public interface LogisticsTaskMapper {

    List<LogisticsTaskRow> pageTasks(@Param("keyword") String keyword,
                                     @Param("status") String status,
                                     @Param("sourceType") String sourceType,
                                     @Param("start") LocalDateTime start,
                                     @Param("end") LocalDateTime end,
                                     @Param("offset") long offset,
                                     @Param("size") long size);

    long countTasks(@Param("keyword") String keyword,
                    @Param("status") String status,
                    @Param("sourceType") String sourceType,
                    @Param("start") LocalDateTime start,
                    @Param("end") LocalDateTime end);
}
