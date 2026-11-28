package com.figureerp.module.supplier.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.supplier.constant.SupplyPlatform;
import com.figureerp.module.supplier.constant.SupplierType;
import com.figureerp.module.supplier.converter.SupplierConverter;
import com.figureerp.module.supplier.dto.SupplierQuery;
import com.figureerp.module.supplier.dto.SupplierSaveRequest;
import com.figureerp.module.supplier.entity.Supplier;
import com.figureerp.module.supplier.mapper.SupplierMapper;
import com.figureerp.module.supplier.vo.SupplierOptionVO;
import com.figureerp.module.supplier.vo.SupplierSummaryVO;
import com.figureerp.module.supplier.vo.SupplierVO;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.mapper.SysUserMapper;
import com.figureerp.module.system.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 供应商（进货渠道）档案的查询与维护。
 * <p>
 * 权限模型和「请假申请」一致，按「是不是自己负责的那条」划分：
 * <ul>
 *   <li><b>查询</b>：所有登录用户都能查列表，但敏感字段按脱敏规则处理；</li>
 *   <li><b>新增</b>：所有登录用户都能录（采购经手人就是执行级员工），
 *       非主管级只能把自己设为责任人 —— 否则「责任人 = 买的人」这条规则就名存实亡；</li>
 *   <li><b>编辑 / 删除</b>：本人或主管级及以上；</li>
 *   <li><b>启用 / 停用</b>：仅主管级及以上，因为它影响全员的下拉选项。</li>
 * </ul>
 * 名称在未删除记录内唯一，防止下拉里出现两个「XX模玩」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierService {

    private static final int STATUS_ENABLED = 1;
    private static final int STATUS_DISABLED = 0;

    private final SupplierMapper supplierMapper;
    private final SysUserMapper sysUserMapper;
    private final CurrentUserService currentUserService;

    /* ================= 查询 ================= */

    public PageResult<SupplierVO> page(SupplierQuery q) {
        SysUser me = currentUserService.require();
        boolean manager = UserRole.canManage(me.getRole());

        LambdaQueryWrapper<Supplier> w = Wrappers.lambdaQuery();

        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            if (manager) {
                w.and(x -> x.like(Supplier::getName, kw)
                        .or().like(Supplier::getContactName, kw)
                        .or().like(Supplier::getContactPhone, kw)
                        .or().like(Supplier::getShopName, kw)
                        .or().like(Supplier::getPurchasePlace, kw));
            } else {
                // 不匹配联系电话 / 联系人：否则「搜 138 能命中」就等于绕过了脱敏，
                // 逐个片段试探即可还原出完整号码
                w.and(x -> x.like(Supplier::getName, kw)
                        .or().like(Supplier::getShopName, kw)
                        .or().like(Supplier::getPurchasePlace, kw));
            }
        }
        if (StringUtils.hasText(q.getType())) {
            w.eq(Supplier::getType, q.getType().trim());
        }
        if (StringUtils.hasText(q.getPlatform())) {
            w.eq(Supplier::getPlatform, q.getPlatform().trim());
        }
        if (q.getStatus() != null) {
            w.eq(Supplier::getStatus, q.getStatus());
        }
        if (q.getBuyerId() != null) {
            w.eq(Supplier::getBuyerId, q.getBuyerId());
        }

        applySort(w, q.getSortBy());

        Page<Supplier> page = supplierMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);
        return PageResult.of(page, s -> SupplierConverter.toVO(s, fullAccess(s, me)));
    }

    public SupplierVO detail(Long id) {
        SysUser me = currentUserService.require();
        Supplier s = getExisting(id);
        return SupplierConverter.toVO(s, fullAccess(s, me));
    }

    /** 顶部统计：总数 / 启用数 / 四类渠道各多少 */
    public SupplierSummaryVO summary() {
        long total = count(Wrappers.lambdaQuery());
        long enabled = count(Wrappers.<Supplier>lambdaQuery().eq(Supplier::getStatus, STATUS_ENABLED));
        long company = count(Wrappers.<Supplier>lambdaQuery().eq(Supplier::getType, SupplierType.COMPANY));
        long individual = count(Wrappers.<Supplier>lambdaQuery().eq(Supplier::getType, SupplierType.INDIVIDUAL));
        long platform = count(Wrappers.<Supplier>lambdaQuery().eq(Supplier::getType, SupplierType.PLATFORM));
        long store = count(Wrappers.<Supplier>lambdaQuery().eq(Supplier::getType, SupplierType.STORE));
        return new SupplierSummaryVO(total, enabled, company, individual, platform, store);
    }

    /**
     * 入库单等业务表单的供应商下拉。
     * <p>
     * 按权限脱敏：执行级看到自己负责的渠道是明文，别人的打码。
     * 这样既挡住了「下拉里全是完整供应商名」的绕过路径，又不影响给自己录的单据记账。
     *
     * @param keyword         名称模糊关键字
     * @param includeDisabled 是否包含停用：录入表单传 false，列表筛选传 true
     */
    public List<SupplierOptionVO> options(String keyword, boolean includeDisabled) {
        SysUser me = currentUserService.require();

        LambdaQueryWrapper<Supplier> w = Wrappers.<Supplier>lambdaQuery()
                .orderByAsc(Supplier::getName)
                .last("LIMIT 200");
        if (!includeDisabled) {
            w.eq(Supplier::getStatus, STATUS_ENABLED);
        }
        if (StringUtils.hasText(keyword)) {
            w.like(Supplier::getName, keyword.trim());
        }
        return supplierMapper.selectList(w).stream()
                .map(s -> SupplierConverter.toOption(s, fullAccess(s, me)))
                .toList();
    }

    /** 字典：渠道类型、电商平台、启停状态 */
    public Map<String, Object> dicts() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("types", SupplierType.dict());
        data.put("platforms", SupplyPlatform.dict());
        data.put("statuses", List.of(
                Map.of("code", STATUS_ENABLED, "label", "启用"),
                Map.of("code", STATUS_DISABLED, "label", "停用")
        ));
        return data;
    }

    /* ================= 维护 ================= */

    @Transactional(rollbackFor = Exception.class)
    public Long create(SupplierSaveRequest req) {
        SysUser me = currentUserService.require();
        boolean manager = UserRole.canManage(me.getRole());
        validate(req);
        checkNameUnique(req.getName(), null);

        Long buyerId = resolveBuyer(req.getBuyerId(), me, manager);
        String type = req.getType();

        Supplier s = new Supplier();
        s.setName(req.getName().trim());
        s.setType(type);
        // 类型切过之后残留的字段一律清掉，避免「企业合作里挂着拼多多平台」这种脏数据
        s.setPlatform(SupplierType.needsPlatform(type) ? blankToNull(req.getPlatform()) : null);
        s.setShopName(SupplierType.PLATFORM.equals(type) ? blankToNull(req.getShopName()) : null);
        s.setPurchasePlace(SupplierType.needsPlace(type) ? blankToNull(req.getPurchasePlace()) : null);
        s.setBuyerId(buyerId);
        s.setBuyerName(buyerNameOf(buyerId));
        s.setContactName(blankToNull(req.getContactName()));
        s.setContactPhone(blankToNull(req.getContactPhone()));
        s.setProvince(blankToNull(req.getProvince()));
        s.setCity(blankToNull(req.getCity()));
        s.setDistrict(blankToNull(req.getDistrict()));
        s.setAddress(blankToNull(req.getAddress()));
        s.setTaxNo(blankToNull(req.getTaxNo()));
        s.setRemark(blankToNull(req.getRemark()));
        s.setStatus(req.getStatus() == null ? STATUS_ENABLED : req.getStatus());
        supplierMapper.insert(s);

        log.info("新增供应商: id={} name={} type={} buyer={}", s.getId(), s.getName(), type, s.getBuyerName());
        return s.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, SupplierSaveRequest req) {
        SysUser me = currentUserService.require();
        Supplier existing = getExisting(id);
        if (!fullAccess(existing, me)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只能修改自己负责的供应商档案");
        }
        validate(req);
        checkNameUnique(req.getName(), id);

        boolean manager = UserRole.canManage(me.getRole());
        Long buyerId = resolveBuyer(req.getBuyerId(), me, manager);
        String type = req.getType();

        // 用 UpdateWrapper 显式 set 每一列（含 null），这样把电话 / 地址清空能真正落库；
        // updateById 默认跳过 null，会把「清空」当成「不修改」
        supplierMapper.update(null, Wrappers.<Supplier>lambdaUpdate()
                .eq(Supplier::getId, id)
                .set(Supplier::getName, req.getName().trim())
                .set(Supplier::getType, type)
                .set(Supplier::getPlatform, SupplierType.needsPlatform(type) ? blankToNull(req.getPlatform()) : null)
                .set(Supplier::getShopName, SupplierType.PLATFORM.equals(type) ? blankToNull(req.getShopName()) : null)
                .set(Supplier::getPurchasePlace, SupplierType.needsPlace(type) ? blankToNull(req.getPurchasePlace()) : null)
                .set(Supplier::getBuyerId, buyerId)
                .set(Supplier::getBuyerName, buyerNameOf(buyerId))
                .set(Supplier::getContactName, blankToNull(req.getContactName()))
                .set(Supplier::getContactPhone, blankToNull(req.getContactPhone()))
                .set(Supplier::getProvince, blankToNull(req.getProvince()))
                .set(Supplier::getCity, blankToNull(req.getCity()))
                .set(Supplier::getDistrict, blankToNull(req.getDistrict()))
                .set(Supplier::getAddress, blankToNull(req.getAddress()))
                .set(Supplier::getTaxNo, blankToNull(req.getTaxNo()))
                .set(Supplier::getRemark, blankToNull(req.getRemark()))
                .set(Supplier::getStatus, req.getStatus() == null ? existing.getStatus() : req.getStatus())
                .set(Supplier::getUpdateTime, LocalDateTime.now()));

        log.info("编辑供应商: id={} name={}", id, req.getName());
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        SysUser me = currentUserService.require();
        Supplier existing = getExisting(id);
        if (!fullAccess(existing, me)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只能删除自己负责的供应商档案");
        }
        supplierMapper.deleteById(id);
        log.info("删除供应商: id={} name={}", id, existing.getName());
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer status) {
        currentUserService.requireManager("修改供应商状态");
        if (!Integer.valueOf(STATUS_ENABLED).equals(status) && !Integer.valueOf(STATUS_DISABLED).equals(status)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "状态值只能是 0 或 1");
        }
        getExisting(id);
        supplierMapper.update(null, Wrappers.<Supplier>lambdaUpdate()
                .eq(Supplier::getId, id)
                .set(Supplier::getStatus, status)
                .set(Supplier::getUpdateTime, LocalDateTime.now()));
        log.info("供应商状态变更: id={} status={}", id, status);
    }

    /* ================= 内部方法 ================= */

    /**
     * 能否看明文 / 能否操作这条记录。
     * <p>主管级及以上看全部；其余人只看自己负责的（buyerId 指向本人）。
     */
    private boolean fullAccess(Supplier s, SysUser me) {
        return UserRole.canManage(me.getRole()) || Objects.equals(s.getBuyerId(), me.getId());
    }

    private long count(LambdaQueryWrapper<Supplier> w) {
        Long c = supplierMapper.selectCount(w);
        return c == null ? 0 : c;
    }

    private void applySort(LambdaQueryWrapper<Supplier> w, String sortBy) {
        switch (sortBy == null ? "createDesc" : sortBy) {
            case "nameAsc" -> w.orderByAsc(Supplier::getName).orderByDesc(Supplier::getId);
            case "typeAsc" -> w.orderByAsc(Supplier::getType).orderByAsc(Supplier::getName);
            default -> w.orderByDesc(Supplier::getCreateTime).orderByDesc(Supplier::getId);
        }
    }

    /**
     * 入参校验：按类型校验必填项。
     * 平台和门店必须能说清「在哪买的」，否则事后无法追溯这笔货的来源。
     */
    private void validate(SupplierSaveRequest req) {
        String type = req.getType();
        if (!SupplierType.isValid(type)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "渠道类型不合法");
        }
        if (req.getStatus() != null && req.getStatus() != STATUS_ENABLED && req.getStatus() != STATUS_DISABLED) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "状态值只能是 0 或 1");
        }
        if (SupplierType.needsPlatform(type)) {
            if (!StringUtils.hasText(req.getPlatform())) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "电商平台请选择具体平台");
            }
            if (!SupplyPlatform.isValid(req.getPlatform().trim())) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "平台编码不合法");
            }
            if (!StringUtils.hasText(req.getShopName()) && !StringUtils.hasText(req.getPurchasePlace())) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "电商渠道请填写店铺名或购买地点，便于追溯货源");
            }
        }
        if (SupplierType.STORE.equals(type) && !StringUtils.hasText(req.getPurchasePlace())) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "线下门店请填写购买地点");
        }
    }

    /** 责任人：不传就是自己；非主管级只能指定自己 */
    private Long resolveBuyer(Long reqBuyerId, SysUser me, boolean manager) {
        Long buyerId = reqBuyerId == null ? me.getId() : reqBuyerId;
        if (!manager && !Objects.equals(buyerId, me.getId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只能把自己设为供应商责任人");
        }
        return buyerId;
    }

    /** 责任人姓名快照，保存当时的名字 */
    private String buyerNameOf(Long buyerId) {
        SysUser buyer = sysUserMapper.selectById(buyerId);
        if (buyer == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "责任人不存在");
        }
        return buyer.getRealName();
    }

    private void checkNameUnique(String name, Long excludeId) {
        LambdaQueryWrapper<Supplier> w = Wrappers.<Supplier>lambdaQuery()
                .eq(Supplier::getName, name.trim());
        if (excludeId != null) {
            w.ne(Supplier::getId, excludeId);
        }
        w.last("LIMIT 1");
        if (supplierMapper.selectOne(w) != null) {
            throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS, "该供应商已存在：" + name.trim());
        }
    }

    private Supplier getExisting(Long id) {
        Supplier s = supplierMapper.selectById(id);
        if (s == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "供应商不存在或已被删除");
        }
        return s;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
