package com.figureerp.module.customer;

import com.figureerp.module.customer.constant.CustomerStatus;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.mapper.KeyCustomerMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;

/**
 * 首次启动时写入一批大客户演示数据，并顺手把历史订单挂上客户档案。
 * <p>
 * {@code @Order(70)}：排在订单初始化（{@code @Order(62)}）之后，这样回填时库里已经有演示订单可挂。
 * 只在 key_customer 表为空时执行，页面上改过 / 停过维护的记录不会因重启还原。
 * <p>
 * <b>两个刻意的设计</b>：
 * <ol>
 *   <li>演示生日按「今天 + N 天」生成，所以不管哪天第一次启动，
 *       列表里总能看到「3 天后生日」这种标红提醒，不用等到恰好某月；</li>
 *   <li>回填订单时只写 customer_id，<b>不改订单上的 customer_name</b> ——
 *       那是下单时的昵称快照（如「小林」），客户档案里是真实姓名（如「沈亦舟」），
 *       两者不一致是正常的，改了等于篡改历史单据。</li>
 * </ol>
 * 手机号沿用 138/139/137… 段，与订单演示数据对齐；姓名为虚构，请勿当作真实客户。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(70)
@ConditionalOnProperty(name = "app.init-key-customer.enabled", havingValue = "true", matchIfMissing = true)
public class KeyCustomerDataInitializer implements ApplicationRunner {

    private final KeyCustomerMapper customerMapper;

    /** 演示数据载体 */
    private record Seed(String name, String phone, LocalDate birthday,
                        String province, String city, String district, String address,
                        String remark, int status) {
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        try {
            Long count = customerMapper.selectCount(null);
            if (count != null && count > 0) {
                log.info("大客户目录已有 {} 条记录，跳过初始化", count);
                return;
            }

            LocalDate today = LocalDate.now();
            // 两个相对生日：一个 3 天后（触发「临近」标红），一个刚好今天
            LocalDate inThreeDays = today.plusDays(3);
            MonthDay soon = MonthDay.of(inThreeDays.getMonthValue(), inThreeDays.getDayOfMonth());
            MonthDay todayMd = MonthDay.of(today.getMonthValue(), today.getDayOfMonth());

            List<Seed> seeds = List.of(
                    new Seed("沈亦舟", "13800138001", safeBirthday(soon, 1993),
                            "广东省", "深圳市", "南山区", "科苑南路 2666 号",
                            "收藏级买家，只收日版初版；早期下单昵称「小林」（演示数据）",
                            CustomerStatus.MAINTAINING),
                    new Seed("苏晚棠", "13900139002", safeBirthday(todayMd, 1997),
                            "上海市", "上海市", "徐汇区", "宛平南路 75 号",
                            "今天生日，直播间老客；忌烟味，礼品别送手办模型（演示数据）",
                            CustomerStatus.MAINTAINING),
                    new Seed("陆星野", "13700137003", LocalDate.of(1991, 11, 8),
                            "北京市", "北京市", "朝阳区", "望京西园 4 区 12 号楼",
                            "微信老客，偏好高达 MG 系列；可接受预售（演示数据）",
                            CustomerStatus.MAINTAINING),
                    new Seed("温以宁", "13600136004", LocalDate.of(1998, 3, 21),
                            "浙江省", "杭州市", "西湖区", "文三路 199 号",
                            "淘宝店常客，一次买多件；习惯周末收货（演示数据）",
                            CustomerStatus.MAINTAINING),
                    new Seed("江砚", "13500135005", LocalDate.of(1995, 6, 30),
                            "四川省", "成都市", "武侯区", "天府大道北段 1700 号",
                            "小红书引流来的客户，客单价高但频次低（演示数据）",
                            CustomerStatus.MAINTAINING),
                    new Seed("白露", "13400134006", null,
                            "江苏省", "南京市", "鼓楼区", null,
                            "展会现场加的微信，还没来及录生日和地址（演示数据）",
                            CustomerStatus.MAINTAINING),
                    // 一条停止维护的样本：让人看到「停掉之后档案还在、只是不再提醒」
                    new Seed("郑昱", "13300133007", LocalDate.of(1990, 1, 17),
                            "湖北省", "武汉市", "江汉区", "解放大道 688 号",
                            "去年起不再买手办，转为只买周边；已停止维护（演示数据）",
                            CustomerStatus.STOPPED)
            );

            int linked = 0;
            for (Seed s : seeds) {
                KeyCustomer c = new KeyCustomer();
                c.setName(s.name());
                c.setPhone(s.phone());
                c.setBirthday(s.birthday());
                c.setProvince(s.province());
                c.setCity(s.city());
                c.setDistrict(s.district());
                c.setAddress(s.address());
                c.setRemark(s.remark());
                c.setStatus(s.status());
                customerMapper.insert(c);

                // 历史订单回填：只挂还没关联的、手机号一致的订单
                if (s.phone() != null) {
                    linked += customerMapper.linkOrdersByPhone(c.getId(), s.phone());
                }
            }
            log.warn("已生成 {} 条大客户演示数据，并回填 {} 笔历史订单的客户关联", seeds.size(), linked);
        } catch (Exception e) {
            // 表没建时不影响应用启动，只提示怎么处理
            log.error("初始化大客户数据失败，请确认已执行 db/schema.sql 建表: {}", e.getMessage());
        }
    }

    /**
     * 把「月-日」套到一个出生年份上。
     * <p>
     * 2 月 29 日遇到平年会抛异常，这里退化为 3 月 1 日 —— 演示数据不值得为它中断启动。
     */
    private static LocalDate safeBirthday(MonthDay md, int year) {
        try {
            return md.atYear(year);
        } catch (Exception e) {
            return LocalDate.of(year, 3, 1);
        }
    }
}
