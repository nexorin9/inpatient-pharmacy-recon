package com.nexorin.pharmrecon.cli;

import com.nexorin.pharmrecon.report.DiffRow;
import com.nexorin.pharmrecon.report.DiffTableReader;
import com.nexorin.pharmrecon.submit.ConfirmationLoader;
import com.nexorin.pharmrecon.submit.PharmacyTicketClient;
import com.nexorin.pharmrecon.submit.SubmitStateMachine;
import com.nexorin.pharmrecon.util.Ids;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

/**
 * submit 子命令：写回前置闸门 + 幂等写回 + 回执状态机。
 * 无 confirmed.csv → 拒绝执行；模型未勾选条目不进写回体；产品最多推进到 CONFIRMED，
 * 真实写回由 PharmacyTicketClient 完成（端点未配置时显式提示，不伪造 WRITTEN_BACK）。
 */
@Command(name = "submit", description = "按人工勾选结果写回药事处理单")
public class SubmitCommand implements Callable<Integer> {

    @Option(names = "--date", required = true, description = "业务日期")
    String businessDate;

    @Option(names = "--confirmed", defaultValue = "confirmed.csv", description = "人工确认清单")
    String confirmed;

    @Option(names = "--home", defaultValue = ".", description = "项目根目录")
    String home;

    @Option(names = "--out-dir", defaultValue = "out", description = "导出目录")
    String outDir;

    @Option(names = "--confirmator", defaultValue = "SYSTEM", description = "确认人工号")
    String confirmator;

    @Override
    public Integer call() {
        Path homePath = Paths.get(home).toAbsolutePath().normalize();
        Path bundleDir = homePath.resolve(outDir).resolve(businessDate);
        Path diffTable = bundleDir.resolve("diff-table.csv");
        if (!Files.exists(diffTable)) {
            System.err.println("[fail] config_error：找不到导出包差异表 " + homePath.relativize(diffTable));
            return 2;
        }
        // 1. 加载确认清单（无文件直接拒绝）
        List<ConfirmationLoader.Confirmation> confirmations;
        try {
            Path confirmedPath = Paths.get(confirmed).isAbsolute()
                    ? Paths.get(confirmed) : homePath.resolve(confirmed);
            confirmations = ConfirmationLoader.load(confirmedPath);
        } catch (IllegalStateException e) {
            System.err.println("[fail] " + e.getMessage());
            return 2;
        }
        // 2. 闸门校验
        List<DiffRow> allRows;
        try {
            allRows = DiffTableReader.read(diffTable);
        } catch (Exception e) {
            System.err.println("[fail] decode_error：差异表读取失败：" + e.getMessage());
            return 2;
        }
        Set<String> knownIds = allRows.stream().map(r -> r.diffId).collect(Collectors.toSet());
        ConfirmationLoader.Gate gate = ConfirmationLoader.gate(confirmations, knownIds);
        if (!gate.ok()) {
            System.err.println("[fail] schema_mismatch：写回前置闸门未通过：");
            gate.rejectedReasons().forEach(r -> System.err.println("  - " + r));
            return 2;
        }
        Map<String, DiffRow> byId = allRows.stream().collect(Collectors.toMap(r -> r.diffId, r -> r));
        List<DiffRow> items = gate.acceptedIds().stream().map(byId::get).collect(Collectors.toList());
        System.out.println("[ok] 写回前置闸门通过：勾选 " + items.size() + " 条（差异表共 " + allRows.size() + " 条）");

        // 3. 产品状态边界：最多推进到 CONFIRMED；记录确认
        SubmitStateMachine sm = new SubmitStateMachine();
        try {
            sm.transition(SubmitStateMachine.State.PENDING_SUBMIT, SubmitStateMachine.State.SUBMITTING);
        } catch (IllegalStateException e) {
            System.err.println("[fail] " + e.getMessage());
            return 2;
        }
        String fp = Ids.sha256(businessDate + "|" + String.join(",", gate.acceptedIds()));
        String idem = Ids.idempotencyKey(businessDate, fp);

        // 4. 真实写回：端点未配置则显式提示停在 CONFIRMED，不伪造 WRITTEN_BACK
        String baseUrl = System.getenv("PHARMACY_TICKET_BASE_URL");
        String token = System.getenv("PHARMACY_TICKET_TOKEN");
        if (baseUrl == null || token == null || baseUrl.isBlank() || token.isBlank()) {
            System.out.println("[warn] config_error：未配置 PHARMACY_TICKET_BASE_URL / PHARMACY_TICKET_TOKEN，"
                    + "本次仅推进到 CONFIRMED，未产生 WRITTEN_BACK");
            System.out.println("  幂等键（下次实连用）：" + idem);
            System.out.println("  回执状态：PENDING_SUBMIT（等待端点配置后重投）");
            return 0;
        }
        try {
            PharmacyTicketClient client = new PharmacyTicketClient(baseUrl, token);
            PharmacyTicketClient.Receipt receipt = client.submit(businessDate, fp, confirmator, items, null);
            SubmitStateMachine.State finalState = sm.classifyFailure(
                    receipt.code().startsWith("HTTP_") ? Integer.parseInt(receipt.code().substring(5)) : 200,
                    "REPLAYABLE".equals(receipt.code()));
            if ("ACKED".equals(receipt.code())) {
                finalState = sm.partialOrAck(receipt.accepted(), receipt.rejected());
            }
            System.out.println("回执号：" + receipt.receiptNo() + "；accepted=" + receipt.accepted()
                    + "；rejected=" + receipt.rejected() + "；状态=" + finalState);
            if (finalState == SubmitStateMachine.State.REPLAYABLE) {
                System.out.println("[warn] 差异级停在 CONFIRMED，可按同幂等键重投，未误标 WRITTEN_BACK");
            }
            return finalState == SubmitStateMachine.State.REJECTED ? 1 : 0;
        } catch (Exception e) {
            System.err.println("[fail] " + e.getMessage());
            return 2;
        }
    }
}
