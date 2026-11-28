package com.figureerp.module.logistics.controller;

import com.figureerp.common.dto.ApproveRequest;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.logistics.dto.PriceChangeQuery;
import com.figureerp.module.logistics.dto.PriceChangeSubmitRequest;
import com.figureerp.module.logistics.service.LogisticsPriceChangeService;
import com.figureerp.module.logistics.vo.PriceChangeSummaryVO;
import com.figureerp.module.logistics.vo.PriceChangeVO;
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
 * 物流价格变更单接口（审批流）。
 * <p>
 * 五个写动作（新增 / 修改 / 删除 / 启停 / 批量设置全国价）统一走 {@code POST /price-changes}，
 * 差别只在 {@code changeType} 与明细里的 {@code action}。
 * <p>
 * 权限：只有物流岗（物流专员 / 物流主管）与管理层能访问；审批人由单子上的
 * {@code requiredLevel} 决定，且不能审批自己提交的单 —— 判定集中在
 * {@link LogisticsPriceChangeService#canApprove}。
 */
@Tag(name = "物流价格变更（审批）",
        description = "发起价格变更、审批、撤销、查询与统计；提交后旧价立即停用，审批通过才写入新价")
@RestController
@RequestMapping("/api/logistics/price-changes")
@RequiredArgsConstructor
public class LogisticsPriceChangeController {

    private final LogisticsPriceChangeService changeService;

    @Operation(summary = "分页查询变更单",
            description = "支持状态 / 类型 / 供应商 / 关键字；onlyMine 只看我提交的，onlyPendingForMe 只看等我审的")
    @GetMapping("/page")
    public Result<PageResult<PriceChangeVO>> page(@Valid PriceChangeQuery query) {
        return Result.success(changeService.page(query));
    }

    @Operation(summary = "变更单统计", description = "总数 / 待审批总数 / 等我审批 / 本月通过 / 本月驳回")
    @GetMapping("/summary")
    public Result<PriceChangeSummaryVO> summary() {
        return Result.success(changeService.summary());
    }

    @Operation(summary = "变更字典", description = "变更类型、单据状态、明细动作")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(changeService.dicts());
    }

    @Operation(summary = "变更单详情", description = "含明细的改前 / 改后对比与差异行")
    @GetMapping("/{id}")
    public Result<PriceChangeVO> detail(@PathVariable Long id) {
        return Result.success(changeService.detail(id));
    }

    @Operation(summary = "提交变更",
            description = "一次提交 = 一张单；提交后涉及的旧价立即停用，审批通过才写入新价")
    @PostMapping
    public Result<Long> submit(@Valid @RequestBody PriceChangeSubmitRequest request) {
        return Result.success("已提交，等待审批", changeService.submit(request));
    }

    @Operation(summary = "审批变更单", description = "A 通过 / R 驳回（驳回必须填原因）；不能审批自己提交的单")
    @PutMapping("/{id}/approve")
    public Result<Void> approve(@PathVariable Long id, @Valid @RequestBody ApproveRequest request) {
        changeService.approve(id, request);
        return Result.success("审批完成", null);
    }

    @Operation(summary = "撤销变更单", description = "仅申请人本人、仅待审批状态；撤销后旧价状态还原")
    @PutMapping("/{id}/cancel")
    public Result<Void> cancel(@PathVariable Long id) {
        changeService.cancel(id);
        return Result.success("已撤销", null);
    }
}
