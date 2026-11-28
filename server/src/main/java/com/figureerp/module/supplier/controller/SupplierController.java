package com.figureerp.module.supplier.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.supplier.dto.SupplierQuery;
import com.figureerp.module.supplier.dto.SupplierSaveRequest;
import com.figureerp.module.supplier.service.SupplierService;
import com.figureerp.module.supplier.vo.SupplierOptionVO;
import com.figureerp.module.supplier.vo.SupplierSummaryVO;
import com.figureerp.module.supplier.vo.SupplierVO;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 供应商（进货渠道）接口：档案维护 + 启停 + 下拉 + 字典 + 统计。
 * <p>
 * <b>脱敏说明</b>：列表、详情、下拉三个出口的敏感字段都会按当前登录用户处理，
 * 主管级及以上与该记录责任人本人看到明文，其余人拿到打码值（{@code masked=true}）。
 * 因此这些接口不需要前端再遮一次，也不要把原始数据透传到别处。
 * <p>
 * 权限细节在 {@link SupplierService}：执行级可新增（只能把自己设为责任人），
 * 编辑删除限本人或主管，启停限主管。
 */
@Tag(name = "供应商目录", description = "进货渠道档案维护、启用/停用、下拉选项、字典")
@RestController
@RequestMapping("/api/supplier")
@RequiredArgsConstructor
public class SupplierController {

    private final SupplierService supplierService;

    @Operation(summary = "分页查询供应商",
            description = "支持关键字、渠道类型、平台、状态、责任人过滤；敏感字段按当前用户脱敏")
    @GetMapping("/page")
    public Result<PageResult<SupplierVO>> page(@Valid SupplierQuery q) {
        return Result.success(supplierService.page(q));
    }

    @Operation(summary = "供应商统计", description = "总数 / 启用数 / 企业合作 / 个人商户 / 电商平台 / 线下门店")
    @GetMapping("/summary")
    public Result<SupplierSummaryVO> summary() {
        return Result.success(supplierService.summary());
    }

    @Operation(summary = "供应商字典", description = "渠道类型、电商平台、启停状态，供前端下拉使用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(supplierService.dicts());
    }

    @Operation(summary = "供应商下拉选项", description = "供入库单等表单选择；默认只返回启用，名称按权限脱敏")
    @GetMapping("/options")
    public Result<List<SupplierOptionVO>> options(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false, defaultValue = "false") boolean includeDisabled) {
        return Result.success(supplierService.options(keyword, includeDisabled));
    }

    @Operation(summary = "供应商详情", description = "敏感字段按当前用户脱敏")
    @GetMapping("/{id}")
    public Result<SupplierVO> detail(@PathVariable Long id) {
        return Result.success(supplierService.detail(id));
    }

    @Operation(summary = "新增供应商", description = "所有登录用户可录；非主管级只能把自己设为责任人")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody SupplierSaveRequest req) {
        return Result.success("新增成功", supplierService.create(req));
    }

    @Operation(summary = "编辑供应商", description = "本人或主管级及以上")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody SupplierSaveRequest req) {
        supplierService.update(id, req);
        return Result.success("保存成功", null);
    }

    @Operation(summary = "删除供应商", description = "逻辑删除；本人或主管级及以上")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        supplierService.delete(id);
        return Result.success("删除成功", null);
    }

    @Operation(summary = "启用 / 停用供应商", description = "仅主管级及以上；停用后不出现在入库单下拉中")
    @PutMapping("/{id}/status")
    public Result<Void> updateStatus(@PathVariable Long id, @RequestParam Integer status) {
        supplierService.updateStatus(id, status);
        return Result.success("状态已更新", null);
    }
}
