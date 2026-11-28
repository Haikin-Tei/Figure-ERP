package com.figureerp.module.system.controller;

import com.figureerp.common.dto.ApproveRequest;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.Result;
import com.figureerp.module.system.constant.UserChangeStatus;
import com.figureerp.module.system.dto.UserChangeQuery;
import com.figureerp.module.system.dto.UserChangeSubmitRequest;
import com.figureerp.module.system.service.UserChangeService;
import com.figureerp.module.system.vo.UserChangeVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 员工信息变更单接口。
 * <p>
 * 人事专员提交 → 人事主管审批；管理级看全部。权限校验在 Service 层。
 */
@Tag(name = "员工信息变更单", description = "专员提交、主管审批、撤销；审批通过才写入员工档案")
@RestController
@RequestMapping("/api/system/user-changes")
@RequiredArgsConstructor
public class UserChangeController {

    private final UserChangeService userChangeService;

    @Operation(summary = "变更单字典", description = "状态枚举，前端筛选用")
    @GetMapping("/dicts")
    public Result<Map<String, Object>> dicts() {
        return Result.success(Map.of("statuses", UserChangeStatus.dict()));
    }

    @Operation(summary = "分页查询变更单", description = "人事专员只能看自己提交的")
    @GetMapping
    public Result<PageResult<UserChangeVO>> page(@Valid UserChangeQuery query) {
        return Result.success(userChangeService.page(query));
    }

    @Operation(summary = "变更单详情", description = "含修改前后字段快照；非管理级身份证号自动掩码")
    @GetMapping("/{id}")
    public Result<UserChangeVO> detail(@PathVariable Long id) {
        return Result.success(userChangeService.detail(id));
    }

    @Operation(summary = "提交变更单", description = "人事专员专用；提交后员工档案不变")
    @PostMapping
    public Result<Long> submit(@Valid @RequestBody UserChangeSubmitRequest request) {
        return Result.success("变更单已提交，等待人事主管审批", userChangeService.submit(request));
    }

    @Operation(summary = "审批变更单", description = "人事主管专用：A 通过并写回档案 / R 驳回不留改动")
    @PostMapping("/{id}/approve")
    public Result<Void> approve(@PathVariable Long id, @Valid @RequestBody ApproveRequest request) {
        userChangeService.approve(id, request);
        return Result.success("审批完成", null);
    }

    @Operation(summary = "撤销变更单", description = "申请人本人撤销待审批的单")
    @PostMapping("/{id}/cancel")
    public Result<Void> cancel(@PathVariable Long id) {
        userChangeService.cancel(id);
        return Result.success("已撤销", null);
    }
}
