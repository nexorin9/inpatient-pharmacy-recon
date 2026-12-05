package com.nexorin.pharmrecon.rules;

import com.nexorin.pharmrecon.model.DrugMovement;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * 第一档口径规则：数量差（R1）与单位换算差（R3）。
 *
 * <p>规则依据（文件 + 文号 + 条款）与 spec.md §5 规则表逐条对齐；
 * 依据链校验器以 spec.md §5 为白名单，改这里必须同步改 spec.md。
 *
 * <ul>
 *   <li>R1 数量差：换算到最小计量单位后数值不等（容差 0）。换算比缺失 → 不可判定，不判差异。</li>
 *   <li>R3 单位换算差：单位集合不等但按包装比换算后金额相等 → 口径需确认。</li>
 * </ul>
 */
public final class QuantityRules {

    /** 规则号 */
    public static final String R1 = "R1";
    /** 规则号 */
    public static final String R3 = "R3";

    /** R1 依据：实体同一性（药名+剂型+规格+数量四项须同时对得上） */
    public static final String R1_BASIS =
            "domain/corpus/prescribing/rx_mgmt_measure（卫生部令第53号《处方管理办法》）第三十七条「四查十对」；"
                    + "domain/rules/处方审核规则体系.md〔2018〕14号 §2";

    /** R3 依据：改变计价单位多收费 */
    public static final String R3_BASIS =
            "domain/rules/医保违规负面清单.md §3.3「超标准收费：……改变计价单位多收费」"
                    + "（源自《医疗保障基金使用监督管理条例》国务院令第735号 第38条第3项）";

    /** 差异类型标签（与终端短标签的对应见 docs/DESIGN.md） */
    public static final String DIFF_TYPE_QUANTITY = "数量差";
    public static final String DIFF_TYPE_UNIT = "单位换算差";

    private QuantityRules() {
    }

    /** 差异类型名（按规则号） */
    public static String diffType(String ruleId) {
        return R3.equals(ruleId) ? DIFF_TYPE_UNIT : DIFF_TYPE_QUANTITY;
    }

    /**
     * 两行是否可比：两侧都有包装换算、且换算后的最小计量单位相同。
     * 不可比即判不了（包装比缺失不猜），由调用方转人工清单。
     */
    public static boolean comparable(DrugMovement ledger, DrugMovement vendor, UnitConversionTable units) {
        String code = vendor.drugCodeHis();
        UnitConversion ledgerConv = units.lookup(code, ledger.unitText());
        UnitConversion vendorConv = units.lookup(code, vendor.unitText());
        if (ledgerConv == null || vendorConv == null) {
            return false;
        }
        return Objects.equals(ledgerConv.base(), vendorConv.base());
    }

    /**
     * 比对台账行与结算单行。
     *
     * @return 命中规则；返回 null 表示「一致」或「不可判定」（不可判定由调用方转人工）
     */
    public static RuleHit compare(DrugMovement ledger, DrugMovement vendor, UnitConversionTable units) {
        String code = vendor.drugCodeHis();
        String ledgerUnit = ledger.unitText();
        String vendorUnit = vendor.unitText();
        BigDecimal ledgerQty = ledger.quantity();
        BigDecimal vendorQty = vendor.quantity();

        UnitConversion ledgerConv = units.lookup(code, ledgerUnit);
        UnitConversion vendorConv = units.lookup(code, vendorUnit);
        if (ledgerConv == null || vendorConv == null) {
            // 包装比缺失：不猜、不判差异，转人工
            return null;
        }
        if (!Objects.equals(ledgerConv.base(), vendorConv.base())) {
            // 基准单位不同，换算后也不可比 → 不可判定
            return null;
        }
        BigDecimal ledgerBase = ledgerQty.multiply(ledgerConv.ratio());
        BigDecimal vendorBase = vendorQty.multiply(vendorConv.ratio());
        boolean sameUnit = Objects.equals(norm(ledgerUnit), norm(vendorUnit));

        if (sameUnit) {
            if (ledgerBase.compareTo(vendorBase) == 0) {
                return null;
            }
            return new RuleHit(
                    R1,
                    R1_BASIS,
                    "台账 " + plain(ledgerQty) + " " + ledgerUnit + " ｜ 结算 " + plain(vendorQty) + " " + vendorUnit,
                    plain(ledgerBase) + " " + ledgerConv.base() + " ｜ " + plain(vendorBase) + " " + vendorConv.base(),
                    ledgerBase.compareTo(vendorBase) > 0 ? "台账多" : "结算多");
        }

        if (ledgerBase.compareTo(vendorBase) == 0) {
            // 单位口径不同但换算后一致 → 口径需确认
            return new RuleHit(
                    R3,
                    R3_BASIS,
                    "台账 " + plain(ledgerQty) + " " + ledgerUnit + " ｜ 结算 " + plain(vendorQty) + " " + vendorUnit,
                    "换算后均为 " + plain(ledgerBase) + " " + ledgerConv.base()
                            + "（" + units.describe(code, vendorUnit) + "）",
                    "口径待确认");
        }
        return new RuleHit(
                R1,
                R1_BASIS,
                "台账 " + plain(ledgerQty) + " " + ledgerUnit + " ｜ 结算 " + plain(vendorQty) + " " + vendorUnit,
                plain(ledgerBase) + " " + ledgerConv.base() + " ｜ " + plain(vendorBase) + " " + vendorConv.base(),
                ledgerBase.compareTo(vendorBase) > 0 ? "台账多" : "结算多");
    }

    private static String norm(String unit) {
        return unit == null ? "" : unit.trim();
    }

    private static String plain(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }
}
