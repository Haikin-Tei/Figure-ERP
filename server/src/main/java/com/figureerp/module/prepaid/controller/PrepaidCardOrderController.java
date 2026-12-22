package com.figureerp.module.prepaid.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.prepaid.dto.PrepaidOrderCancelRequest;
import com.figureerp.module.prepaid.dto.PrepaidOrderCreateRequest;
import com.figureerp.module.prepaid.dto.PrepaidOrderQuery;
import com.figureerp.module.prepaid.service.PrepaidCardOrderService;
import com.figureerp.module.prepaid.vo.PrepaidOrderSummaryVO;
import com.figureerp.module.prepaid.vo.PrepaidOrderVO;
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
 * 储值卡购买记录 / 客户购买储值卡接口（储值卡充值 → 储值卡充值购买记录 / 客户购买储值卡）。
 * <p>
 * 查询对所有登录用户开放（客服也要能核对客户卡的状态与到期时间）；
 * 售卡 / 申请延期 / 作废 / 删除限销售岗或主管级及以上，权限校验在
 * {@link PrepaidCardOrderService} 内部完成。
 */
@Tag(name = "储值卡购买记录", description = "客户购买储值卡：售卡下单 / 购买记录查询 / 一次延期 / 作废 / 删除")
@RestController
@RequestMapping("/api/prepaid/order")
@RequiredArgsConstructor
public class PrepaidCardOrderController {

    private final PrepaidCardOrderService orderService;

    @Operation(summary = "分页查询购买记录",
            description = "关键字匹配订单号 / 卡号 / 客户 / 电话 / 模板名称；按显示状态（A生效中 E已过期 L长期有效 C已作废 R已退卡）、模板、购买日期过滤")
    @GetMapping("/page")
    public Result<PageResult<PrepaidOrderVO>> page(@Valid PrepaidOrderQuery query) {
        return Result.success(orderService.page(query));
    }

    @Operation(summary = "购买记录统计",
            description = "总数 / 生效中 / 已过期 / 长期有效 / 已作废 / 累计实收 / 累计赠送 / 已退卡 / 累计退卡金额")
    @GetMapping("/summary")
    public Result<PrepaidOrderSummaryVO> summary() {
        return Result.success(orderService.summary());
    }

    @Operation(summary = "购买记录状态字典",
            description = "显示状态：A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡，供筛选下拉使用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(orderService.dicts());
    }

    @Operation(summary = "购买记录详情")
    @GetMapping("/{id}")
    public Result<PrepaidOrderVO> detail(@PathVariable Long id) {
        return Result.success(orderService.detail(id));
    }

    @Operation(summary = "客户购买储值卡（售卡下单）",
            description = "销售岗或主管级及以上；只能选启用中的模板；订单号 PC+yyyyMMdd+4位、卡号 CD+yyyyMMdd+4位由后端生成")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody PrepaidOrderCreateRequest req) {
        return Result.success("售卡成功", orderService.create(req));
    }

    @Operation(summary = "申请一次延期",
            description = "每张卡只能申请一次；按快照的可延期月数顺延到期时间；长期有效 / 不可延期 / 已作废 / 已延期过的卡会被拒绝")
    @PutMapping("/{id}/extend")
    public Result<Void> extend(@PathVariable Long id) {
        orderService.extend(id);
        return Result.success("延期成功", null);
    }

    @Operation(summary = "作废储值卡",
            description = "仅生效中的卡可作废，记录作废时间与原因；作废后不可恢复")
    @PutMapping("/{id}/cancel")
    public Result<Void> cancel(@PathVariable Long id,
                               @Valid @RequestBody(required = false) PrepaidOrderCancelRequest req) {
        orderService.cancel(id, req);
        return Result.success("已作废", null);
    }

    @Operation(summary = "删除售卡订单", description = "仅「已作废」可删；逻辑删除")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        orderService.delete(id);
        return Result.success("删除成功", null);
    }
}
