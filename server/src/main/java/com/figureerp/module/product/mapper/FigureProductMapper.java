package com.figureerp.module.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.figureerp.module.product.entity.FigureProduct;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface FigureProductMapper extends BaseMapper<FigureProduct> {

    /**
     * 取指定前缀下已用的最大流水号（没有则返回 0）。
     * <p>
     * 用原生 SQL 而不是 Wrapper，有两个原因：
     * <ol>
     *   <li>必须把<b>逻辑删除</b>的记录算进来 —— {@code uk_code} 是物理唯一索引，
     *       已删除商品仍占着编码，跳过它们就会生成重复 SKU 直接插入失败；</li>
     *   <li>要按数字比大小，不能按字符串：{@code FP1000000} 字典序小于 {@code FP999999}。</li>
     * </ol>
     * 只统计「前缀 + 纯数字」的编码，用户手填的 {@code GSC-001} 之类不参与取号。
     */
    @Select("SELECT COALESCE(MAX(CAST(SUBSTRING(code, #{prefixLen} + 1) AS UNSIGNED)), 0) "
            + "FROM figure_product "
            + "WHERE code LIKE CONCAT(#{prefix}, '%') "
            + "  AND code REGEXP CONCAT('^', #{prefix}, '[0-9]+$')")
    int maxCodeSeq(@Param("prefix") String prefix, @Param("prefixLen") int prefixLen);
}
