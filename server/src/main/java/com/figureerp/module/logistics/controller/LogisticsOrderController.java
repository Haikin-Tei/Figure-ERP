package com.figureerp.module.logistics.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.logistics.dto.LogisticsOrderQuery;
import com.figureerp.module.logistics.dto.LogisticsOrderSaveRequest;
import com.figureerp.module.logistics.dto.LogisticsOrderStatusRequest;
import com.figureerp.module.logistics.service.LogisticsOrderService;
import com.figureerp.module.logistics.vo.LogisticsOrderSummaryVO;
import com.figureerp.module.logistics.vo.LogisticsOrderVO;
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
 * 物流单接口（物流管理 → 物流单列表 页面使用）。
 * <p>
 * 状态流转单独一个接口（{@code PUT /{id}/status}），不塞进保存接口：
 * 录单和「包裹交给快递了」是两件事，混在一起容易出现「编辑一下备注顺便把状态改乱」。
 * <p>
 * 查询对所有登录用户开放（客服、销售都要查包裹到哪了）；
 * 新增 / 编辑 / 删除 / 状态流转只给物流岗与管理级，权限校验在
 * {@link LogisticsOrderService} 内部完成。
 */
@Tag(name = "物流单", description = "发货运输单：单号/供应商/运单号/收发地址/手办明细/状态流转")
@RestController
@RequestMapping("/api/logistics/orders")
@RequiredArgsConstructor
public class LogisticsOrderController {

    private final LogisticsOrderService logisticsOrderService;

    @Operation(summary = "分页查询物流单",
            description = "支持单号/运单号/收件人/电话/商品名模糊，按状态/供应商/创建日期区间过滤，创建时间倒序")
    @GetMapping("/page")
    public Result<PageResult<LogisticsOrderVO>> page(@Valid LogisticsOrderQuery query) {
        return Result.success(logisticsOrderService.page(query));
    }

    @Operation(summary = "物流单统计", description = "已创建/运输中/已到达/已取消单数 + 本月新增与本月到达")
    @GetMapping("/summary")
    public Result<LogisticsOrderSummaryVO> summary() {
        return Result.success(logisticsOrderService.summary());
    }

    @Operation(summary = "物流单字典", description = "物流供应商、状态、已配置的发货地，供前端下拉使用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(logisticsOrderService.dicts());
    }

    @Operation(summary = "物流单详情", description = "返回主表 + 手办明细")
    @GetMapping("/{id}")
    public Result<LogisticsOrderVO> detail(@PathVariable Long id) {
        return Result.success(logisticsOrderService.detail(id));
    }

    @Operation(summary = "新增物流单",
            description = "单号留空自动生成（LO + yyyyMMdd + 4 位）；件数与重量按明细重算；初始状态「已创建」")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody LogisticsOrderSaveRequest req) {
        return Result.success("新增成功", logisticsOrderService.create(req));
    }

    @Operation(summary = "编辑物流单", description = "仅「已创建」可编辑；明细整体替换")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody LogisticsOrderSaveRequest req) {
        logisticsOrderService.update(id, req);
        return Result.success("保存成功", null);
    }

    @Operation(summary = "物流单状态流转",
            description = "发货 C→T、确认到达 T→A、取消 C/T→X；单向不可回退，备注会追加到单据留痕")
    @PutMapping("/{id}/status")
    public Result<Void> changeStatus(@PathVariable Long id, @Valid @RequestBody LogisticsOrderStatusRequest req) {
        logisticsOrderService.changeStatus(id, req);
        return Result.success("状态已更新", null);
    }

    @Operation(summary = "删除物流单", description = "仅「已创建」可删；逻辑删除，明细一并删除")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        logisticsOrderService.delete(id);
        return Result.success("删除成功", null);
    }
}
