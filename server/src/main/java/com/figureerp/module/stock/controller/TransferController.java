package com.figureerp.module.stock.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.stock.dto.TransferApproveRequest;
import com.figureerp.module.stock.dto.TransferQuery;
import com.figureerp.module.stock.dto.TransferSaveRequest;
import com.figureerp.module.stock.service.TransferService;
import com.figureerp.module.stock.vo.TransferOrderVO;
import com.figureerp.module.stock.vo.TransferSummaryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 转储接口（库存管理 → 转储 页面使用）。
 * <p>
 * 转储是库位之间的库存搬家（源减目标增，总量不变），v2.38 起走审批流：
 * 新建只生成「待审核」申请（不动库存）→ 主管级及以上审核（通过 → 转储中 / 驳回 → 已驳回）
 * → 物流岗或管理级点击「转储完成」才真正变动库存并生成台账；作废会把两端库存回滚（仅已转储）。
 * 查询对登录用户开放，权限校验在 {@link TransferService} 内部完成。
 */
@Tag(name = "转储", description = "库位之间的库存转移：源仓库/货架 → 目标仓库/货架")
@RestController
@RequestMapping("/api/transfer")
@RequiredArgsConstructor
public class TransferController {

    private final TransferService transferService;

    @Operation(summary = "分页查询转储单", description = "支持单号/经办人/备注/手办名称模糊，按源仓库/目标仓库/状态/日期区间过滤")
    @GetMapping("/page")
    public Result<PageResult<TransferOrderVO>> page(@Valid TransferQuery q) {
        return Result.success(transferService.page(q));
    }

    @Operation(summary = "转储单详情", description = "返回主表 + 手办明细")
    @GetMapping("/{id}")
    public Result<TransferOrderVO> detail(@PathVariable Long id) {
        return Result.success(transferService.detail(id));
    }

    @Operation(summary = "转储统计", description = "全量单数 + 待审核 / 转储中单数 + 本月已完成转储的单数、件数、成本")
    @GetMapping("/summary")
    public Result<TransferSummaryVO> summary() {
        return Result.success(transferService.summary());
    }

    @Operation(summary = "转储字典", description = "状态，供前端下拉框使用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(transferService.dicts());
    }

    @Operation(summary = "新建转储申请", description = "落「待审核」，不动库存；审核通过后才进入转储中")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody TransferSaveRequest req) {
        return Result.success("已提交转储申请，等待审核", transferService.create(req));
    }

    @Operation(summary = "审核转储单", description = "主管级及以上：通过 → 转储中 / 驳回 → 已驳回（驳回必填原因）")
    @PutMapping("/{id}/approve")
    public Result<Void> approve(@PathVariable Long id, @Valid @RequestBody TransferApproveRequest req) {
        boolean approved = transferService.approve(id, req);
        return Result.success(approved ? "审核通过，转储单进入「转储中」" : "已驳回该转储单", null);
    }

    @Operation(summary = "转储完成", description = "物流岗或管理级：扣减源库位、增加目标库位并生成两条台账")
    @PutMapping("/{id}/complete")
    public Result<Void> complete(@PathVariable Long id) {
        transferService.complete(id);
        return Result.success("转储完成，库存已更新", null);
    }

    @Operation(summary = "作废转储单", description = "转储中直接作废（不动库存）；已转储按明细反向回滚两端库存并作废台账")
    @PutMapping("/{id}/cancel")
    public Result<Void> cancel(@PathVariable Long id) {
        transferService.cancel(id);
        return Result.success("已作废", null);
    }
}
