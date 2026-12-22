package com.figureerp.module.prepaid.controller;

import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.prepaid.dto.PrepaidTemplateQuery;
import com.figureerp.module.prepaid.dto.PrepaidTemplateSaveRequest;
import com.figureerp.module.prepaid.dto.PrepaidTemplateStatusRequest;
import com.figureerp.module.prepaid.service.PrepaidCardTemplateService;
import com.figureerp.module.prepaid.vo.PrepaidTemplateOptionVO;
import com.figureerp.module.prepaid.vo.PrepaidTemplateSummaryVO;
import com.figureerp.module.prepaid.vo.PrepaidTemplateVO;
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

/**
 * 储值卡模板接口（储值卡充值 → 储值卡模板列表 / 新增储值卡模板）。
 * <p>
 * 查询 / 下拉对所有登录用户开放（销售售卡要选模板）；
 * 新建 / 编辑 / 启停 / 删除限主管级及以上，权限校验在
 * {@link PrepaidCardTemplateService} 内部完成。
 */
@Tag(name = "储值卡模板", description = "储值卡充值模板：充值档位 / 有效期 / 一次延期规则 / 启停")
@RestController
@RequestMapping("/api/prepaid/template")
@RequiredArgsConstructor
public class PrepaidCardTemplateController {

    private final PrepaidCardTemplateService templateService;

    @Operation(summary = "分页查询储值卡模板",
            description = "支持名称关键字、状态过滤与排序；出参带已售卡数量与操作标识")
    @GetMapping("/page")
    public Result<PageResult<PrepaidTemplateVO>> page(@Valid PrepaidTemplateQuery query) {
        return Result.success(templateService.page(query));
    }

    @Operation(summary = "储值卡模板统计", description = "总数 / 启用中 / 已停用 / 长期有效")
    @GetMapping("/summary")
    public Result<PrepaidTemplateSummaryVO> summary() {
        return Result.success(templateService.summary());
    }

    @Operation(summary = "储值卡模板下拉选项",
            description = "默认只返回启用中的模板（售卡表单用）；includeDisabled=true 含停用模板（购买记录筛选用）")
    @GetMapping("/options")
    public Result<List<PrepaidTemplateOptionVO>> options(
            @RequestParam(required = false, defaultValue = "false") boolean includeDisabled) {
        return Result.success(templateService.options(includeDisabled));
    }

    @Operation(summary = "储值卡模板详情")
    @GetMapping("/{id}")
    public Result<PrepaidTemplateVO> detail(@PathVariable Long id) {
        return Result.success(templateService.detail(id));
    }

    @Operation(summary = "新增储值卡模板",
            description = "主管级及以上；初始状态启用；名称未删除记录内唯一；长期有效时延期月数必须为 0")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody PrepaidTemplateSaveRequest req) {
        return Result.success("新增成功", templateService.create(req));
    }

    @Operation(summary = "编辑储值卡模板",
            description = "主管级及以上；改动只影响之后售出的卡；传空表示清空该项（如改为长期有效）")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody PrepaidTemplateSaveRequest req) {
        templateService.update(id, req);
        return Result.success("保存成功", null);
    }

    @Operation(summary = "启用 / 停用储值卡模板",
            description = "主管级及以上；停用后不再出现在售卡下拉，历史已售卡不受影响")
    @PutMapping("/{id}/status")
    public Result<Void> updateStatus(@PathVariable Long id,
                                     @Valid @RequestBody PrepaidTemplateStatusRequest req) {
        templateService.changeStatus(id, req);
        return Result.success("状态已更新", null);
    }

    @Operation(summary = "删除储值卡模板",
            description = "主管级及以上；已有售卡记录引用的模板不能删除（1000），可改为停用")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        templateService.delete(id);
        return Result.success("删除成功", null);
    }
}
