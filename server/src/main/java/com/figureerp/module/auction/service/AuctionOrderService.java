package com.figureerp.module.auction.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.auction.constant.AuctionItemCondition;
import com.figureerp.module.auction.converter.AuctionOrderConverter;
import com.figureerp.module.auction.dto.AuctionOrderQuery;
import com.figureerp.module.auction.dto.AuctionOrderSaveRequest;
import com.figureerp.module.auction.dto.AuctionOrderStatusRequest;
import com.figureerp.module.auction.entity.AuctionOrder;
import com.figureerp.module.auction.mapper.AuctionOrderMapper;
import com.figureerp.module.auction.vo.AuctionOrderVO;
import com.figureerp.module.auction.vo.AuctionSummaryVO;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
import com.figureerp.module.order.constant.SalesOrderStatus;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 拍卖订单（订单管理 → 拍卖订单 / 新增拍卖订单）查询与维护。
 * <p>
 * 业务约定：
 * <ul>
 *   <li><b>一件拍品一条记录</b>：直播间按「一口价」成交（不设竞价过程），
 *       拍品多为二手闲置手办，记录是否二手与产品状态（多选：全新未拆 / 已拆未摆 / 已摆无盒 / 有损缺件），
 *       可上传一张展示图片方便辨认；</li>
 *   <li><b>金额只在后端算</b>：成交金额 = 一口价 × 件数，前端只显示；</li>
 *   <li><b>不扣库存</b>：与销售订单同一口径，订单只记交易事实，出库走出入库单；</li>
 *   <li><b>状态沿用销售订单状态机</b>：P 待发货 → S 已发货 → D 已完成，P / S 可取消成 X；
 *       待发货可编辑，待发货与已取消可删除。</li>
 * </ul>
 * 权限：查询对所有登录用户开放；新增 / 编辑 / 状态流转 / 删除限销售岗或主管级及以上。
 * 买家电话：列表分页不下发明文（只给 customerPhoneMasked），完整号码只在详情返回。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuctionOrderService {

    /** 拍卖单号前缀：Auction */
    private static final String NO_PREFIX = "AU";
    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter REMARK_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** 备注列长度上限，超出时截掉最早的内容、保留最新留痕 */
    private static final int REMARK_MAX_LENGTH = 500;
    /** receiver_address 列宽，拼接后超长直接报错，避免静默截断 */
    private static final int ADDRESS_MAX_LENGTH = 500;
    /** 直辖市 / 省直辖县的市级占位节点，拼接完整地址时跳过 */
    private static final Set<String> PLACEHOLDER_CITIES =
            Set.of("市辖区", "县", "省直辖县级行政区划", "自治区直辖县级行政区划");

    private final AuctionOrderMapper auctionOrderMapper;
    private final CurrentUserService currentUserService;
    /** 只用于校验 customer_id 是否存在、补齐姓名电话；单向依赖「拍卖 → 大客户」，无循环 */
    private final KeyCustomerMapper keyCustomerMapper;
    /** 只用于发货仓库（发货地址）校验与名称补齐，只读仓库主数据 */
    private final WarehouseMapper warehouseMapper;

    /* ================= 查询 ================= */

    /**
     * 分页查询拍卖订单，按拍卖成交时间倒序（最新成交的在最上面）。
     * keyword 匹配拍卖单号 / 拍品名称 / 买家姓名 / 买家电话 / 直播场次。
     */
    public PageResult<AuctionOrderVO> page(AuctionOrderQuery q) {
        SysUser me = currentUserService.require();
        boolean canWrite = canWrite(me);

        LambdaQueryWrapper<AuctionOrder> w = Wrappers.lambdaQuery();
        if (StringUtils.hasText(q.getStatus())) {
            w.eq(AuctionOrder::getStatus, q.getStatus().trim());
        }
        if (q.getSecondHand() != null) {
            w.eq(AuctionOrder::getSecondHand, q.getSecondHand());
        }
        if (q.getStartDate() != null) {
            w.ge(AuctionOrder::getAuctionTime, q.getStartDate().atStartOfDay());
        }
        if (q.getEndDate() != null) {
            // 用「次日零点前」而不是 <= 当天零点，否则最后一天的订单会被漏掉
            w.lt(AuctionOrder::getAuctionTime, q.getEndDate().plusDays(1).atStartOfDay());
        }
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(AuctionOrder::getAuctionNo, kw)
                    .or().like(AuctionOrder::getProductName, kw)
                    .or().like(AuctionOrder::getCustomerName, kw)
                    .or().like(AuctionOrder::getCustomerPhone, kw)
                    .or().like(AuctionOrder::getAuctionSession, kw));
        }
        w.orderByDesc(AuctionOrder::getAuctionTime).orderByDesc(AuctionOrder::getId);

        Page<AuctionOrder> page = auctionOrderMapper.selectPage(new Page<>(q.getPage(), q.getSize()), w);
        // 列表脱敏：不下发明文手机号，只给掩码；前端点「眼睛」再调详情接口取完整号码
        PageResult<AuctionOrderVO> result = PageResult.of(page, o -> AuctionOrderConverter.toVO(o, canWrite, false));
        annotateWarehouses(result.records());
        return result;
    }

    /** 顶部统计卡：总数 / 待发货 / 已完成单数 / 累计成交额（排除已取消） */
    public AuctionSummaryVO summary() {
        currentUserService.require();
        AuctionSummaryVO vo = auctionOrderMapper.summary();
        if (vo == null) {
            vo = new AuctionSummaryVO();
        }
        if (vo.getTotal() == null) {
            vo.setTotal(0L);
        }
        if (vo.getPendingShip() == null) {
            vo.setPendingShip(0L);
        }
        if (vo.getFinishedCount() == null) {
            vo.setFinishedCount(0L);
        }
        if (vo.getTotalAmount() == null) {
            vo.setTotalAmount(BigDecimal.ZERO);
        }
        return vo;
    }

    /** 字典：拍卖单状态（沿用销售订单状态）+ 拍品成色，供前端下拉 / 标签渲染 */
    public Map<String, Object> dicts() {
        currentUserService.require();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("statuses", SalesOrderStatus.dict());
        data.put("conditions", AuctionItemCondition.dict());
        return data;
    }

    /** 拍卖订单详情（返回完整买家电话，供列表「眼睛」查看与编辑回填） */
    public AuctionOrderVO detail(Long id) {
        SysUser me = currentUserService.require();
        AuctionOrderVO vo = AuctionOrderConverter.toVO(getExisting(id), canWrite(me), true);
        annotateWarehouses(List.of(vo));
        return vo;
    }

    /* ================= 维护 ================= */

    /**
     * 新增拍卖订单：初始状态固定「待发货」，经办人取当前登录用户姓名。
     * 单号留空时生成 {@code AU + yyyyMMdd + 4 位}；手填时校验未删除记录内唯一。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long create(AuctionOrderSaveRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);

        AuctionOrder order = new AuctionOrder();
        String no = StringUtils.hasText(req.getAuctionNo()) ? req.getAuctionNo().trim() : generateNo();
        checkNoUnique(no, null);
        order.setAuctionNo(no);
        order.setStatus(SalesOrderStatus.PENDING);
        order.setOperator(me.getRealName());
        applyFields(order, req);

        auctionOrderMapper.insert(order);
        log.info("新增拍卖订单 {}：拍品「{}」一口价 {} × {} 件 = {} 元，经办人 {}",
                no, order.getProductName(), order.getPrice(), order.getQuantity(),
                order.getTotalAmount(), me.getRealName());
        return order.getId();
    }

    /**
     * 编辑拍卖订单：仅「待发货」可改（已发货 / 已完成 / 已取消以履约事实为准）。
     * 单号保留原值（入参 auctionNo 忽略）；可空字段传空会真正清空（显式 set 每一列）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, AuctionOrderSaveRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        AuctionOrder existing = getExisting(id);
        if (!SalesOrderStatus.isEditable(existing.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "「" + SalesOrderStatus.labelOf(existing.getStatus()) + "」的拍卖订单不能编辑，"
                            + "只有「待发货」可以编辑");
        }

        AuctionOrder draft = new AuctionOrder();
        applyFields(draft, req);

        // 显式 set 每一列（含 null）：updateById 默认跳过 null，
        // 会把「清空成色 / 客户 / 收货地址」当成「不修改」
        auctionOrderMapper.update(null, Wrappers.<AuctionOrder>lambdaUpdate()
                .eq(AuctionOrder::getId, id)
                .set(AuctionOrder::getImageUrl, draft.getImageUrl())
                .set(AuctionOrder::getAuctionSession, draft.getAuctionSession())
                .set(AuctionOrder::getAuctionTime, draft.getAuctionTime())
                .set(AuctionOrder::getProductId, draft.getProductId())
                .set(AuctionOrder::getProductName, draft.getProductName())
                .set(AuctionOrder::getProductCode, draft.getProductCode())
                .set(AuctionOrder::getSecondHand, draft.getSecondHand())
                .set(AuctionOrder::getProductStatus, draft.getProductStatus())
                .set(AuctionOrder::getPrice, draft.getPrice())
                .set(AuctionOrder::getQuantity, draft.getQuantity())
                .set(AuctionOrder::getTotalAmount, draft.getTotalAmount())
                .set(AuctionOrder::getCustomerId, draft.getCustomerId())
                .set(AuctionOrder::getCustomerName, draft.getCustomerName())
                .set(AuctionOrder::getCustomerPhone, draft.getCustomerPhone())
                .set(AuctionOrder::getWarehouseId, draft.getWarehouseId())
                .set(AuctionOrder::getProvince, draft.getProvince())
                .set(AuctionOrder::getCity, draft.getCity())
                .set(AuctionOrder::getDistrict, draft.getDistrict())
                .set(AuctionOrder::getAddressDetail, draft.getAddressDetail())
                .set(AuctionOrder::getReceiverAddress, draft.getReceiverAddress())
                .set(AuctionOrder::getRemark, draft.getRemark())
                .set(AuctionOrder::getUpdateTime, LocalDateTime.now()));

        log.info("编辑拍卖订单: id={} no={} operator={}", id, existing.getAuctionNo(), me.getRealName());
    }

    /**
     * 状态流转：P→S 发货、S→D 完成、P/S→X 取消（与销售订单同一状态机，单向不可回退）。
     * 顺带写入 ship_time / finish_time，备注追加一行留痕。
     */
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, AuctionOrderStatusRequest req) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        AuctionOrder order = getExisting(id);

        String from = order.getStatus();
        String to = req.getStatus() == null ? null : req.getStatus().trim();
        if (!SalesOrderStatus.canTransit(from, to)) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "拍卖订单当前是「" + SalesOrderStatus.labelOf(from) + "」，不能改成「"
                            + SalesOrderStatus.labelOf(to) + "」");
        }

        LocalDateTime now = LocalDateTime.now();
        order.setStatus(to);
        if (SalesOrderStatus.SHIPPED.equals(to)) {
            order.setShipTime(now);
        }
        if (SalesOrderStatus.FINISHED.equals(to)) {
            order.setFinishTime(now);
        }
        if (StringUtils.hasText(req.getRemark())) {
            appendRemark(order, "[" + now.format(REMARK_TIME) + "] "
                    + SalesOrderStatus.labelOf(to) + "：" + req.getRemark().trim());
        }
        auctionOrderMapper.updateById(order);
    }

    /** 删除拍卖订单：仅「待发货」与「已取消」可删（逻辑删除）；有关键履约记录的建议保留对账 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        SysUser me = currentUserService.require();
        requireWriter(me);
        AuctionOrder order = getExisting(id);
        if (!SalesOrderStatus.isDeletable(order.getStatus())) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR,
                    "「" + SalesOrderStatus.labelOf(order.getStatus()) + "」的拍卖订单不能删除："
                            + "只有「待发货」或「已取消」可以删除，已履约的订单请保留对账");
        }
        auctionOrderMapper.deleteById(id);
        log.info("删除拍卖订单: id={} no={} operator={}", id, order.getAuctionNo(), me.getRealName());
    }

    /* ================= 内部方法 ================= */

    /** 写权限：销售岗（销售主管 / 销售专员）或主管级及以上（与销售订单同口径） */
    private boolean canWrite(SysUser user) {
        String role = user == null ? null : user.getRole();
        return UserRole.isSales(role) || UserRole.canManage(role);
    }

    private void requireWriter(SysUser user) {
        if (!canWrite(user)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有销售岗或主管可以维护拍卖订单");
        }
    }

    private AuctionOrder getExisting(Long id) {
        AuctionOrder order = auctionOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException(ResultCode.DATA_NOT_FOUND, "拍卖订单不存在或已删除");
        }
        return order;
    }

    /** 把入参套到实体上（新增与编辑共用）：校验大客户 / 仓库 / 地址 / 成色，重算成交金额 */
    private void applyFields(AuctionOrder order, AuctionOrderSaveRequest req) {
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
            throw new BusinessException(ResultCode.PARAM_INVALID, "请填写买家姓名（或选择关联大客户）");
        }
        order.setCustomerName(name);
        order.setCustomerPhone(trimToNull(req.getCustomerPhone()) != null
                ? trimToNull(req.getCustomerPhone())
                : (customer == null ? null : trimToNull(customer.getPhone())));

        order.setImageUrl(trimToNull(req.getImageUrl()));
        order.setAuctionSession(trimToNull(req.getAuctionSession()));
        order.setAuctionTime(req.getAuctionTime());
        order.setProductId(req.getProductId());
        order.setProductName(req.getProductName().trim());
        order.setProductCode(trimToNull(req.getProductCode()));

        // 拍品类型：传 null 按二手处理；产品状态多选（二手 / 全新均可选、可空），校验后去重逗号拼接
        boolean secondHand = req.getSecondHand() == null || Boolean.TRUE.equals(req.getSecondHand());
        order.setSecondHand(secondHand);
        order.setProductStatus(resolveProductStatuses(req.getProductStatuses()));

        BigDecimal price = nz(req.getPrice()).setScale(2, RoundingMode.HALF_UP);
        if (price.signum() <= 0) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "一口价必须大于 0");
        }
        int qty = req.getQuantity() == null ? 0 : req.getQuantity();
        if (qty < 1) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "件数至少为 1");
        }
        order.setPrice(price);
        order.setQuantity(qty);
        order.setTotalAmount(price.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP));

        applyWarehouse(order, req);
        order.setProvince(trimToNull(req.getProvince()));
        order.setCity(trimToNull(req.getCity()));
        order.setDistrict(trimToNull(req.getDistrict()));
        order.setAddressDetail(trimToNull(req.getAddressDetail()));
        order.setReceiverAddress(resolveReceiverAddress(req));
        order.setRemark(trimToNull(req.getRemark()));
    }

    /* ---------- 产品状态（多选） ---------- */

    /**
     * 产品状态多选：逐个校验合法编码（MISB / OPENED / DISPLAYED / DAMAGED），去重保序，
     * 以逗号拼接落库；全空（或全是空白）返回 null 表示清空。
     */
    private String resolveProductStatuses(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return null;
        }
        LinkedHashSet<String> clean = new LinkedHashSet<>();
        for (String code : codes) {
            String value = trimToNull(code);
            if (value == null) {
                continue;
            }
            if (!AuctionItemCondition.isValid(value)) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "产品状态不存在：" + value);
            }
            clean.add(value);
        }
        return clean.isEmpty() ? null : String.join(",", clean);
    }

    /* ---------- 发货地址（发货仓库） ---------- */

    /** 发货仓库：入参传了校验后写入；没传时新增默认取首个正常仓，编辑保留原值 */
    private void applyWarehouse(AuctionOrder order, AuctionOrderSaveRequest req) {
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
        if (order.getWarehouseId() == null) {
            order.setWarehouseId(defaultWarehouseId());
        }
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
    private void annotateWarehouses(List<AuctionOrderVO> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        Set<Long> warehouseIds = records.stream()
                .map(AuctionOrderVO::getWarehouseId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (warehouseIds.isEmpty()) {
            return;
        }
        Map<Long, Warehouse> warehouses = warehouseMapper.selectBatchIds(warehouseIds).stream()
                .collect(Collectors.toMap(Warehouse::getId, w -> w));
        for (AuctionOrderVO vo : records) {
            Warehouse warehouse = vo.getWarehouseId() == null ? null : warehouses.get(vo.getWarehouseId());
            if (warehouse != null) {
                vo.setWarehouseName(warehouse.getWarehouseName());
                vo.setWarehouseAddress(warehouse.getWarehouseAddress());
            }
        }
    }

    /* ---------- 收货地址 ---------- */

    /** 收货地址：省 / 市 / 区三段 + 门牌号 → 完整地址（与销售订单同一口径；可空） */
    private String resolveReceiverAddress(AuctionOrderSaveRequest req) {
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

    /** 单号：AU + yyyyMMdd + 4 位序号（取号含已删除记录，号不复用） */
    private String generateNo() {
        String prefix = NO_PREFIX + LocalDate.now().format(NO_DATE);
        int next = auctionOrderMapper.maxNoSeq(prefix, prefix.length()) + 1;
        if (next > 9999) {
            throw new BusinessException(ResultCode.BUSINESS_ERROR, "当日拍卖单号已用尽，请手动填写拍卖单号");
        }
        return prefix + String.format("%04d", next);
    }

    /** 拍卖单号未删除记录内唯一（逻辑删除后允许重新使用同一个号） */
    private void checkNoUnique(String auctionNo, Long excludeId) {
        LambdaQueryWrapper<AuctionOrder> wrapper = Wrappers.<AuctionOrder>lambdaQuery()
                .eq(AuctionOrder::getAuctionNo, auctionNo);
        if (excludeId != null) {
            wrapper.ne(AuctionOrder::getId, excludeId);
        }
        if (auctionOrderMapper.selectCount(wrapper) > 0) {
            throw new BusinessException(ResultCode.DATA_ALREADY_EXISTS, "拍卖单号已存在：" + auctionNo);
        }
    }

    /** 备注追加一行；超过列长时截掉最早的内容，保住最近的操作留痕 */
    private void appendRemark(AuctionOrder order, String line) {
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

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
