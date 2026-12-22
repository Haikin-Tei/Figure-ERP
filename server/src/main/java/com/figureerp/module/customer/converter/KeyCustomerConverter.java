package com.figureerp.module.customer.converter;

import com.figureerp.module.customer.constant.CustomerStatus;
import com.figureerp.module.customer.dto.CustomerOrderStat;
import com.figureerp.module.customer.entity.KeyCustomer;
import com.figureerp.module.customer.vo.KeyCustomerOptionVO;
import com.figureerp.module.customer.vo.KeyCustomerVO;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Period;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * 大客户实体 → 出参。
 * <p>
 * 生日相关的「月日显示、年龄、还有几天」都在这里算，理由有两条：
 * <ol>
 *   <li>时区以服务器为准，前端各人电脑时间不一致，会出现同一客户有人显示「还有 1 天」、
 *       有人显示「今天」；</li>
 *   <li>{@code daysToBirthday} 要跨年才准（12 月看 1 月的生日），这段逻辑测试起来比写在模板里方便。</li>
 * </ol>
 */
public final class KeyCustomerConverter {

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MM-dd");

    /** 多久算「马上要过生日」：7 天内，留出备礼和寄快递的时间 */
    private static final int SOON_DAYS = 7;

    private KeyCustomerConverter() {
    }

    /**
     * 转出参（默认按列表口径：手机号脱敏，不返回明文）。
     *
     * @param c        实体
     * @param stat     成交汇总，可为 null（没买过）
     * @param canEdit  能否编辑
     * @param canStop  能否停止 / 恢复维护
     * @param today    基准日期，由调用方传入，便于测试与同一次请求内口径一致
     */
    public static KeyCustomerVO toVO(KeyCustomer c, CustomerOrderStat stat,
                                     boolean canEdit, boolean canStop, LocalDate today) {
        return toVO(c, stat, canEdit, canStop, today, false);
    }

    /**
     * 转出参。
     *
     * @param detailMode true = 详情口径（仅 CUS-05）：返回完整手机号、完整生日与具体年龄；
     *                   false = 列表口径（CUS-01）：手机号 / 完整生日 / 年龄都不下发，
     *                   只给打码手机号、月日、年代称呼等脱敏字段
     */
    public static KeyCustomerVO toVO(KeyCustomer c, CustomerOrderStat stat,
                                     boolean canEdit, boolean canStop, LocalDate today,
                                     boolean detailMode) {
        KeyCustomerVO vo = new KeyCustomerVO();
        vo.setId(c.getId());
        vo.setName(c.getName());
        vo.setPhone(detailMode ? c.getPhone() : null);
        vo.setPhoneMasked(maskPhone(c.getPhone()));
        vo.setBirthday(detailMode ? c.getBirthday() : null);
        vo.setProvince(c.getProvince());
        vo.setCity(c.getCity());
        vo.setDistrict(c.getDistrict());
        vo.setAddress(c.getAddress());
        vo.setRemark(c.getRemark());
        vo.setStatus(c.getStatus());
        vo.setStatusText(CustomerStatus.labelOf(c.getStatus()));
        vo.setCreateTime(c.getCreateTime());
        vo.setUpdateTime(c.getUpdateTime());
        vo.setCanEdit(canEdit);
        vo.setCanStop(canStop);

        vo.setBirthdayText(c.getBirthday() == null ? null : c.getBirthday().format(MONTH_DAY));
        vo.setGenerationText(generationOf(c.getBirthday(), today));
        vo.setAge(detailMode ? ageOf(c.getBirthday(), today) : null);
        Integer days = daysToBirthday(c.getBirthday(), today);
        vo.setDaysToBirthday(days);
        vo.setBirthdaySoon(days != null && days <= SOON_DAYS);

        vo.setFullAddress(buildFullAddress(c.getProvince(), c.getCity(), c.getDistrict(), c.getAddress()));

        if (stat == null) {
            vo.setOrderCount(0);
            vo.setOrderAmount(BigDecimal.ZERO);
        } else {
            vo.setOrderCount(stat.getOrderCount() == null ? 0 : stat.getOrderCount());
            vo.setOrderAmount(stat.getAmount() == null ? BigDecimal.ZERO : stat.getAmount());
            vo.setLastOrderTime(stat.getLastOrderTime());
            vo.setFirstOrderTime(stat.getFirstOrderTime());
        }
        return vo;
    }

    /** 下拉选项 */
    public static KeyCustomerOptionVO toOption(KeyCustomer c) {
        return new KeyCustomerOptionVO(c.getId(), c.getName(), c.getPhone());
    }

    /**
     * 手机号打码：保留前 3 位 + 后 4 位，中间固定 4 个星号（如 13800138001 → 138****8001）。
     * <p>
     * 录入时允许带空格 / 短横线 / +86 前缀，所以先抽出数字再拼：带国家码（13 位且以 86 开头）
     * 保留 {@code +86 } 前缀后按 11 位掩码；不足 7 位（很少见）只留首位；没有数字返回 {@code ****}。
     */
    static String maskPhone(String phone) {
        if (!StringUtils.hasText(phone)) {
            return null;
        }
        String raw = phone.trim();
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            return "****";
        }
        String prefix = "";
        if ((raw.startsWith("+86") || digits.startsWith("86")) && digits.length() == 13) {
            prefix = "+86 ";
            digits = digits.substring(2);
        }
        if (digits.length() < 7) {
            return prefix + digits.charAt(0) + "****";
        }
        return prefix + digits.substring(0, 3) + "****" + digits.substring(digits.length() - 4);
    }

    /**
     * 年代称呼：按出生年份每 5 年一档，如 1985~1989 → 85后、1990~1994 → 90后、
     * 1995~1999 → 95后、2000~2004 → 00后、2005~2009 → 05后。
     * <p>
     * 列表只露这个，不露年份和具体岁数；具体生日与年龄只在详情弹窗展示。
     * 未填生日或生日晚于今天（异常数据）返回 null。
     */
    static String generationOf(LocalDate birthday, LocalDate today) {
        if (birthday == null || (today != null && birthday.isAfter(today))) {
            return null;
        }
        int year = birthday.getYear();
        int decade = (year / 10) * 10;
        if (year % 10 >= 5) {
            decade += 5;
        }
        return String.format("%02d后", decade % 100);
    }

    /**
     * 年龄：按「过没过今年生日」算，直接减年份会差一岁。
     * 生日填成未来日期（手滑）时返回 null，不抛异常。
     */
    static Integer ageOf(LocalDate birthday, LocalDate today) {
        if (birthday == null || birthday.isAfter(today)) {
            return null;
        }
        return Period.between(birthday, today).getYears();
    }

    /**
     * 距下一次生日的天数，0 表示今天。
     * <p>
     * 跨年的关键：先看今年的生日过了没有，过了就算明年的，再算天数差。
     * 2 月 29 日出生、今年又不是闰年时，{@link MonthDay#atYear} 会抛异常，
     * 这里退化成 3 月 1 日 —— 总比整条记录报错强。
     */
    static Integer daysToBirthday(LocalDate birthday, LocalDate today) {
        if (birthday == null) {
            return null;
        }
        MonthDay md = MonthDay.from(birthday);
        for (int extraYear = 0; extraYear <= 1; extraYear++) {
            LocalDate next = nextBirthdayIn(today.getYear() + extraYear, md);
            if (next != null && !next.isBefore(today)) {
                return (int) ChronoUnit.DAYS.between(today, next);
            }
        }
        return null;
    }

    /** 指定年份的生日日期；2 月 29 日遇到平年退化为 3 月 1 日 */
    private static LocalDate nextBirthdayIn(int year, MonthDay md) {
        try {
            return md.atYear(year);
        } catch (DateTimeException e) {
            return LocalDate.of(year, 3, 1);
        }
    }

    /**
     * 完整地址：省市区直接相连（中文地址习惯写法），详细门牌前加一个空格。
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

    private static void appendIfPresent(StringBuilder sb, String value) {
        if (StringUtils.hasText(value)) {
            sb.append(value.trim());
        }
    }
}
