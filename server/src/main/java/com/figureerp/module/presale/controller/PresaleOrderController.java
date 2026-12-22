package com.figureerp.module.presale.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.presale.dto.PresaleOrderQuery;
import com.figureerp.module.presale.dto.PresaleOrderSaveRequest;
import com.figureerp.module.presale.dto.PresaleOrderStatusRequest;
import com.figureerp.module.presale.service.PresaleOrderService;
import com.figureerp.module.presale.vo.PresaleOrderVO;
import com.figureerp.module.presale.vo.PresaleSummaryVO;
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
 * 预售订单接口（订单管理 → 预售订单 / 新增预售订单）。
 * <p>
 * 新货预告的预售单：先收定金，到货后通知补尾款，收齐尾款完成；
 * 状态 P 待付定金 → A 已付定金（待到货）→ B 待付尾款（货到）→ D 已完成，未完成前可取消成 X。
 * <b>交期不定、不受时效影响</b>：没有任何按时间过期 / 自动取消的逻辑。
 * <p>
 * 查询对所有登录用户开放；新增 / 编辑 / 状态流转 / 删除只给销售岗与主管级及以上，
 * 权限校验在 {@link PresaleOrderService} 内部完成。
 */
@Tag(name = "预售订单", description = "新货预告预售：定金 / 尾款 / 到货说明 / 状态流转")
@RestController
@RequestMapping("/api/presale-orders")
@RequiredArgsConstructor
public class PresaleOrderController {

    private final PresaleOrderService presaleOrderService;

    @Operation(summary = "分页查询预售订单",
            description = "支持单号 / 商品 / 客户 / 电话模糊，按状态 / 预售日期区间过滤，预售下单时间倒序")
    @GetMapping("/page")
    public Result<PageResult<PresaleOrderVO>> page(@Valid PresaleOrderQuery query) {
        return Result.success(presaleOrderService.page(query));
    }

    @Operation(summary = "预售订单统计",
            description = "总数 / 待付定金 / 待付尾款 / 已完成 / 已收定金 / 待收尾款 / 已完成成交额")
    @GetMapping("/summary")
    public Result<PresaleSummaryVO> summary() {
        return Result.success(presaleOrderService.summary());
    }

    @Operation(summary = "预售订单字典", description = "预售订单状态，供前端下拉使用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(presaleOrderService.dicts());
    }

    @Operation(summary = "预售订单详情")
    @GetMapping("/{id}")
    public Result<PresaleOrderVO> detail(@PathVariable Long id) {
        return Result.success(presaleOrderService.detail(id));
    }

    @Operation(summary = "新增预售订单",
            description = "单号留空自动生成（PS + yyyyMMdd + 4 位）；总额 = 预售价 × 件数，尾款 = 总额 − 定金；初始状态「待付定金」")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody PresaleOrderSaveRequest req) {
        return Result.success("新增成功", presaleOrderService.create(req));
    }

    @Operation(summary = "编辑预售订单",
            description = "待付定金 / 已付定金 / 待付尾款可编辑；单号保留原值；金额重算")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody PresaleOrderSaveRequest req) {
        presaleOrderService.update(id, req);
        return Result.success("保存成功", null);
    }

    @Operation(summary = "预售订单状态流转",
            description = "收定金 P→A、到货 A→B、收尾款 B→D、取消 P/A/B→X；单向不可回退，备注追加留痕")
    @PutMapping("/{id}/status")
    public Result<Void> changeStatus(@PathVariable Long id, @Valid @RequestBody PresaleOrderStatusRequest req) {
        presaleOrderService.changeStatus(id, req);
        return Result.success("状态已更新", null);
    }

    @Operation(summary = "删除预售订单", description = "仅「待付定金」与「已取消」可删；逻辑删除")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        presaleOrderService.delete(id);
        return Result.success("删除成功", null);
    }
}
