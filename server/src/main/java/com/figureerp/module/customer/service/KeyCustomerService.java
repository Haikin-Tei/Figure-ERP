package com.figureerp.module.customer.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.customer.constant.CustomerStatus;
import com.figureerp.module.customer.converter.KeyCustomerConverter;
import com.figureerp.module.customer.dto.CustomerOrderStat;
import com.figureerp.module.customer.dto.KeyCustomerQuery;
import com.figureerp.module.customer.dto.KeyCustomerSaveRequest;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
import com.figureerp.module.customer.vo.KeyCustomerOptionVO;
import com.figureerp.module.customer.vo.KeyCustomerSummaryVO;
import com.figureerp.module.customer.vo.KeyCustomerVO;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 大客户档案的查询与维护。
 * <p>
 * 权限模型：
 * <ul>
 *   <li><b>查询</b>：所有登录用户可看 —— 客户资料是全公司共用的经营信息，
 *       客服、物流查收货地址时也要用；列表（CUS-01）只给脱敏字段（打码手机号、月日、年代称呼），
 *       需要联系客户或看完整生日 / 年龄时点「查看」调详情（CUS-05）；</li>
 *   <li><b>新增 / 编辑</b>：销售岗或主管级及以上。大客户归销售维护，
 *       让后勤随意改客户手机号只会制造脏数据；</li>
 *   <li><b>停止 / 恢复维护</b>：仅主管级及以上 —— 停掉等于让客户退出服务名单，
 *       由主管决定比让专员随手点更稳妥。</li>
 * </ul>
 * <b>不做物理删除</b>：客户一旦成过交，订单里就留着 customer_id，
 * 删档案会让「买过什么」变成孤儿数据，所以只提供「停止维护」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KeyCustomerService {

    private final KeyCustomerMapper customerMapper;
    private final CurrentUserService currentUserService;

    /* ================= 查询 ================= */

    public PageResult<KeyCustomerVO> page(KeyCustomerQuery q) {
        SysUser me = currentUserService.require();
        boolean canEdit = canWrite(me);
        boolean canStop = UserRole.canManage(me.getRole());
        LocalDate today = LocalDate.now();

        LambdaQueryWrapper<KeyCustomer> w = Wrappers.lambdaQuery();

        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(KeyCustomer::getName, kw)
                    .or().like(KeyCustomer::getPhone, kw)
                    .or().like(KeyCustomer::getRemark, kw));
        }
        if (q.getStatus() != null) {
            w.eq(KeyCustomer::getStatus, q.getStatus());
        }
        if (q.getBirthMonth() != null) {
            // MONTH(NULL) 为 NULL，未填生日的客户自然被排除，不需要额外判空
            w.apply("MONTH(birthday) = {0}", q.getBirthMonth());
        }

        applySort(w, q.getSortBy());

        Page<KeyCustomer> page = customerMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);

        // 一页的成交汇总一条 GROUP BY 取回，避免逐行查订单；列表口径只给脱敏字段
        Map<Long, CustomerOrderStat> stats = statsOf(page.getRecords());
        return PageResult.of(page, c -> KeyCustomerConverter.toVO(
                c, stats.get(c.getId()), canEdit, canStop, today));
    }

    public KeyCustomerVO detail(Long id) {
        SysUser me = currentUserService.require();
        KeyCustomer c = getExisting(id);
        Map<Long, CustomerOrderStat> stats = statsOf(List.of(c));
        // 详情给完整手机号 / 完整生日 / 具体年龄（「查看」弹窗与编辑回填都走这里）
        return KeyCustomerConverter.toVO(c, stats.get(c.getId()),
                canWrite(me), UserRole.canManage(me.getRole()), LocalDate.now(), true);
    }

    /** 顶部统计：总数 / 维护中 / 停止维护 / 本月生日 / 有成交 */
    public KeyCustomerSummaryVO summary() {
        long total = count(Wrappers.lambdaQuery());
        long maintaining = count(Wrappers.<KeyCustomer>lambdaQuery()
                .eq(KeyCustomer::getStatus, CustomerStatus.MAINTAINING));
        long stopped = count(Wrappers.<KeyCustomer>lambdaQuery()
                .eq(KeyCustomer::getStatus, CustomerStatus.STOPPED));

        // 本月生日：只看还在维护的客户 —— 停止维护的人不该再占用礼品预算
        LocalDate today = LocalDate.now();
        long birthdayThisMonth = count(Wrappers.<KeyCustomer>lambdaQuery()
                .eq(KeyCustomer::getStatus, CustomerStatus.MAINTAINING)
                .isNotNull(KeyCustomer::getBirthday)
                .apply("MONTH(birthday) = {0}", today.getMonthValue()));

        long withOrders = customerMapper.countCustomersWithOrders();
        return new KeyCustomerSummaryVO(total, maintaining, stopped, birthdayThisMonth, withOrders);
    }

    /** 字典：维护状态 */
    public Map<String, Object> dicts() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("statuses", CustomerStatus.dict());
        return data;
    }

    /**
     * 录销售订单时的客户下拉。
     * <p>
     * 只返回「维护中」的客户：停止维护的人不该再产生新订单，
     * 历史单仍能用 customer_id 回查，不受影响。
     *
     * @param keyword 姓名 / 手机号模糊匹配
     */
    public List<KeyCustomerOptionVO> options(String keyword) {
        currentUserService.require();

        LambdaQueryWrapper<KeyCustomer> w = Wrappers.<KeyCustomer>lambdaQuery()
                .eq(KeyCustomer::getStatus, CustomerStatus.MAINTAINING)
                .orderByAsc(KeyCustomer::getName)
                .last("LIMIT 200");
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(x -> x.like(KeyCustomer::getName, kw).or().like(KeyCustomer::getPhone, kw));
        }
        return customerMapper.selectList(w).stream()
                .map(KeyCustomerConverter::toOption)
                .toList();
    }

    /* ================= 维护 ================= */

    @Transactional(rollbackFor = Exception.class)
    public Long create(KeyCustomerSaveRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        validate(req);
        String name = req.getName().trim();
        checkNameUnique(name, null);
        checkPhoneUnique(req.getPhone(), name, null);

        KeyCustomer c = new KeyCustomer();
        c.setName(name);
        c.setPhone(blankToNull(req.getPhone()));
        c.setBirthday(req.getBirthday());
        c.setProvince(blankToNull(req.getProvince()));
        c.setCity(blankToNull(req.getCity()));
        c.setDistrict(blankToNull(req.getDistrict()));
        c.setAddress(blankToNull(req.getAddress()));
        c.setRemark(blankToNull(req.getRemark()));
        c.setStatus(CustomerStatus.isValid(req.getStatus()) ? req.getStatus() : CustomerStatus.MAINTAINING);
        customerMapper.insert(c);

        log.info("新增大客户: id={} name={} operator={}", c.getId(), c.getName(), me.getRealName());
        return c.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, KeyCustomerSaveRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        KeyCustomer existing = getExisting(id);
        validate(req);
        String name = req.getName().trim();
        checkNameUnique(name, id);
        checkPhoneUnique(req.getPhone(), name, id);

        // 显式 set 每一列（含 null）：updateById 默认跳过 null，
        // 会把「清空手机号 / 生日」当成「不修改」
        customerMapper.update(null, Wrappers.<KeyCustomer>lambdaUpdate()
                .eq(KeyCustomer::getId, id)
                .set(KeyCustomer::getName, name)
                .set(KeyCustomer::getPhone, blankToNull(req.getPhone()))
                .set(KeyCustomer::getBirthday, req.getBirthday())
                .set(KeyCustomer::getProvince, blankToNull(req.getProvince()))
                .set(KeyCustomer::getCity, blankToNull(req.getCity()))
                .set(KeyCustomer::getDistrict, blankToNull(req.getDistrict()))
                .set(KeyCustomer::getAddress, blankToNull(req.getAddress()))
                .set(KeyCustomer::getRemark, blankToNull(req.getRemark()))
                .set(KeyCustomer::getStatus, CustomerStatus.isValid(req.getStatus())
                        ? req.getStatus() : existing.getStatus())
                .set(KeyCustomer::getUpdateTime, LocalDateTime.now()));

        log.info("编辑大客户: id={} name={} operator={}", id, name, me.getRealName());
    }

    /**
     * 停止 / 恢复维护。
     * <p>
     * 停止后档案与历史订单都保留，只是不再参与生日提醒、不再出现在录单下拉里。
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer status) {
        currentUserService.requireManager("修改大客户维护状态");
        if (!CustomerStatus.isValid(status)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "状态值只能是 1（维护中）或 0（停止维护）");
        }
        KeyCustomer existing = getExisting(id);
        if (status.equals(existing.getStatus())) {
            return;
        }
        customerMapper.update(null, Wrappers.<KeyCustomer>lambdaUpdate()
                .eq(KeyCustomer::getId, id)
                .set(KeyCustomer::getStatus, status)
                .set(KeyCustomer::getUpdateTime, LocalDateTime.now()));

        log.info("大客户维护状态变更: id={} name={} {} -> {}",
                id, existing.getName(), CustomerStatus.labelOf(existing.getStatus()), CustomerStatus.labelOf(status));
    }

    /* ================= 内部方法 ================= */

    /** 销售岗或主管级及以上可以维护客户档案 */
    private boolean canWrite(SysUser me) {
        return UserRole.canManage(me.getRole()) || UserRole.isSales(me.getRole());
    }

    private void requireWriter(SysUser me) {
        if (!canWrite(me)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有销售岗或主管级及以上可以维护大客户档案");
        }
    }

    /** 按客户批量查成交汇总；空集合直接返回空 Map，避免拼出 IN () 语法错误 */
    private Map<Long, CustomerOrderStat> statsOf(List<KeyCustomer> customers) {
        if (customers == null || customers.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> ids = customers.stream().map(KeyCustomer::getId).toList();
        return customerMapper.selectOrderStats(ids).stream()
                .collect(Collectors.toMap(CustomerOrderStat::getCustomerId, Function.identity()));
    }

    private long count(LambdaQueryWrapper<KeyCustomer> w) {
        Long c = customerMapper.selectCount(w);
        return c == null ? 0 : c;
    }

    /**
     * 排序。
     * <p>
     * {@code birthdayAsc} 要的是「谁的生日先到」，不是「按月份排列」——这两件事不一样：
     * 今天 12 月 10 日时，1 月 17 日生的客户只剩 38 天，而 12 月 13 日生的只剩 3 天，
     * 单纯 {@code ORDER BY MONTH(birthday)} 会把 1 月的排到最前面，完全反过来。
     * <p>
     * 所以用「从今天起的循环位置」排：今年还没到的生日（含今天）排在前面，
     * 今年已经过掉的排在后面（它们的下一次在明年），组内再按 月 → 日 升序。
     * 这样跨年也对，且不需要在 SQL 里做日期加法。
     * {@code birthday IS NULL} 放在最前，让没填生日的人沉到最后（MySQL 里 0 排在 1 前面）。
     */
    private void applySort(LambdaQueryWrapper<KeyCustomer> w, String sortBy) {
        switch (sortBy == null ? "createDesc" : sortBy) {
            case "nameAsc" -> w.orderByAsc(KeyCustomer::getName).orderByDesc(KeyCustomer::getId);
            case "birthdayAsc" -> w.last("""
                    ORDER BY birthday IS NULL,
                             CASE WHEN (MONTH(birthday) > MONTH(CURDATE()))
                                    OR (MONTH(birthday) = MONTH(CURDATE()) AND DAY(birthday) >= DAY(CURDATE()))
                                  THEN 0 ELSE 1 END,
                             MONTH(birthday) ASC,
                             DAY(birthday) ASC,
                             id DESC""");
            default -> w.orderByDesc(KeyCustomer::getCreateTime).orderByDesc(KeyCustomer::getId);
        }
    }

    private void validate(KeyCustomerSaveRequest req) {
        if (req.getStatus() != null && !CustomerStatus.isValid(req.getStatus())) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "状态值只能是 1（维护中）或 0（停止维护）");
        }
        LocalDate birthday = req.getBirthday();
        if (birthday != null && birthday.isAfter(LocalDate.now())) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "生日不能是未来日期");
        }
    }

    /** 姓名在未删除记录内唯一，避免同一个人建两份档案、订单分散在两条名下 */
    private void checkNameUnique(String name, Long excludeId) {
        LambdaQueryWrapper<KeyCustomer> w = Wrappers.<KeyCustomer>lambdaQuery()
                .eq(KeyCustomer::getName, name);
        if (excludeId != null) {
            w.ne(KeyCustomer::getId, excludeId);
        }
        w.last("LIMIT 1");
        if (customerMapper.selectOne(w) != null) {
            throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS, "已存在同名客户：" + name);
        }
    }

    /**
     * 手机号查重：命中别人就拦下来，并告知是哪个客户在用。
     * <p>
     * 不建物理唯一索引（逻辑删除后要能重新录入），只在 Service 层按未删除范围校验。
     * 号码不填则跳过。
     */
    private void checkPhoneUnique(String phone, String name, Long excludeId) {
        if (!StringUtils.hasText(phone)) {
            return;
        }
        LambdaQueryWrapper<KeyCustomer> w = Wrappers.<KeyCustomer>lambdaQuery()
                .eq(KeyCustomer::getPhone, phone.trim());
        if (excludeId != null) {
            w.ne(KeyCustomer::getId, excludeId);
        }
        w.last("LIMIT 1");
        KeyCustomer dup = customerMapper.selectOne(w);
        if (dup != null) {
            throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS,
                    "手机号 " + phone.trim() + " 已被客户「" + dup.getName() + "」使用");
        }
    }

    private KeyCustomer getExisting(Long id) {
        KeyCustomer c = customerMapper.selectById(id);
        if (c == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "客户不存在或已被删除");
        }
        return c;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
