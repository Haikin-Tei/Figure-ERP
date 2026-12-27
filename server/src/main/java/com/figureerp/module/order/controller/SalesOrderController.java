package com.figureerp.module.order.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.order.dto.SalesOrderApprovalRequest;
import com.figureerp.module.order.dto.SalesOrderQuery;
import com.figureerp.module.order.dto.SalesOrderSaveRequest;
import com.figureerp.module.order.dto.SalesOrderStatusRequest;
import com.figureerp.module.order.service.SalesOrderService;
import com.figureerp.module.order.vo.CustomerPurchaseHistoryVO;
import com.figureerp.module.order.vo.SalesOrderSummaryVO;
import com.figureerp.module.order.vo.SalesOrderVO;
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
 * 销售订单接口（订单管理 → 所有订单 页面使用）。
 * <p>
 * 状态流转单独一个接口（{@code PUT /{id}/status}），不塞进保存接口：
 * 录单和「货发出去了」是两件事，混在一起容易出现「编辑一下备注顺便把状态改乱」。
 * <p>
 * 查询对所有登录用户开放（客服、财务都要查单）；
 * 新增 / 编辑 / 删除 / 状态流转只给销售岗与管理级，
 * 权限校验在 {@link SalesOrderService} 内部完成。
 */
@Tag(name = "销售订单", description = "全渠道订单：单号/渠道/客户/商品明细/金额/状态流转")
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class SalesOrderController {

    private final SalesOrderService salesOrderService;

    @Operation(summary = "分页查询订单",
            description = "支持订单号 / 客户 / 电话 / 商品名模糊，按渠道 / 状态 / 下单日期区间 / 大客户 id 过滤，下单时间倒序")
    @GetMapping("/page")
    public Result<PageResult<SalesOrderVO>> page(@Valid SalesOrderQuery query) {
        return Result.success(salesOrderService.page(query));
    }

    @Operation(summary = "订单统计", description = "订单总数 / 待发货 / 待审批 / 本月订单数 / 本月销售额（排除已取消、已驳回）")
    @GetMapping("/summary")
    public Result<SalesOrderSummaryVO> summary() {
        return Result.success(salesOrderService.summary());
    }

    @Operation(summary = "订单字典", description = "销售渠道、订单状态，供前端下拉使用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(salesOrderService.dicts());
    }

    @Operation(summary = "订单详情", description = "返回主表 + 商品明细")
    @GetMapping("/{id}")
    public Result<SalesOrderVO> detail(@PathVariable Long id) {
        return Result.success(salesOrderService.detail(id));
    }

    @Operation(summary = "大客户购买记录",
            description = "大客户页面「查看购买记录」用：一次返回汇总 + 订单 + 每单明细；"
                    + "汇总不含已取消单，列表里保留并标注已取消；单次最多 200 笔")
    @GetMapping("/purchase-history/{customerId}")
    public Result<CustomerPurchaseHistoryVO> purchaseHistory(@PathVariable Long customerId) {
        return Result.success(salesOrderService.purchaseHistory(customerId));
    }

    @Operation(summary = "新增订单",
            description = "单号留空自动生成（SO + yyyyMMdd + 4 位）；金额按明细重算；"
                    + "明细均不低于商品建议零售价时初始状态「待发货」，任一行低于建议零售价则进入「待审批」")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody SalesOrderSaveRequest req) {
        return Result.success("新增成功", salesOrderService.create(req));
    }

    @Operation(summary = "编辑订单",
            description = "仅「待发货」可编辑；明细整体替换；金额重算；编辑后出现低于建议零售价的明细会重新进入「待审批」")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody SalesOrderSaveRequest req) {
        salesOrderService.update(id, req);
        return Result.success("保存成功", null);
    }

    @Operation(summary = "订单状态流转",
            description = "发货 P→S、完成 S→D、取消 P/S/X→X；待审批只能取消 X，通过 / 驳请走审批接口；单向不可回退，备注会追加留痕")
    @PutMapping("/{id}/status")
    public Result<Void> changeStatus(@PathVariable Long id, @Valid @RequestBody SalesOrderStatusRequest req) {
        salesOrderService.changeStatus(id, req);
        return Result.success("状态已更新", null);
    }

    @Operation(summary = "订单审批",
            description = "低价单审批（仅「待审批」W）：通过 → P 待发货；驳回 → R 已驳回（原因必填）；仅主管级及以上可操作")
    @PutMapping("/{id}/approval")
    public Result<Void> approve(@PathVariable Long id, @Valid @RequestBody SalesOrderApprovalRequest req) {
        salesOrderService.approve(id, req);
        return Result.success(Boolean.TRUE.equals(req.getApproved()) ? "已审批通过" : "已驳回", null);
    }

    @Operation(summary = "删除订单", description = "待审批 / 待发货 / 已驳回 / 已取消可删；逻辑删除，明细一并删除")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        salesOrderService.delete(id);
        return Result.success("删除成功", null);
    }
}
