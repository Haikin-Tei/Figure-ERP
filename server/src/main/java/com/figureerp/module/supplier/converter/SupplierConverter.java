package com.figureerp.module.supplier.converter;

import com.figureerp.module.supplier.constant.SupplyPlatform;
import com.figureerp.module.supplier.constant.SupplierType;
import com.figureerp.module.supplier.entity.Supplier;
import com.figureerp.module.supplier.vo.SupplierOptionVO;
import com.figureerp.module.supplier.vo.SupplierVO;
import org.springframework.util.StringUtils;

/**
 * 供应商实体 → 出参，<b>敏感字段的脱敏在这里统一做</b>。
 * <p>
 * 为什么必须放后端：前端打码只是视觉遮罩，接口响应里仍是明文，
 * 打开开发者工具看一眼响应就能拿到完整电话和地址，等于没做。
 * 因此实体只在这里转成 VO，其它地方不再直接返回实体。
 * <p>
 * 脱敏规则（标准力度）：
 * <ul>
 *   <li>名称：留前 2 字，其余用 * 填充；名称不超过 3 字时只留 1 字；</li>
 *   <li>联系人：保姓，其余每个字一个 *；</li>
 *   <li>电话：保前 3 位与后 4 位，中间固定 4 个 *；</li>
 *   <li>地址：省 / 市 / 区县保留，详细门牌显示 ****；</li>
 *   <li>纳税人识别号：整段显示 ****。</li>
 * </ul>
 * 店铺名与购买地点属于业务信息（不含个人信息），保留原文。
 */
public final class SupplierConverter {

    /** 打码占位符 */
    private static final String MASK = "****";

    private SupplierConverter() {
    }

    /**
     * 转出参。
     *
     * @param s         实体
     * @param fullAccess 当前用户能否看明文（主管级及以上，或该记录责任人本人）
     */
    public static SupplierVO toVO(Supplier s, boolean fullAccess) {
        SupplierVO vo = new SupplierVO();
        vo.setId(s.getId());
        vo.setType(s.getType());
        vo.setTypeText(SupplierType.labelOf(s.getType()));
        vo.setPlatform(s.getPlatform());
        vo.setPlatformText(StringUtils.hasText(s.getPlatform()) ? SupplyPlatform.labelOf(s.getPlatform()) : null);
        vo.setShopName(s.getShopName());
        vo.setPurchasePlace(s.getPurchasePlace());
        vo.setBuyerId(s.getBuyerId());
        vo.setBuyerName(s.getBuyerName());
        vo.setProvince(s.getProvince());
        vo.setCity(s.getCity());
        vo.setDistrict(s.getDistrict());
        vo.setRemark(s.getRemark());
        vo.setStatus(s.getStatus());
        vo.setStatusText(statusText(s.getStatus()));
        vo.setCreateTime(s.getCreateTime());
        vo.setUpdateTime(s.getUpdateTime());

        if (fullAccess) {
            vo.setName(s.getName());
            vo.setContactName(s.getContactName());
            vo.setContactPhone(s.getContactPhone());
            vo.setAddress(s.getAddress());
            vo.setTaxNo(s.getTaxNo());
            vo.setMasked(false);
        } else {
            vo.setName(maskName(s.getName()));
            vo.setContactName(maskContact(s.getContactName()));
            vo.setContactPhone(maskPhone(s.getContactPhone()));
            vo.setAddress(StringUtils.hasText(s.getAddress()) ? MASK : null);
            vo.setTaxNo(StringUtils.hasText(s.getTaxNo()) ? MASK : null);
            vo.setMasked(true);
        }

        vo.setFullAddress(buildFullAddress(s.getProvince(), s.getCity(), s.getDistrict(), vo.getAddress()));
        vo.setChannelText(buildChannelText(s));
        // 明文可见即代表有操作权：两者口径必须一致，否则会出现「看不到明文却能改」
        vo.setCanEdit(fullAccess);
        vo.setCanDelete(fullAccess);
        return vo;
    }

    /** 下拉选项，同样按权限脱敏 */
    public static SupplierOptionVO toOption(Supplier s, boolean fullAccess) {
        return new SupplierOptionVO(
                s.getId(),
                fullAccess ? s.getName() : maskName(s.getName()),
                s.getType(),
                SupplierType.labelOf(s.getType()),
                !fullAccess
        );
    }

    public static String statusText(Integer status) {
        return Integer.valueOf(1).equals(status) ? "启用" : "停用";
    }

    /* ================= 脱敏实现 ================= */

    /** 名称：留前 2 字；短名称（≤3 字）只留 1 字，否则打码等于没打 */
    static String maskName(String name) {
        if (!StringUtils.hasText(name)) {
            return name;
        }
        String v = name.trim();
        int keep = v.length() <= 3 ? 1 : 2;
        return v.substring(0, keep) + "*".repeat(Math.max(3, v.length() - keep));
    }

    /** 联系人：保姓，后面每个字一个星 */
    static String maskContact(String contact) {
        if (!StringUtils.hasText(contact)) {
            return contact;
        }
        String v = contact.trim();
        if (v.length() == 1) {
            return v + "*";
        }
        return v.charAt(0) + "*".repeat(v.length() - 1);
    }

    /** 电话：保前 3 后 4，中间固定 4 个星；太短的一律全遮 */
    static String maskPhone(String phone) {
        if (!StringUtils.hasText(phone)) {
            return phone;
        }
        String v = phone.trim();
        if (v.length() <= 7) {
            return MASK;
        }
        return v.substring(0, 3) + MASK + v.substring(v.length() - 4);
    }

    /**
     * 完整地址：省市区直接相连（中文地址习惯写法），详细门牌前加一个空格。
     * 脱敏时 address 已经是 ****，因此结果就是「广东省深圳市南山区 ****」。
     * <p>
     * 直辖市（北京 / 上海 / 天津 / 重庆）的省与市同名，直接拼会出现「上海市上海市青浦区」，
     * 这里去重只保留一个。
     */
    static String buildFullAddress(String province, String city, String district, String address) {
        StringBuilder sb = new StringBuilder();
        String p = province == null ? null : province.trim();
        String c = city == null ? null : city.trim();
        appendIfPresent(sb, p);
        if (!StringUtils.hasText(p) || !p.equals(c)) {
            appendIfPresent(sb, c);
        }
        appendIfPresent(sb, district);
        if (StringUtils.hasText(address)) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(address.trim());
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /**
     * 渠道摘要，列表里一行说清「货是从哪来的」：
     * 平台 → 「拼多多 · XX模玩店」；门店 → 购买地点；企业 / 个人 → 为空（地址列已有信息）。
     */
    static String buildChannelText(Supplier s) {
        String type = s.getType();
        if (SupplierType.PLATFORM.equals(type)) {
            String platformText = StringUtils.hasText(s.getPlatform()) ? SupplyPlatform.labelOf(s.getPlatform()) : "电商平台";
            String shop = s.getShopName();
            // 店铺名和名称相同时不重复展示
            if (StringUtils.hasText(shop) && !shop.trim().equals(s.getName())) {
                return platformText + " · " + shop.trim();
            }
            return platformText;
        }
        if (SupplierType.STORE.equals(type)) {
            return StringUtils.hasText(s.getPurchasePlace()) ? s.getPurchasePlace().trim() : null;
        }
        return null;
    }

    private static void appendIfPresent(StringBuilder sb, String value) {
        if (StringUtils.hasText(value)) {
            sb.append(value.trim());
        }
    }
}
