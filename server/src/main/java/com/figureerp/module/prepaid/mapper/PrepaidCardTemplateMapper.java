package com.figureerp.module.prepaid.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.figureerp.module.prepaid.entity.PrepaidCardTemplate;
import com.figureerp.module.prepaid.vo.PrepaidTemplateSummaryVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 储值卡模板 Mapper。
 * <p>
 * 统计用自定义 SQL 直接读表并显式带 {@code deleted = 0}
 * （自定义 SQL 不会被 MyBatis-Plus 逻辑删除改写）。
 */
@Mapper
public interface PrepaidCardTemplateMapper extends BaseMapper<PrepaidCardTemplate> {

    /**
     * 模板顶部统计：总数 / 启用 / 停用 / 长期有效。
     * <p>
     * 长期有效按 validity_months IS NULL 统计（含停用模板）。
     */
    @Select("""
            SELECT COUNT(*)                                                              AS total,
                   COALESCE(SUM(CASE WHEN status = 1 THEN 1 ELSE 0 END), 0)              AS enabled,
                   COALESCE(SUM(CASE WHEN status = 0 THEN 1 ELSE 0 END), 0)              AS disabled,
                   COALESCE(SUM(CASE WHEN validity_months IS NULL THEN 1 ELSE 0 END), 0) AS longTerm
            FROM prepaid_card_template
            WHERE deleted = 0
            """)
    PrepaidTemplateSummaryVO summary();
}
