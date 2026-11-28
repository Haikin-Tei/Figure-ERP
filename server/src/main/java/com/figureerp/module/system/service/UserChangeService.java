package com.figureerp.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.context.UserContext;
import com.figureerp.common.dto.ApproveRequest;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.system.constant.UserChangeStatus;
import com.figureerp.module.system.dto.UserChangeQuery;
import com.figureerp.module.system.dto.UserChangeSubmitRequest;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.entity.SysUserChange;
import com.figureerp.module.system.mapper.SysUserChangeMapper;
import com.figureerp.module.system.mapper.SysUserMapper;
import com.figureerp.module.system.util.UserChangeSnapshot;
import com.figureerp.module.system.vo.UserChangeVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 员工信息变更单。
 * <p>
 * 权限边界（每次都读库取当前用户，不用令牌里的旧角色）：
 * <ul>
 *   <li>人事专员：只能提交变更单、看自己提交的单、撤销自己待审批的单；不能直接改员工档案。</li>
 *   <li>人事主管：可以直接改员工档案；审批专员提交的单；看全部单。</li>
 *   <li>管理级：可以直接改、看全部单、看身份证号明文（人事岗只能看掩码）。</li>
 * </ul>
 * 提交后员工档案<b>不动</b>，审批通过才写回；驳回 / 撤销都不留改动。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserChangeService {

    private static final String STATUS_PENDING = UserChangeStatus.PENDING.getCode();

    private final SysUserChangeMapper changeMapper;
    private final SysUserMapper userMapper;
    private final UserService userService;

    /** 项目里没有注入 ObjectMapper Bean；这里只处理字符串 Map，自己建一个即可 */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 分页查询变更单（人事专员只能看自己提交的） */
    public PageResult<UserChangeVO> page(UserChangeQuery query) {
        String role = requireViewRole();
        SysUser me = currentUser();

        LambdaQueryWrapper<SysUserChange> wrapper = Wrappers.lambdaQuery();
        if (UserRole.isHrStaff(role)) {
            wrapper.eq(SysUserChange::getApplicantId, me.getId());
        }
        if (StringUtils.hasText(query.getStatus())) {
            wrapper.eq(SysUserChange::getStatus, query.getStatus().trim());
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            wrapper.and(w -> w.like(SysUserChange::getChangeNo, keyword)
                    .or().like(SysUserChange::getTargetName, keyword)
                    .or().like(SysUserChange::getApplicantName, keyword));
        }
        if (query.getTargetUserId() != null) {
            wrapper.eq(SysUserChange::getTargetUserId, query.getTargetUserId());
        }
        if (query.getApplicantId() != null && !UserRole.isHrStaff(role)) {
            wrapper.eq(SysUserChange::getApplicantId, query.getApplicantId());
        }
        if (Boolean.TRUE.equals(query.getOnlyPendingForMe())) {
            wrapper.eq(SysUserChange::getStatus, STATUS_PENDING)
                    .ne(SysUserChange::getApplicantId, me.getId());
        }
        wrapper.orderByDesc(SysUserChange::getApplyTime).orderByDesc(SysUserChange::getId);

        Page<SysUserChange> page = changeMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper);
        return PageResult.of(page, change -> toVO(change, role, me.getId()));
    }

    /** 变更单详情 */
    public UserChangeVO detail(Long id) {
        String role = requireViewRole();
        SysUser me = currentUser();
        SysUserChange change = getExisting(id);
        if (UserRole.isHrStaff(role) && !change.getApplicantId().equals(me.getId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只能查看自己提交的变更单");
        }
        return toVO(change, role, me.getId());
    }

    /** 人事专员提交变更单；此时员工档案不变 */
    @Transactional(rollbackFor = Exception.class)
    public Long submit(UserChangeSubmitRequest request) {
        SysUser me = currentUser();
        if (!UserRole.isHrStaff(me.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有人事专员可以提交员工信息变更单");
        }
        SysUser target = getTarget(request.getUserId());

        Map<String, String> before = UserChangeSnapshot.from(target);
        Map<String, String> after = UserChangeSnapshot.from(request);
        // 人事岗看不到原号，表单里的 idCard 是掩码串；没填新号就保持原值，绝不把掩码入库
        after.put("idCard", StringUtils.hasText(request.getIdCardNew())
                ? request.getIdCardNew().trim()
                : before.get("idCard"));
        UserChangeSnapshot.validate(after);
        userService.validateChangeSafety(target.getId(), after.get("role"), Integer.valueOf(after.get("status")));
        checkNoPendingConflict(target.getId());

        SysUserChange change = new SysUserChange();
        change.setChangeNo(nextChangeNo());
        change.setTargetUserId(target.getId());
        change.setTargetName(target.getRealName());
        change.setApplicantId(me.getId());
        change.setApplicantName(me.getRealName());
        change.setStatus(STATUS_PENDING);
        change.setBeforeData(writeMap(before));
        change.setAfterData(writeMap(after));
        change.setReason(request.getReason() == null ? null : request.getReason().trim());
        change.setApplyTime(LocalDateTime.now());
        changeMapper.insert(change);

        log.info("员工变更单提交: {}，目标员工 {} ({})，申请人 {}",
                change.getChangeNo(), target.getRealName(), target.getUsername(), me.getRealName());
        return change.getId();
    }

    /**
     * 人事主管审批：A 通过（写回员工档案）/ R 驳回（不动档案）。
     * <p>
     * 审批时会再次比对 before 快照，避免「提交后别人已经改过员工档案」造成覆盖。
     */
    @Transactional(rollbackFor = Exception.class)
    public void approve(Long id, ApproveRequest request) {
        SysUser me = currentUser();
        if (!UserRole.isHrManager(me.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有人事主管可以审批员工信息变更单");
        }
        SysUserChange change = getExisting(id);
        if (!UserChangeStatus.isPending(change.getStatus())) {
            throw new BusinessException("只有待审批的变更单可以处理");
        }
        if (change.getApplicantId().equals(me.getId())) {
            throw new BusinessException("不能审批自己提交的变更单");
        }

        String result = request.getResult().trim().toUpperCase();
        if ("A".equals(result)) {
            Map<String, String> before = parseMap(change.getBeforeData());
            Map<String, String> after = parseMap(change.getAfterData());
            SysUser target = getTarget(change.getTargetUserId());
            if (!UserChangeSnapshot.same(before, UserChangeSnapshot.from(target))) {
                throw new BusinessException("员工档案在提交后已变更，请让申请人重新提交变更单");
            }
            UserChangeSnapshot.validate(after);
            userService.validateChangeSafety(target.getId(), after.get("role"), Integer.valueOf(after.get("status")));

            UserChangeSnapshot.apply(target, after);
            userMapper.updateById(target);
            log.info("员工变更单通过: {}，已写回员工 {}", change.getChangeNo(), target.getUsername());
        } else {
            log.info("员工变更单驳回: {}，意见 {}", change.getChangeNo(), request.getRemark());
        }

        change.setStatus("A".equals(result) ? UserChangeStatus.APPROVED.getCode() : UserChangeStatus.REJECTED.getCode());
        change.setApproverId(me.getId());
        change.setApproverName(me.getRealName());
        change.setApproveRemark(request.getRemark() == null ? null : request.getRemark().trim());
        change.setApproveTime(LocalDateTime.now());
        changeMapper.updateById(change);
    }

    /** 申请人撤销自己待审批的单 */
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id) {
        SysUser me = currentUser();
        SysUserChange change = getExisting(id);
        if (!change.getApplicantId().equals(me.getId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只能撤销自己提交的变更单");
        }
        if (!UserChangeStatus.isPending(change.getStatus())) {
            throw new BusinessException("只有待审批的变更单可以撤销");
        }
        change.setStatus(UserChangeStatus.CANCELLED.getCode());
        change.setApproveTime(LocalDateTime.now());
        changeMapper.updateById(change);
        log.info("员工变更单撤销: {}", change.getChangeNo());
    }

    /* ---------------- 内部方法 ---------------- */

    private String requireViewRole() {
        String role = currentUser().getRole();
        if (!UserRole.isAdmin(role) && !UserRole.isHr(role) && !UserRole.canManage(role)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "没有查看员工变更单的权限");
        }
        return role;
    }

    private SysUser currentUser() {
        SysUser user = userMapper.selectById(UserContext.requireId());
        if (user == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "当前账号不存在或已被删除");
        }
        return user;
    }

    private SysUserChange getExisting(Long id) {
        SysUserChange change = changeMapper.selectById(id);
        if (change == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "变更单不存在或已被删除");
        }
        return change;
    }

    private SysUser getTarget(Long id) {
        SysUser target = userMapper.selectById(id);
        if (target == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "要修改的员工不存在或已被删除");
        }
        return target;
    }

    private void checkNoPendingConflict(Long targetId) {
        Long count = changeMapper.selectCount(Wrappers.<SysUserChange>lambdaQuery()
                .eq(SysUserChange::getTargetUserId, targetId)
                .eq(SysUserChange::getStatus, STATUS_PENDING));
        if (count != null && count > 0) {
            throw new BusinessException("该员工已有待审批的变更单，请等审批完成后再提交");
        }
    }

    private String nextChangeNo() {
        String date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        return "UPC" + date + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }

    private String writeMap(Map<String, String> data) {
        try {
            return objectMapper.writeValueAsString(data);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.SERVER_ERROR, "变更单数据保存失败");
        }
    }

    private Map<String, String> parseMap(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, String>>() {
            });
        } catch (Exception e) {
            throw new BusinessException(ResultCode.SERVER_ERROR, "变更单数据解析失败");
        }
    }

    private UserChangeVO toVO(SysUserChange change, String role, Long meId) {
        UserChangeVO vo = new UserChangeVO();
        BeanUtils.copyProperties(change, vo);
        vo.setStatusText(UserChangeStatus.labelOf(change.getStatus()));
        boolean fullIdCard = UserRole.isAdmin(role);
        vo.setBeforeData(UserChangeSnapshot.masked(parseMap(change.getBeforeData()), fullIdCard));
        vo.setAfterData(UserChangeSnapshot.masked(parseMap(change.getAfterData()), fullIdCard));
        vo.setCanApprove(UserRole.isHrManager(role)
                && UserChangeStatus.isPending(change.getStatus())
                && !change.getApplicantId().equals(meId));
        vo.setCanCancel(UserChangeStatus.isPending(change.getStatus()) && change.getApplicantId().equals(meId));
        return vo;
    }
}
