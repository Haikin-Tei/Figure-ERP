package com.figureerp.module.prepaid.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.prepaid.constant.PrepaidTemplateStatus;
import com.figureerp.module.prepaid.converter.PrepaidTemplateConverter;
import com.figureerp.module.prepaid.dto.PrepaidTemplateQuery;
import com.figureerp.module.prepaid.dto.PrepaidTemplateSaveRequest;
import com.figureerp.module.prepaid.dto.PrepaidTemplateStatusRequest;
import com.figureerp.module.prepaid.entity.PrepaidCardOrder;
import com.figureerp.module.prepaid.entity.PrepaidCardTemplate;
import com.figureerp.module.prepaid.mapper.PrepaidCardOrderMapper;
import com.figureerp.module.prepaid.mapper.PrepaidCardTemplateMapper;
import com.figureerp.module.prepaid.vo.PrepaidTemplateOptionVO;
import com.figureerp.module.prepaid.vo.PrepaidTemplateSummaryVO;
import com.figureerp.module.prepaid.vo.PrepaidTemplateUsedVO;
import com.figureerp.module.prepaid.vo.PrepaidTemplateVO;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 储值卡充值模板（储值卡充值 → 储值卡模板列表 / 新增储值卡模板）。
 * <p>
 * 模板定义的是「充值档位规则」：充多少送多少、有效期（月或长期有效）、每张卡一次延期可延长的月数。
 * <ul>
 *   <li><b>权限</b>：查询 / 下拉对所有登录用户开放（销售售卡要读模板）；
 *       新建 / 编辑 / 启停 / 删除限主管级及以上 —— 档位属于营销规则，不能让每个销售随手改；</li>
 *   <li><b>删除保护</b>：已有未删除售卡订单引用的模板不能删，只能停用；
 *       售出的卡是快照，停用不会影响历史卡；</li>
 *   <li><b>长期有效</b>：{@code validityMonths = null}；长期卡不需要延期，{@code extendMonths} 必须为 0。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PrepaidCardTemplateService {

    private final PrepaidCardTemplateMapper templateMapper;
    private final PrepaidCardOrderMapper orderMapper;
    private final CurrentUserService currentUserService;

    /* ================= 查询 ================= */

    /** 分页查询模板：关键字（名称）+ 状态过滤 + 排序 */
    public PageResult<PrepaidTemplateVO> page(PrepaidTemplateQuery q) {
        SysUser me = currentUserService.require();
        boolean canManage = canManage(me);

        LambdaQueryWrapper<PrepaidCardTemplate> w = Wrappers.lambdaQuery();
        if (StringUtils.hasText(q.getKeyword())) {
            w.like(PrepaidCardTemplate::getName, q.getKeyword().trim());
        }
        if (q.getStatus() != null) {
            w.eq(PrepaidCardTemplate::getStatus, q.getStatus());
        }
        switch (q.getSortBy() == null ? "createDesc" : q.getSortBy()) {
            case "createAsc" -> w.orderByAsc(PrepaidCardTemplate::getCreateTime).orderByAsc(PrepaidCardTemplate::getId);
            case "payAmountDesc" -> w.orderByDesc(PrepaidCardTemplate::getPayAmount).orderByDesc(PrepaidCardTemplate::getId);
            default -> w.orderByDesc(PrepaidCardTemplate::getCreateTime).orderByDesc(PrepaidCardTemplate::getId);
        }

        Page<PrepaidCardTemplate> page = templateMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);
        Map<Long, Long> usedMap = usedCounts(page.getRecords().stream().map(PrepaidCardTemplate::getId).toList());
        return PageResult.of(page, t -> PrepaidTemplateConverter.toVO(t, canManage, usedMap.getOrDefault(t.getId(), 0L)));
    }

    /** 模板顶部统计：总数 / 启用 / 停用 / 长期有效 */
    public PrepaidTemplateSummaryVO summary() {
        currentUserService.require();
        PrepaidTemplateSummaryVO vo = templateMapper.summary();
        if (vo == null) {
            vo = new PrepaidTemplateSummaryVO();
        }
        if (vo.getTotal() == null) {
            vo.setTotal(0L);
        }
        if (vo.getEnabled() == null) {
            vo.setEnabled(0L);
        }
        if (vo.getDisabled() == null) {
            vo.setDisabled(0L);
        }
        if (vo.getLongTerm() == null) {
            vo.setLongTerm(0L);
        }
        return vo;
    }

    /**
     * 模板下拉选项。
     *
     * @param includeDisabled false（默认）= 只返回启用中的模板（售卡表单用）；
     *                        true = 含停用模板（购买记录按模板筛选时用，历史订单可能是已停用模板）
     */
    public List<PrepaidTemplateOptionVO> options(boolean includeDisabled) {
        currentUserService.require();
        LambdaQueryWrapper<PrepaidCardTemplate> w = Wrappers.lambdaQuery();
        if (!includeDisabled) {
            w.eq(PrepaidCardTemplate::getStatus, PrepaidTemplateStatus.ENABLED);
        }
        w.orderByAsc(PrepaidCardTemplate::getPayAmount).orderByAsc(PrepaidCardTemplate::getId);
        return templateMapper.selectList(w).stream().map(PrepaidTemplateConverter::toOption).toList();
    }

    /** 模板详情（含已售卡数量） */
    public PrepaidTemplateVO detail(Long id) {
        SysUser me = currentUserService.require();
        PrepaidCardTemplate t = getExisting(id);
        long used = countUsedByTemplate(id);
        return PrepaidTemplateConverter.toVO(t, canManage(me), used);
    }

    /* ================= 维护 ================= */

    /** 新增模板：初始状态固定「启用」，创建人取当前登录用户姓名 */
    @Transactional(rollbackFor = Exception.class)
    public Long create(PrepaidTemplateSaveRequest req) {
        SysUser me = currentUserService.require();
        requireManager(me);
        validateRequest(req);
        String name = req.getName().trim();
        checkNameUnique(name, null);

        PrepaidCardTemplate t = new PrepaidCardTemplate();
        t.setName(name);
        t.setPayAmount(req.getPayAmount());
        t.setBonusAmount(req.getBonusAmount());
        t.setValidityMonths(req.getValidityMonths());
        // 长期有效卡固定不支持延期（validateRequest 已拦住 extend > 0）
        t.setExtendMonths(req.getValidityMonths() == null ? 0 : req.getExtendMonths());
        t.setStatus(PrepaidTemplateStatus.ENABLED);
        t.setRemark(blankToNull(req.getRemark()));
        t.setOperator(me.getRealName());
        templateMapper.insert(t);

        log.info("新增储值卡模板: id={} name={} pay={} bonus={} validityMonths={} extendMonths={} operator={}",
                t.getId(), t.getName(), t.getPayAmount(), t.getBonusAmount(),
                t.getValidityMonths(), t.getExtendMonths(), me.getRealName());
        return t.getId();
    }

    /**
     * 编辑模板：改动只影响之后新卖出的卡；已售出的卡按售卡时快照执行，不受影响。
     * 传 null / 空表示清空对应可选项（例如把固定有效期改为长期有效、清空备注）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, PrepaidTemplateSaveRequest req) {
        SysUser me = currentUserService.require();
        requireManager(me);
        PrepaidCardTemplate existing = getExisting(id);
        validateRequest(req);
        String name = req.getName().trim();
        checkNameUnique(name, id);

        templateMapper.update(null, Wrappers.<PrepaidCardTemplate>lambdaUpdate()
                .eq(PrepaidCardTemplate::getId, id)
                .set(PrepaidCardTemplate::getName, name)
                .set(PrepaidCardTemplate::getPayAmount, req.getPayAmount())
                .set(PrepaidCardTemplate::getBonusAmount, req.getBonusAmount())
                .set(PrepaidCardTemplate::getValidityMonths, req.getValidityMonths())
                .set(PrepaidCardTemplate::getExtendMonths,
                        req.getValidityMonths() == null ? 0 : req.getExtendMonths())
                .set(PrepaidCardTemplate::getRemark, blankToNull(req.getRemark()))
                .set(PrepaidCardTemplate::getUpdateTime, LocalDateTime.now()));

        log.info("编辑储值卡模板: id={} name={} operator={}", id, name, me.getRealName());
    }

    /** 启用 / 停用模板：停用后不再出现在售卡下拉，历史卡不受影响 */
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, PrepaidTemplateStatusRequest req) {
        SysUser me = currentUserService.require();
        requireManager(me);
        PrepaidCardTemplate existing = getExisting(id);
        Integer status = req.getStatus();
        if (!PrepaidTemplateStatus.isValid(status)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "状态只能是 1（启用）或 0（停用）");
        }

        templateMapper.update(null, Wrappers.<PrepaidCardTemplate>lambdaUpdate()
                .eq(PrepaidCardTemplate::getId, id)
                .set(PrepaidCardTemplate::getStatus, status)
                .set(PrepaidCardTemplate::getUpdateTime, LocalDateTime.now()));

        log.info("储值卡模板状态变更: id={} name={} status={} operator={}",
                id, existing.getName(), status, me.getRealName());
    }

    /** 删除模板：仅未被任何未删除售卡订单引用的模板可删；已有售卡记录请改为停用 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        SysUser me = currentUserService.require();
        requireManager(me);
        PrepaidCardTemplate existing = getExisting(id);
        long used = countUsedByTemplate(id);
        if (used > 0) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "该模板已有 " + used + " 条售卡记录，不能删除，可改为停用");
        }
        templateMapper.deleteById(id);
        log.info("删除储值卡模板: id={} name={} operator={}", id, existing.getName(), me.getRealName());
    }

    /* ================= 内部方法 ================= */

    /** 模板维护限主管级及以上（销售专员只读：售卡时只能选启用的模板） */
    private boolean canManage(SysUser me) {
        return UserRole.canManage(me.getRole());
    }

    private void requireManager(SysUser me) {
        if (!canManage(me)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有主管级及以上可以维护储值卡模板");
        }
    }

    private PrepaidCardTemplate getExisting(Long id) {
        PrepaidCardTemplate t = templateMapper.selectById(id);
        if (t == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "储值卡模板不存在或已被删除");
        }
        return t;
    }

    /** 业务兜底校验（注解校验之外再确认数值范围与联动规则） */
    private void validateRequest(PrepaidTemplateSaveRequest req) {
        if (req.getPayAmount() == null || req.getPayAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "充值金额必须大于 0");
        }
        if (req.getBonusAmount() == null || req.getBonusAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "赠送金额不能为负数");
        }
        Integer validity = req.getValidityMonths();
        int extend = req.getExtendMonths() == null ? 0 : req.getExtendMonths();
        if (validity != null && (validity < 1 || validity > 600)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "有效期月数必须在 1~600 之间（长期有效请留空）");
        }
        if (extend < 0 || extend > 120) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "可延期月数必须在 0~120 之间（0 表示不支持延期）");
        }
        if (validity == null && extend > 0) {
            throw new BusinessException(ResultCode.PARAM_INVALID,
                    "长期有效的储值卡不支持设置延期月数，请将可延期月数填 0");
        }
    }

    /** 名称在未删除模板内唯一（逻辑删除后允许重新使用旧名称） */
    private void checkNameUnique(String name, Long excludeId) {
        LambdaQueryWrapper<PrepaidCardTemplate> w = Wrappers.<PrepaidCardTemplate>lambdaQuery()
                .eq(PrepaidCardTemplate::getName, name);
        if (excludeId != null) {
            w.ne(PrepaidCardTemplate::getId, excludeId);
        }
        if (templateMapper.selectCount(w) > 0) {
            throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS, "储值卡模板名称已存在：" + name);
        }
    }

    private long countUsedByTemplate(Long templateId) {
        Long count = orderMapper.selectCount(Wrappers.<PrepaidCardOrder>lambdaQuery()
                .eq(PrepaidCardOrder::getTemplateId, templateId));
        return count == null ? 0L : count;
    }

    /** 批量取各模板的已售卡数量（未删除订单） */
    private Map<Long, Long> usedCounts(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> map = new HashMap<>();
        for (PrepaidTemplateUsedVO row : orderMapper.countByTemplateIds(ids)) {
            if (row.getTemplateId() != null) {
                map.put(row.getTemplateId(), row.getUsedCount() == null ? 0L : row.getUsedCount());
            }
        }
        return map;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
