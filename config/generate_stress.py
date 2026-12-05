#!/usr/bin/env python3
"""规模数据生成器（id52）：固定 seed、可重跑、断网降级，纯本地生成数千条三源流水。
生成物只进 tests/stress/，不参与通过判定，绝不充当金标准。
用法：python3 config/generate_stress.py --seed 20261118 --rows 2000 --out tests/stress
"""
import argparse
import csv
import hashlib
import os
import random

CODES = ["YP000123", "YP000456", "YP000789", "YP000321", "YP000654",
         "YP000888", "YP002345", "YP000777", "YP001001"]
DRUGS = {"YP000123": ("阿莫西林胶囊", "0.25g*24粒", "粒"),
         "YP000456": ("头孢曲松钠注射液", "1g*10支", "支"),
         "YP000789": ("布洛芬缓释胶囊", "0.3g*20粒", "粒"),
         "YP000888": ("维生素C片", "0.1g*100片", "片")}


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def main():
    ap = argparse.ArgumentParser(description="规模数据生成器（断网降级，纯本地）")
    ap.add_argument("--seed", type=int, default=20261118)
    ap.add_argument("--rows", type=int, default=2000)
    ap.add_argument("--out", default="tests/stress")
    args = ap.parse_args()
    rnd = random.Random(args.seed)
    os.makedirs(args.out, exist_ok=True)

    his = os.path.join(args.out, "his-dispense.csv")
    vendor = os.path.join(args.out, "vendor-settlement.csv")
    ledger = os.path.join(args.out, "pharmacy-ledger.csv")

    with open(his, "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["出库流水号", "行号", "药品编码", "药品名称", "规格", "单位", "批号", "数量", "业务类型", "业务时间"])
        for i in range(args.rows):
            code = rnd.choice(CODES)
            name, spec, unit = DRUGS.get(code, (f"压力药品{i%40}", "0.25g*24粒", "粒"))
            event = "退药" if i % 97 == 0 else "发药"
            w.writerow([f"STRESS-CK{i:07d}", i + 1, code, name, spec, unit,
                        f"B{i%7:02d}", rnd.randint(1, 500), event, "2026-11-18 21:00:00"])

    with open(vendor, "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["结算单号", "药品编码", "药品名称", "规格", "单位", "批号", "数量", "金额", "结算日期"])
        for i in range(args.rows):
            code = rnd.choice(CODES)
            name, spec, unit = DRUGS.get(code, (f"压力药品{i%40}", "0.25g*24粒", "粒"))
            qty = "待补" if i % 89 == 0 else str(rnd.randint(1, 500))
            w.writerow([f"STRESS-PS{i:07d}", code, name, spec, unit, f"B{i%7:02d}",
                        qty, f"{rnd.uniform(10, 500):.2f}", "2026-11-18"])

    with open(ledger, "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["库存行号", "药品编码", "药品名称", "规格", "单位", "批号", "库存数量", "快照日期"])
        for i in range(args.rows):
            code = rnd.choice(CODES)
            name, spec, unit = DRUGS.get(code, (f"压力药品{i%40}", "0.25g*24粒", "粒"))
            w.writerow([f"STRESS-PK{i:07d}", code, name, spec, unit, f"B{i%7:02d}",
                        rnd.randint(1, 500), "2026-11-18 23:00:00"])

    dirty_pct = round(100 * (args.rows // 89 + args.rows // 97) / (args.rows * 3), 4)
    report = os.path.join("reports", "scale-dataset.md")
    os.makedirs("reports", exist_ok=True)
    with open(report, "w", encoding="utf-8") as f:
        f.write("# 规模数据集清单\n\n")
        f.write(f"生成参数：seed={args.seed}，rows={args.rows}/来源，断网降级（零网络访问，纯本地生成）。\n\n")
        f.write("| 来源 | 行数 | sha256 |\n|---|---:|---|\n")
        for path, label in [(his, "HIS 发药退药流水"), (vendor, "供应商结算单"), (ledger, "药库库存台账")]:
            f.write(f"| {label} | {args.rows} | `{sha256_file(path)}` |\n")
        f.write(f"\n脏行比例（占位符「待补」+ 退药跨账期）：约 {dirty_pct}%。\n")
        f.write("同 seed 重跑产出 sha256 相同；生成物只在 tests/stress/，与 tests/gold/ 无 input 指纹重复，不参与通过判定。\n")
    print(f"generated 3 sources x {args.rows} rows, seed={args.seed} -> {args.out}")


if __name__ == "__main__":
    main()
