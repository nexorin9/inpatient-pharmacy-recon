package com.nexorin.pharmrecon.rules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 规则表：规则号 → 依据（文件 + 文号 + 条款）→ 判定算子 → 可判定性，四列齐全。
 * 与 spec.md §5 的 R1–R9 逐条对齐；依据链校验器以本表为白名单。
 */
public final class RuleSet {

    /** 一条规则定义 */
    public record Rule(String ruleId, String name, String basisFile, String basisClause,
                       String operator, String decidability, boolean officialBasis) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule("R1", "药品实体同一性（数量差）",
                    "domain/corpus/prescribing/rx_mgmt_measure;domain/rules/处方审核规则体系.md",
                    "卫生部令第53号《处方管理办法》第三十七条「四查十对」；〔2018〕14号 §2",
                    "归一后四元组逐项相等，缺任一项即不判一致", "可判定（换算基准院内配置）", true),
            new Rule("R2", "药品编码结构校验",
                    "domain/dictionaries/医保编码规则_ICD与药品.md",
                    "医保发〔2019〕55号 附件第4部分：首位大写X + 药品类别码5位 + 总长23",
                    "正则 + 位数 + 字符集", "可判定", true),
            new Rule("R3", "改变计价单位多收费（单位换算差）",
                    "domain/rules/医保违规负面清单.md",
                    "§3.3「超标准收费：……改变计价单位多收费」（国务院令第735号 第38条第3项）",
                    "单位集合相等 + 按包装比换算后金额相等（容差0）", "可判定（换算比院内配置）", true),
            new Rule("R4", "串换药品",
                    "domain/rules/医保违规负面清单.md",
                    "§1 第38条第4项「串换药品、医用耗材、诊疗项目和服务设施」",
                    "流水内药品编码集合 vs 字典集合做差", "可判定（前提：院内字典可用）", true),
            new Rule("R5", "超量开药 / 重复开药",
                    "domain/rules/医保违规负面清单.md",
                    "§1 第38条第2项「……超量开药、重复开药……」",
                    "发药量 vs 医嘱量比值超阈值即标记，不自动定性违规", "部分可判定（定性属药师）", true),
            new Rule("R6", "追溯登记义务（仅麻精与第一类精神药品）",
                    "domain/corpus/prescribing/narcotic_reg_442",
                    "国务院令第442号（2024修订）第四十一条处方专册登记 + 第四十八条专用账册",
                    "按药品类别分级：有码必对、无码按类别判是否应报", "部分可判定（类别清单需药事确认）", true),
            new Rule("R7", "退药时点差（发药与退药跨账期）",
                    "", "无官方条款直接支撑",
                    "同流水号下退药日期≠发药日期且跨结算账期 → 时点差（待确认）", "不可判定 → 判不了清单", false),
            new Rule("R8", "批次差（批号/有效期不一致）",
                    "", "无官方条款直接支撑（442号令仅要求专册登记与追溯，不含批号一致性判定口径）",
                    "批号字符串不一致即标记批次差", "不可判定 → 待确认清单", false),
            new Rule("R9", "拆零发药一条流水对多码/多行",
                    "domain/corpus/prescribing/narcotic_reg_442;domain/corpus/prescribing/rx_mgmt_measure",
                    "442号令第四十一条 + 处方管理办法第三十七条（查药品，对药名、剂型、规格、数量）",
                    "药品码 + 批号 + 时间窗三重收敛，不唯一即拒绝归并", "部分可判定（归属需人工确认）", true)
    );

    private RuleSet() {
    }

    public static List<Rule> all() {
        return RULES;
    }

    public static Rule byId(String ruleId) {
        for (Rule r : RULES) {
            if (r.ruleId().equals(ruleId)) {
                return r;
            }
        }
        return null;
    }

    public static boolean isKnown(String ruleId) {
        return byId(ruleId) != null;
    }

    /** 无官方条款支撑、必须进「判不了」清单的规则号 */
    public static List<String> undecidableRules() {
        List<String> out = new ArrayList<>();
        for (Rule r : RULES) {
            if (!r.officialBasis()) {
                out.add(r.ruleId());
            }
        }
        return out;
    }

    /** 四列视图：规则号 / 依据文号+条款 / 判定算子 / 可判定性（落 reports 用） */
    public static Map<String, String> fourColumns(Rule r) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("规则号", r.ruleId());
        m.put("依据", r.basisClause());
        m.put("判定算子", r.operator());
        m.put("可判定性", r.decidability());
        return m;
    }
}
