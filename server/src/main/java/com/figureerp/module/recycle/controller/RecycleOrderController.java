package com.figureerp.module.recycle.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.recycle.dto.RecycleOrderQuery;
import com.figureerp.module.recycle.dto.RecycleOrderSaveRequest;
import com.figureerp.module.recycle.dto.RecycleOrderStatusRequest;
import com.figureerp.module.recycle.service.RecycleOrderService;
import com.figureerp.module.recycle.vo.RecycleOrderVO;
import com.figureerp.module.recycle.vo.RecycleSummaryVO;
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
 * 二手商品回收接口（回收系统 → 二手商品回收 / 新增回收单）。
 * <p>
 * 状态流转单独一个接口（{@code PUT /{id}/status}），不塞进编辑接口：
 * 录单与「验货收购 / 退回」是两件事，且收购要填最终打款金额，混在编辑里容易漏填。
 * <p>
 * 查询对所有登录用户开放（客服也要能查客户寄的货到没到）；
 * 新增 / 编辑 / 状态流转 / 删除只给销售岗或主管级及以上，权限校验在
 * {@link RecycleOrderService} 内部完成。
 */
@Tag(name = "二手商品回收", description = "回收单：建单 / 客户寄货 / 确认收货 / 验货收购或退回 / 打款记录")
@RestController
@RequestMapping("/api/recycle")
@RequiredArgsConstructor
public class RecycleOrderController {

    private final RecycleOrderService recycleOrderService;

    @Operation(summary = "分页查询回收单",
            description = "支持单号 / 客户 / 电话 / 商品名 / 快递单号模糊，按状态 / 成色 / 建单日期区间过滤")
    @GetMapping("/page")
    public Result<PageResult<RecycleOrderVO>> page(@Valid RecycleOrderQuery query) {
        return Result.success(recycleOrderService.page(query));
    }

    @Operation(summary = "回收单统计", description = "总数 / 待收货 / 待验货 / 已收购单数 / 累计打款金额")
    @GetMapping("/summary")
    public Result<RecycleSummaryVO> summary() {
        return Result.success(recycleOrderService.summary());
    }

    @Operation(summary = "回收单字典", description = "回收单状态、商品成色，供前端下拉使用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(recycleOrderService.dicts());
    }

    @Operation(summary = "回收单详情")
    @GetMapping("/{id}")
    public Result<RecycleOrderVO> detail(@PathVariable Long id) {
        return Result.success(recycleOrderService.detail(id));
    }

    @Operation(summary = "新增回收单",
            description = "单号留空自动生成（RC + yyyyMMdd + 4 位）；初始状态「待收货」")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody RecycleOrderSaveRequest req) {
        return Result.success("新增成功", recycleOrderService.create(req));
    }

    @Operation(summary = "编辑回收单", description = "仅「待收货」可编辑；传空表示清空对应可选项")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody RecycleOrderSaveRequest req) {
        recycleOrderService.update(id, req);
        return Result.success("保存成功", null);
    }

    @Operation(summary = "回收单状态流转",
            description = "确认收货 P→R、验货收购 R→D（必填 payAmount，写收购与打款时间）、"
                    + "验货退回 R→J（必填 rejectReason）、取消 P→X")
    @PutMapping("/{id}/status")
    public Result<Void> changeStatus(@PathVariable Long id, @Valid @RequestBody RecycleOrderStatusRequest req) {
        recycleOrderService.changeStatus(id, req);
        return Result.success("状态已更新", null);
    }

    @Operation(summary = "删除回收单", description = "仅「已取消」可删；逻辑删除")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        recycleOrderService.delete(id);
        return Result.success("删除成功", null);
    }
}
