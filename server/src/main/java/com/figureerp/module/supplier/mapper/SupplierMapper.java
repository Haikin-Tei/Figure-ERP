package com.figureerp.module.supplier.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.figureerp.module.supplier.entity.Supplier;
import org.apache.ibatis.annotations.Mapper;

/** 供应商档案表 Mapper */
@Mapper
public interface SupplierMapper extends BaseMapper<Supplier> {
}
