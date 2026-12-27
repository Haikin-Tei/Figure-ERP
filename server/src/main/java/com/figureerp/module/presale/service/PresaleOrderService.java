package com.figureerp.module.presale.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
import com.figureerp.module.presale.constant.PresaleStatus;
import com.figureerp.module.presale.converter.PresaleOrderConverter;
import com.figureerp.module.presale.dto.PresaleOrderQuery;
import com.figureerp.module.presale.dto.PresaleOrderSaveRequest;
import com.figureerp.module.presale.dto.PresaleOrderStatusRequest;
import com.figureerp.module.presale.entity.PresaleOrder;
import com.figureerp.module.presale.mapper.PresaleOrderMapper;
import com.figureerp.module.presale.vo.PresaleOrderVO;
import com.figureerp.module.presale.vo.PresaleSummaryVO;
import com.figureerp.module.stock.entity.Warehouse;
import com.figureerp.module.stock.mapper.WarehouseMapper;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 预售订单（订单管理 → 预售订单 / 新增预售订单）查询与维护。
 * <p>
 * 业务约定：
 * <ul>
 *   <li><b>定金 + 尾款</b>：新货预告时收一部分定金，到货后通知客户补尾款；
 *       订单总额 = 预售价 × 件数，尾款 = 总额 − 定金，均由后端重算；
 *       定金必须大于 0 且小于总额；</li>
 *   <li><b>交期不定、不受时效影响</b>：不设到期 / 失效时间，没有任何按时间自动取消 /
 *       逾期的逻辑，{@code arrivalNote} 只是给人看的到货说明（可空）；</li>
 *   <li><b>状态单向流转</b>：P 待付定金 → A 已付定金（待到货）→ B 待付尾款（货到）→
 *       D 已完成；未完成前可取消成 X。判定集中在 {@link PresaleStatus#canTransit}；</li>
 *   <li><b>不扣库存</b>：与销售订单同一口径，订单只记交易事实。</li>
 * </ul>
 * 权限：查询对所有登录用户开放；新增 / 编辑 / 状态流转 / 删除限销售岗或主管级及以上。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PresaleOrderService {

    /** 预售单号前缀：PreSale */
    private static final String NO_PREFIX = "PS";
    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter REMARK_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** 备注列长度上限，超出时截掉最早的内容、保留最新留痕 */
    private static final int REMARK_MAX_LENGTH = 500;
    /** receiver_address 列宽，拼接后超长直接报错，避免静默截断 */
    private static final int ADDRESS_MAX_LENGTH = 500;
    /** 直辖市 / 省直辖县的市级占位节点，拼接完整地址时跳过 */
    private static final Set<String> PLACEHOLDER_CITIES =
            Set.of("市辖区", "县", "省直辖县级行政区划", "自治区直辖县级行政区划");

    private final PresaleOrderMapper presaleOrderMapper;
    private final CurrentUserService currentUserService;
    /** 只用于校验 customer_id 是否存在、补齐姓名电话；单向依赖「预售 → 大客户」，无循环 */
    private final KeyCustomerMapper keyCustomerMapper;
    /** 只用于发货仓库（发货地址）校验与名称补齐，只读仓库主数据 */
    private final WarehouseMapper warehouseMapper;

    /* ================= 查询 ================= */

    /**
     * 分页查询预售订单，按预售下单时间倒序（最新预购的在最上面）。
     * keyword 匹配预售单号 / 商品名称 / 客户姓名 / 客户电话。
     */
    public PageResult<PresaleOrderVO> page(PresaleOrderQuery q) {
        SysUser me = currentUserService.require();
        boolean canWrite = canWrite(me);

        LambdaQueryWrapper<PresaleOrder> w = Wrappers.lambdaQuery();
        if (StringUtils.hasText(q.getStatus())) {
            w.eq(PresaleOrder::getStatus, q.getStatus().trim());
        }
        if (q.getStartDate() != null) {
            w.ge(PresaleOrder::getPresaleTime, q.getStartDate().atStartOfDay());
        }
        if (q.getEndDate() != null) {
            // 用「次日零点前」而不是 <= 当天零点，否则最后一天的订单会被漏掉
            w.lt(PresaleOrder::getPresaleTime, q.getEndDate().plusDays(1).atStartOfDay());
        }
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(PresaleOrder::getPresaleNo, kw)
                    .or().like(PresaleOrder::getProductName, kw)
                    .or().like(PresaleOrder::getCustomerName, kw)
                    .or().like(PresaleOrder::getCustomerPhone, kw));
        }
        w.orderByDesc(PresaleOrder::getPresaleTime).orderByDesc(PresaleOrder::getId);

        Page<PresaleOrder> page = presaleOrderMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);
        // 列表脱敏：customerPhone 不下发（恒为 null），只给 customerPhoneMasked
        PageResult<PresaleOrderVO> result = PageResult.of(page, o -> PresaleOrderConverter.toVO(o, canWrite, false));
        annotateWarehouses(result.records());
        return result;
    }

    /** 顶部统计卡：总数 / 待付定金 / 待付尾款 / 已完成 / 已收定金 / 待收尾款 / 已完成成交额 */
    public PresaleSummaryVO summary() {
        currentUserService.require();
        PresaleSummaryVO vo = presaleOrderMapper.summary();
        if (vo == null) {
            vo = new PresaleSummaryVO();
        }
        vo.setTotal(zero(vo.getTotal()));
        vo.setPendingDeposit(zero(vo.getPendingDeposit()));
        vo.setDepositPaid(zero(vo.getDepositPaid()));
        vo.setPendingBalance(zero(vo.getPendingBalance()));
        vo.setFinishedCount(zero(vo.getFinishedCount()));
        vo.setDepositReceived(money(vo.getDepositReceived()));
        vo.setBalancePending(money(vo.getBalancePending()));
        vo.setFinishedAmount(money(vo.getFinishedAmount()));
        return vo;
    }

    /** 字典：预售订单状态，供前端下拉 / 标签渲染 */
    public Map<String, Object> dicts() {
        currentUserService.require();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("statuses", PresaleStatus.dict());
        return data;
    }

    /** 预售订单详情 */
    public PresaleOrderVO detail(Long id) {
        SysUser me = currentUserService.require();
        // 详情返回完整买家电话，供列表操作栏「眼睛」按需查看与编辑页回填
        PresaleOrderVO vo = PresaleOrderConverter.toVO(getExisting(id), canWrite(me), true);
        annotateWarehouses(List.of(vo));
        return vo;
    }

    /* ================= 维护 ================= */

    /**
     * 新增预售订单：初始状态固定「待付定金」，经办人取当前登录用户姓名。
     * 单号留空时生成 {@code PS + yyyyMMdd + 4 位}；手填时校验未删除记录内唯一。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long create(PresaleOrderSaveRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);

        PresaleOrder order = new PresaleOrder();
        String no = StringUtils.hasText(req.getPresaleNo()) ? req.getPresaleNo().trim() : generateNo();
        checkNoUnique(no, null);
        order.setPresaleNo(no);
        order.setStatus(PresaleStatus.PENDING_DEPOSIT);
        order.setOperator(me.getRealName());
        applyFields(order, req, null);

        presaleOrderMapper.insert(order);
        log.info("新增预售订单 {}：商品「{}」总额 {} 元（定金 {} + 尾款 {}），客户 {}，经办人 {}",
                no, order.getProductName(), order.getTotalAmount(), order.getDepositAmount(),
                order.getBalanceAmount(), order.getCustomerName(), me.getRealName());
        return order.getId();
    }

    /**
     * 编辑预售订单：待付定金 / 已付定金 / 待付尾款可以改（已完成、已取消不可改）。
     * 单号保留原值（入参 presaleNo 忽略）；可空字段传空会真正清空（显式 set 每一列）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, PresaleOrderSaveRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        PresaleOrder existing = getExisting(id);
        if (!PresaleStatus.isEditable(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "「" + PresaleStatus.labelOf(existing.getStatus()) + "」的预售订单不能编辑，"
                            + "只有「待付定金」「已付定金」「待付尾款」可以编辑");
        }

        PresaleOrder draft = new PresaleOrder();
        applyFields(draft, req, existing.getWarehouseId());

        // 显式 set 每一列（含 null）：updateById 默认跳过 null，
        // 会把「清空到货说明 / 客户 / 收货地址」当成「不修改」
        presaleOrderMapper.update(null, Wrappers.<PresaleOrder>lambdaUpdate()
                .eq(PresaleOrder::getId, id)
                .set(PresaleOrder::getPresaleTime, draft.getPresaleTime())
                .set(PresaleOrder::getProductId, draft.getProductId())
                .set(PresaleOrder::getProductName, draft.getProductName())
                .set(PresaleOrder::getProductCode, draft.getProductCode())
                .set(PresaleOrder::getQuantity, draft.getQuantity())
                .set(PresaleOrder::getUnitPrice, draft.getUnitPrice())
                .set(PresaleOrder::getTotalAmount, draft.getTotalAmount())
                .set(PresaleOrder::getDepositAmount, draft.getDepositAmount())
                .set(PresaleOrder::getBalanceAmount, draft.getBalanceAmount())
                .set(PresaleOrder::getArrivalNote, draft.getArrivalNote())
                .set(PresaleOrder::getCustomerId, draft.getCustomerId())
                .set(PresaleOrder::getCustomerName, draft.getCustomerName())
                .set(PresaleOrder::getCustomerPhone, draft.getCustomerPhone())
                .set(PresaleOrder::getWarehouseId, draft.getWarehouseId())
                .set(PresaleOrder::getProvince, draft.getProvince())
                .set(PresaleOrder::getCity, draft.getCity())
                .set(PresaleOrder::getDistrict, draft.getDistrict())
                .set(PresaleOrder::getAddressDetail, draft.getAddressDetail())
                .set(PresaleOrder::getReceiverAddress, draft.getReceiverAddress())
                .set(PresaleOrder::getRemark, draft.getRemark())
                .set(PresaleOrder::getUpdateTime, LocalDateTime.now()));

        log.info("编辑预售订单: id={} no={} operator={}", id, existing.getPresaleNo(), me.getRealName());
    }

    /**
     * 状态流转：P→A 收定金、A→B 到货（通知补尾款）、B→D 收尾款完成、P/A/B→X 取消。
     * 单向不可回退；备注追加一行留痕，取消时 {@code remark} 同时记为取消原因。
     */
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, PresaleOrderStatusRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        PresaleOrder order = getExisting(id);

        String from = order.getStatus();
        String to = req.getStatus() == null ? null : req.getStatus().trim();
        if (!PresaleStatus.isValid(to)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "状态只能是 P、A、B、D、X");
        }
        if (!PresaleStatus.canTransit(from, to)) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "预售订单当前是「" + PresaleStatus.labelOf(from) + "」，不能改成「"
                            + PresaleStatus.labelOf(to) + "」");
        }

        LocalDateTime now = LocalDateTime.now();
        order.setStatus(to);
        switch (to) {
            case PresaleStatus.DEPOSIT_PAID -> order.setDepositTime(now);
            case PresaleStatus.PENDING_BALANCE -> order.setArrivalTime(now);
            case PresaleStatus.FINISHED -> {
                order.setBalanceTime(now);
                order.setFinishTime(now);
            }
            case PresaleStatus.CANCELLED -> {
                order.setCancelTime(now);
                order.setCancelReason(trimToNull(req.getRemark()));
            }
            default -> {
                // 不会走到：canTransit 已限定目标状态
            }
        }
        if (StringUtils.hasText(req.getRemark())) {
            appendRemark(order, "[" + now.format(REMARK_TIME) + "] "
                    + PresaleStatus.labelOf(to) + "：" + req.getRemark().trim());
        }
        presaleOrderMapper.updateById(order);
    }

    /** 删除预售订单：仅「待付定金」（未收款）与「已取消」可删（逻辑删除） */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        PresaleOrder order = getExisting(id);
        if (!PresaleStatus.isDeletable(order.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "「" + PresaleStatus.labelOf(order.getStatus()) + "」的预售订单不能删除："
                            + "只有「待付定金」或「已取消」可以删除，已收定金 / 已完成的订单请保留对账");
        }
        presaleOrderMapper.deleteById(id);
        log.info("删除预售订单: id={} no={} operator={}", id, order.getPresaleNo(), me.getRealName());
    }

    /* ================= 内部方法 ================= */

    /** 写权限：销售岗（销售主管 / 销售专员）或主管级及以上（与销售订单同口径） */
    private boolean canWrite(SysUser user) {
        String role = user == null ? null : user.getRole();
        return UserRole.isSales(role) || UserRole.canManage(role);
    }

    private void requireWriter(SysUser user) {
        if (!canWrite(user)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有销售岗或主管可以维护预售订单");
        }
    }

    private PresaleOrder getExisting(Long id) {
        PresaleOrder order = presaleOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "预售订单不存在或已删除");
        }
        return order;
    }

    /**
     * 把入参套到实体上（新增与编辑共用）：校验大客户 / 仓库 / 地址，
     * 重算总额、尾款，校验定金。
     *
     * @param fallbackWarehouseId 入参没传 warehouseId 时用的仓库（新增传 null → 默认上海库；编辑传原值）
     */
    private void applyFields(PresaleOrder order, PresaleOrderSaveRequest req, Long fallbackWarehouseId) {
        // 关联大客户：传了必须存在（逻辑删除的取不到），入参姓名电话优先、档案兜底
        KeyCustomer customer = req.getCustomerId() == null ? null : keyCustomerMapper.selectById(req.getCustomerId());
        if (req.getCustomerId() != null && customer == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "关联的大客户不存在或已被删除");
        }
        order.setCustomerId(customer == null ? null : customer.getId());
        String name = trimToNull(req.getCustomerName());
        if (name == null && customer != null) {
            name = trimToNull(customer.getName());
        }
        if (name == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "请填写客户姓名（或选择关联大客户）");
        }
        order.setCustomerName(name);
        order.setCustomerPhone(trimToNull(req.getCustomerPhone()) != null
                ? trimToNull(req.getCustomerPhone())
                : (customer == null ? null : trimToNull(customer.getPhone())));

        order.setPresaleTime(req.getPresaleTime());
        order.setProductId(req.getProductId());
        order.setProductName(req.getProductName().trim());
        order.setProductCode(trimToNull(req.getProductCode()));

        BigDecimal unitPrice = nz(req.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
        if (unitPrice.signum() <= 0) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "预售价必须大于 0");
        }
        int qty = req.getQuantity() == null ? 0 : req.getQuantity();
        if (qty < 1) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "件数至少为 1");
        }
        BigDecimal total = unitPrice.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal deposit = nz(req.getDepositAmount()).setScale(2, RoundingMode.HALF_UP);
        if (deposit.signum() <= 0) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "定金必须大于 0");
        }
        if (deposit.compareTo(total) >= 0) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "定金必须小于订单总额（需留尾款）");
        }
        order.setUnitPrice(unitPrice);
        order.setQuantity(qty);
        order.setTotalAmount(total);
        order.setDepositAmount(deposit);
        order.setBalanceAmount(total.subtract(deposit).setScale(2, RoundingMode.HALF_UP));
        order.setArrivalNote(trimToNull(req.getArrivalNote()));

        applyWarehouse(order, req, fallbackWarehouseId);
        order.setProvince(trimToNull(req.getProvince()));
        order.setCity(trimToNull(req.getCity()));
        order.setDistrict(trimToNull(req.getDistrict()));
        order.setAddressDetail(trimToNull(req.getAddressDetail()));
        order.setReceiverAddress(resolveReceiverAddress(req));
        order.setRemark(trimToNull(req.getRemark()));
    }

    /* ---------- 发货地址（发货仓库） ---------- */

    /** 发货仓库：入参传了校验后写入；没传时用 fallback（编辑原值 / 新增默认首个正常仓） */
    private void applyWarehouse(PresaleOrder order, PresaleOrderSaveRequest req, Long fallbackWarehouseId) {
        Long requested = req.getWarehouseId();
        if (requested != null) {
            Warehouse warehouse = warehouseMapper.selectById(requested);
            if (warehouse == null) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "发货仓库不存在或已被删除");
            }
            if ("Y".equalsIgnoreCase(warehouse.getIsReturn())) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "退货仓不能作为发货地址");
            }
            order.setWarehouseId(warehouse.getId());
            return;
        }
        order.setWarehouseId(fallbackWarehouseId != null ? fallbackWarehouseId : defaultWarehouseId());
    }

    /** 默认发货仓：首个「使用中 + 正常仓」，按 sort_no、id 升序（当前即上海库） */
    private Long defaultWarehouseId() {
        List<Warehouse> list = warehouseMapper.selectList(Wrappers.<Warehouse>lambdaQuery()
                .eq(Warehouse::getIsReturn, "N")
                .eq(Warehouse::getStatus, "A")
                .orderByAsc(Warehouse::getSortNo)
                .orderByAsc(Warehouse::getId)
                .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0).getId();
    }

    /** 补齐发货仓库名称 / 地址（列表、详情共用） */
    private void annotateWarehouses(List<PresaleOrderVO> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        Set<Long> warehouseIds = records.stream()
                .map(PresaleOrderVO::getWarehouseId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (warehouseIds.isEmpty()) {
            return;
        }
        Map<Long, Warehouse> warehouses = warehouseMapper.selectBatchIds(warehouseIds).stream()
                .collect(Collectors.toMap(Warehouse::getId, w -> w));
        for (PresaleOrderVO vo : records) {
            Warehouse warehouse = vo.getWarehouseId() == null ? null : warehouses.get(vo.getWarehouseId());
            if (warehouse != null) {
                vo.setWarehouseName(warehouse.getWarehouseName());
                vo.setWarehouseAddress(warehouse.getWarehouseAddress());
            }
        }
    }

    /* ---------- 收货地址 ---------- */

    /** 收货地址：省 / 市 / 区三段 + 门牌号 → 完整地址（与销售订单同一口径；可空） */
    private String resolveReceiverAddress(PresaleOrderSaveRequest req) {
        String province = trimToNull(req.getProvince());
        String city = trimToNull(req.getCity());
        String district = trimToNull(req.getDistrict());
        String detail = trimToNull(req.getAddressDetail());
        String legacy = trimToNull(req.getReceiverAddress());

        if (province == null && city == null && district == null) {
            return detail != null ? detail : legacy;
        }
        if (province == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "收货地址请先选择省份，再选城市");
        }
        if (city == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "收货地址请选择城市");
        }
        if (district == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "收货地址请选择区 / 县");
        }

        StringBuilder address = new StringBuilder();
        appendAddressPart(address, province);
        if (!PLACEHOLDER_CITIES.contains(city)) {
            appendAddressPart(address, city);
        }
        appendAddressPart(address, district);
        appendAddressPart(address, detail);

        String value = address.toString();
        if (value.length() > ADDRESS_MAX_LENGTH) {
            throw new BusinessException(ResultCode.PARAM_INVALID,
                    "收货地址过长（" + value.length() + " 字），请精简门牌号（最多 " + ADDRESS_MAX_LENGTH + " 字）");
        }
        return value.isEmpty() ? null : value;
    }

    private static void appendAddressPart(StringBuilder sb, String part) {
        if (part == null || part.isBlank()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(' ');
        }
        sb.append(part);
    }

    /** 单号：PS + yyyyMMdd + 4 位序号（取号含已删除记录，号不复用） */
    private String generateNo() {
        String prefix = NO_PREFIX + LocalDate.now().format(NO_DATE);
        int next = presaleOrderMapper.maxNoSeq(prefix, prefix.length()) + 1;
        if (next > 9999) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "当日预售单号已用尽，请手动填写预售单号");
        }
        return prefix + String.format("%04d", next);
    }

    /** 预售单号未删除记录内唯一（逻辑删除后允许重新使用同一个号） */
    private void checkNoUnique(String presaleNo, Long excludeId) {
        LambdaQueryWrapper<PresaleOrder> wrapper = Wrappers.<PresaleOrder>lambdaQuery()
                .eq(PresaleOrder::getPresaleNo, presaleNo);
        if (excludeId != null) {
            wrapper.ne(PresaleOrder::getId, excludeId);
        }
        if (presaleOrderMapper.selectCount(wrapper) > 0) {
            throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS, "预售单号已存在：" + presaleNo);
        }
    }

    /** 备注追加一行；超过列长时截掉最早的内容，保住最近的操作留痕 */
    private void appendRemark(PresaleOrder order, String line) {
        String old = StringUtils.hasText(order.getRemark()) ? order.getRemark() : "";
        String next = old.isBlank() ? line : old + "\n" + line;
        if (next.length() > REMARK_MAX_LENGTH) {
            next = next.substring(next.length() - REMARK_MAX_LENGTH);
        }
        order.setRemark(next);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static Long zero(Long value) {
        return value == null ? 0L : value;
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
