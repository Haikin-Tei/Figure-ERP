package com.figureerp.module.prepaid.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.figureerp.module.prepaid.entity.PrepaidCardFlow;
import org.apache.ibatis.annotations.Mapper;

/** 储值卡售后流水（消费 / 退货回退 / 退卡）Mapper。 */
@Mapper
public interface PrepaidCardFlowMapper extends BaseMapper<PrepaidCardFlow> {
}
