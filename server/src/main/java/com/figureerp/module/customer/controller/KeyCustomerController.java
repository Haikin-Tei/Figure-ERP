package com.figureerp.module.customer.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.customer.dto.KeyCustomerQuery;
import com.figureerp.module.customer.dto.KeyCustomerSaveRequest;
import com.figureerp.module.customer.service.KeyCustomerService;
import com.figureerp.module.customer.vo.KeyCustomerOptionVO;
import com.figureerp.module.customer.vo.KeyCustomerSummaryVO;
import com.figureerp.module.customer.vo.KeyCustomerVO;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 大客户目录接口：档案维护 + 停止维护 + 下拉 + 字典 + 统计。
 * <p>
 * <b>没有删除接口</b>：客户成过交就与订单绑定，删档案会让历史购买记录断链，
 * 用「停止维护」（{@code PUT /{id}/status}）代替。
 * <p>
 * 「客户买过什么」不在这个控制器里：订单归属订单模块，
 * 见 {@code GET /api/orders/purchase-history/{customerId}}。
 * <p>
 * 权限细节在 {@link KeyCustomerService}：查询全员开放，
 * 新增编辑限销售岗或主管级，停止维护限主管级。
 */
@Tag(name = "大客户目录", description = "大客户档案维护、停止维护、下拉选项、字典、统计")
@RestController
@RequestMapping("/api/customer")
@RequiredArgsConstructor
public class KeyCustomerController {

    private final KeyCustomerService keyCustomerService;

    @Operation(summary = "分页查询大客户",
            description = "支持关键字、维护状态、生日月份过滤；按生日排序时取距今天最近的一次生日")
    @GetMapping("/page")
    public Result<PageResult<KeyCustomerVO>> page(@Valid KeyCustomerQuery q) {
        return Result.success(keyCustomerService.page(q));
    }

    @Operation(summary = "大客户统计", description = "总数 / 维护中 / 停止维护 / 本月生日 / 有成交客户数")
    @GetMapping("/summary")
    public Result<KeyCustomerSummaryVO> summary() {
        return Result.success(keyCustomerService.summary());
    }

    @Operation(summary = "大客户字典", description = "维护状态，供前端下拉使用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(keyCustomerService.dicts());
    }

    @Operation(summary = "大客户下拉选项", description = "录销售订单时选客户；只返回维护中的客户")
    @GetMapping("/options")
    public Result<List<KeyCustomerOptionVO>> options(@RequestParam(required = false) String keyword) {
        return Result.success(keyCustomerService.options(keyword));
    }

    @Operation(summary = "大客户详情", description = "含成交汇总与生日提醒信息")
    @GetMapping("/{id}")
    public Result<KeyCustomerVO> detail(@PathVariable Long id) {
        return Result.success(keyCustomerService.detail(id));
    }

    @Operation(summary = "新增大客户", description = "销售岗或主管级及以上；姓名未删除记录内唯一，手机号不可与他人重复")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody KeyCustomerSaveRequest req) {
        return Result.success("新增成功", keyCustomerService.create(req));
    }

    @Operation(summary = "编辑大客户", description = "销售岗或主管级及以上；传空字符串表示清空该字段")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody KeyCustomerSaveRequest req) {
        keyCustomerService.update(id, req);
        return Result.success("保存成功", null);
    }

    @Operation(summary = "停止 / 恢复维护",
            description = "仅主管级及以上；停止后档案与历史订单保留，但不再参与生日提醒与录单下拉")
    @PutMapping("/{id}/status")
    public Result<Void> updateStatus(@PathVariable Long id, @RequestParam Integer status) {
        keyCustomerService.updateStatus(id, status);
        return Result.success("状态已更新", null);
    }
}
