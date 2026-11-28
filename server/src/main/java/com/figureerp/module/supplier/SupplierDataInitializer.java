package com.figureerp.module.supplier;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.figureerp.module.supplier.constant.SupplyPlatform;
import com.figureerp.module.supplier.constant.SupplierType;
import com.figureerp.module.supplier.entity.Supplier;
import com.figureerp.module.supplier.mapper.SupplierMapper;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 首次启动时写入一批供应商演示数据，覆盖四种进货渠道，方便直接看到脱敏效果。
 * <p>
 * {@code @Order(60)}：排在最后一个，确保 admin 账号已经建好，能把责任人挂到真实用户上。
 * 只在 supplier 表为空时执行；已有数据不会覆盖，页面上改过 / 删过的记录也不会因重启还原。
 * <p>
 * 联系人与电话均为演示用的假数据（1380000000x 段），请勿当作真实联系方式。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(60)
@ConditionalOnProperty(name = "app.init-supplier.enabled", havingValue = "true", matchIfMissing = true)
public class SupplierDataInitializer implements ApplicationRunner {

    private final SupplierMapper supplierMapper;
    private final SysUserMapper sysUserMapper;

    /** 演示数据载体，字段顺序与建表一致 */
    private record Seed(String name, String type, String platform, String shopName, String purchasePlace,
                        String contactName, String contactPhone, String province, String city, String district,
                        String address, String taxNo, String remark) {
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        try {
            Long count = supplierMapper.selectCount(null);
            if (count != null && count > 0) {
                log.info("供应商目录已有 {} 条记录，跳过初始化", count);
                return;
            }

            // 责任人统一挂到第一个管理级账号上，找不到就把责任人留空（管理级仍能看到明文）
            SysUser admin = sysUserMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                    .eq(SysUser::getUsername, "admin")
                    .last("LIMIT 1"));
            Long buyerId = admin == null ? null : admin.getId();
            String buyerName = admin == null ? null : admin.getRealName();

            List<Seed> seeds = List.of(
                    // ---- 企业合作：对公批发，有合同与发票 ----
                    new Seed("上海盛达贸易有限公司", SupplierType.COMPANY, null, null, null,
                            "张伟", "021-62881234", "上海市", "上海市", "徐汇区",
                            "漕溪北路 88 号 12 楼", "91310000MA1FLXXX1A",
                            "长期合作，账期 30 天，主供日版景品（演示数据）"),
                    new Seed("广州潮玩批发中心", SupplierType.COMPANY, null, null, null,
                            "李强", "020-87654321", "广东省", "广州市", "天河区",
                            "天河路 208 号批发市场 B 区 21 档", null,
                            "走量渠道，适合补常规款（演示数据）"),

                    // ---- 个人商户：个体户 / 同行转让 ----
                    new Seed("杭州老王模玩", SupplierType.INDIVIDUAL, null, null, null,
                            "王建国", "13800000002", "浙江省", "杭州市", "西湖区",
                            "文三路 199 号", null,
                            "同行转让，多为拆盒未拆袋（演示数据）"),

                    // ---- 电商平台：需要记平台与店铺 ----
                    new Seed("星辰模玩店", SupplierType.PLATFORM, SupplyPlatform.PDD, "星辰模玩店", null,
                            "客服", "13800000003", "广东省", "深圳市", "龙岗区",
                            null, null,
                            "拼多多百亿补贴常驻，价格低但发货慢（演示数据）"),
                    new Seed("二次元小铺", SupplierType.PLATFORM, SupplyPlatform.TB, "二次元小铺", null,
                            "店主", "13800000004", "江苏省", "南京市", "鼓楼区",
                            null, null,
                            "淘宝老店，可开发票（演示数据）"),
                    new Seed("潮玩直播间", SupplierType.PLATFORM, SupplyPlatform.DY, "潮玩直播间", null,
                            "主播助理", "13800000005", "广东省", "东莞市", null,
                            null, null,
                            "抖音直播捡漏，货品不稳定（演示数据）"),

                    // ---- 线下门店：需要记在哪里买的 ----
                    new Seed("南京东路模玩城", SupplierType.STORE, null, null, "南京东路步行街 3 楼模玩区",
                            null, null, "上海市", "上海市", "黄浦区",
                            "南京东路 300 号", null,
                            "逛街顺手买的，可现场验货（演示数据）"),
                    new Seed("漫展现场摊位", SupplierType.STORE, null, null, "上海国际会展中心 · 漫展 A 馆",
                            null, null, "上海市", "上海市", "青浦区",
                            "崧泽大道 333 号", null,
                            "展会限定，一年一次（演示数据）")
            );

            for (Seed s : seeds) {
                Supplier e = new Supplier();
                e.setName(s.name());
                e.setType(s.type());
                e.setPlatform(s.platform());
                e.setShopName(s.shopName());
                e.setPurchasePlace(s.purchasePlace());
                e.setBuyerId(buyerId);
                e.setBuyerName(buyerName);
                e.setContactName(s.contactName());
                e.setContactPhone(s.contactPhone());
                e.setProvince(s.province());
                e.setCity(s.city());
                e.setDistrict(s.district());
                e.setAddress(s.address());
                e.setTaxNo(s.taxNo());
                e.setRemark(s.remark());
                e.setStatus(1);
                supplierMapper.insert(e);
            }
            log.warn("已生成 {} 条供应商演示数据", seeds.size());
        } catch (Exception e) {
            // 表没建时不影响应用启动，只提示怎么处理
            log.error("初始化供应商数据失败，请确认已执行 db/schema.sql 建表: {}", e.getMessage());
        }
    }
}
