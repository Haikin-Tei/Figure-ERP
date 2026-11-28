package com.figureerp.module.stock.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.stock.dto.InboundQuery;
import com.figureerp.module.stock.dto.InboundSaveRequest;
import com.figureerp.module.stock.service.InboundService;
import com.figureerp.module.stock.vo.InboundOrderVO;
import com.figureerp.module.stock.vo.InboundSummaryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 出入库记录接口（库存管理 → 出入库记录 页面使用）。
 * <p>
 * 一张单表承载两个方向，靠 direction 区分：
 * 入库有「待入库 → 确认入库」两步，出库保存即扣库存、只有作废。
 * 查询对所有登录用户开放；新增/编辑/删除/确认/作废需要管理员或主管，
 * 权限校验在 {@link InboundService} 内部完成。
 * <p>
 * 路径保持 /api/inbound 不变：表名与前端调用都在用这个名字，
 * 为了「改名」把接口路径一起换掉，收益只会体现在文档上，风险却落在所有调用方。
 */
@Tag(name = "出入库记录", description = "出入库单：单号/方向/仓库/货架/供应商/手办明细的查询与维护")
@RestController
@RequestMapping("/api/inbound")
@RequiredArgsConstructor
public class InboundController {

    private final InboundService inboundService;

    @Operation(summary = "分页查询出入库单", description = "支持单号/供应商/经办人/手办名称模糊，按方向/仓库/状态/类型/日期区间过滤")
    @GetMapping("/page")
    public Result<PageResult<InboundOrderVO>> page(@Valid InboundQuery q) {
        return Result.success(inboundService.page(q));
    }

    @Operation(summary = "出入库单详情", description = "返回主表 + 手办明细")
    @GetMapping("/{id}")
    public Result<InboundOrderVO> detail(@PathVariable Long id) {
        return Result.success(inboundService.detail(id));
    }

    @Operation(summary = "出入库统计", description = "待入库单数 + 本月入库/出库的单数、件数、金额")
    @GetMapping("/summary")
    public Result<InboundSummaryVO> summary() {
        return Result.success(inboundService.summary());
    }

    @Operation(summary = "出入库字典", description = "方向、入库类型、出库类型、状态，供前端下拉框使用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(inboundService.dicts());
    }

    @Operation(summary = "新增出入库单",
            description = "direction=IN 时落为待入库，需要再确认；direction=OUT 时直接扣库存并生效")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody InboundSaveRequest req) {
        return Result.success("新增成功", inboundService.create(req));
    }

    @Operation(summary = "编辑出入库单", description = "仅入库方向的待入库单可编辑；出库单已生效，请作废后重开")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody InboundSaveRequest req) {
        inboundService.update(id, req);
        return Result.success("保存成功", null);
    }

    @Operation(summary = "删除出入库单", description = "仅待入库可删；逻辑删除，明细一并删除")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        inboundService.delete(id);
        return Result.success("删除成功", null);
    }

    @Operation(summary = "确认入库", description = "待入库 → 已入库，同时累加库存；出库单无此步")
    @PutMapping("/{id}/confirm")
    public Result<Void> confirm(@PathVariable Long id) {
        inboundService.confirm(id);
        return Result.success("已确认入库", null);
    }

    @Operation(summary = "作废出入库单", description = "已生效的单据作废时会把库存回退或加回；转储生成的记录请到转储页作废")
    @PutMapping("/{id}/cancel")
    public Result<Void> cancel(@PathVariable Long id) {
        inboundService.cancel(id);
        return Result.success("已作废", null);
    }
}
