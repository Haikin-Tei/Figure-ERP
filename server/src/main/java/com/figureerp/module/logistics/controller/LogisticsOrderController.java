package com.figureerp.module.logistics.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.logistics.dto.LogisticsOrderQuery;
import com.figureerp.module.logistics.dto.LogisticsOrderSaveRequest;
import com.figureerp.module.logistics.dto.LogisticsOrderStatusRequest;
import com.figureerp.module.logistics.dto.LogisticsReceiveRequest;
import com.figureerp.module.logistics.dto.LogisticsShipRequest;
import com.figureerp.module.logistics.dto.LogisticsTaskQuery;
import com.figureerp.module.logistics.service.LogisticsOrderService;
import com.figureerp.module.logistics.service.LogisticsTaskService;
import com.figureerp.module.logistics.vo.LogisticsOrderSummaryVO;
import com.figureerp.module.logistics.vo.LogisticsOrderVO;
import com.figureerp.module.logistics.vo.LogisticsTaskSummaryVO;
import com.figureerp.module.logistics.vo.LogisticsTaskVO;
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
 * 页面已改版为「混合物流任务列表」（LOD-09 / LOD-10）：把销售待发货、退货（回收单）待接收
 * 和已生成的物流单统一展示，操作列直接做「发货物流」（LOD-11）与「确认接收」（LOD-12）。
 * 原有物流单 CRUD / 状态流转（LOD-01~08）继续保留：详情、确认到达、编辑、取消与手工单兼容。
 * <p>
 * 查询对所有登录用户开放（客服、销售都要查包裹到哪了）；
 * 新增 / 编辑 / 删除 / 状态流转只给物流岗与管理级，权限校验在
 * {@link LogisticsOrderService} 内部完成。
 */
@Tag(name = "物流单", description = "发货运输单：混合任务列表 / 发货物流 / 退货确认接收 / 物流单维护")
@RestController
@RequestMapping("/api/logistics/orders")
@RequiredArgsConstructor
public class LogisticsOrderController {

    private final LogisticsOrderService logisticsOrderService;
    private final LogisticsTaskService logisticsTaskService;

    @Operation(summary = "物流任务混合列表",
            description = "销售订单待发货 + 物流单（C/T/A/X）+ 回收单待接收/已接收，按来源/状态/关键字/创建日期筛选，创建时间倒序")
    @GetMapping("/tasks")
    public Result<PageResult<LogisticsTaskVO>> tasks(@Valid LogisticsTaskQuery query) {
        return Result.success(logisticsTaskService.pageTasks(query));
    }

    @Operation(summary = "物流任务统计",
            description = "待发货 / 待接收 / 已接收 / 已创建 / 运输中 / 已到达 / 已取消 + 本月新增与本月到达")
    @GetMapping("/tasks/summary")
    public Result<LogisticsTaskSummaryVO> taskSummary() {
        return Result.success(logisticsTaskService.taskSummary());
    }

    @Operation(summary = "销售订单发货物流",
            description = "仅「待发货」销售单可发：生成物流单（运输中，来源=销售订单，明细按销售单快照）并回写销售单为已发货")
    @PostMapping("/ship")
    public Result<Long> ship(@Valid @RequestBody LogisticsShipRequest req) {
        return Result.success("已发货，物流单已生成", logisticsOrderService.shipFromSalesOrder(req));
    }

    @Operation(summary = "退货（回收单）确认接收",
            description = "物流单列表的待接收行使用：回收单 P 待收货 → R 待验货，可补录快递公司 / 快递单号；物流岗、销售岗或主管级及以上可操作")
    @PostMapping("/returns/{id}/receive")
    public Result<Void> confirmReturn(@PathVariable Long id,
                                      @Valid @RequestBody(required = false) LogisticsReceiveRequest req) {
        logisticsOrderService.confirmReturnReceipt(id, req);
        return Result.success("已确认接收，退货单进入待验货", null);
    }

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
