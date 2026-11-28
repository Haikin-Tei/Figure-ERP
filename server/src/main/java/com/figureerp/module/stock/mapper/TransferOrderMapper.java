package com.figureerp.module.stock.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.figureerp.module.stock.entity.TransferOrder;
import org.apache.ibatis.annotations.Mapper;

/**
 * 转储单 Mapper，常规 CRUD 由 MyBatis-Plus 提供。
 */
@Mapper
public interface TransferOrderMapper extends BaseMapper<TransferOrder> {
}
