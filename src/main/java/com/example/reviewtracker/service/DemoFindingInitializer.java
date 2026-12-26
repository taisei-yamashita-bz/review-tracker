package com.example.reviewtracker.service;

import static com.example.reviewtracker.domain.Severity.HIGH;
import static com.example.reviewtracker.domain.Severity.LOW;
import static com.example.reviewtracker.domain.Severity.MEDIUM;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.reviewtracker.domain.FindingFilter;
import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.Severity;
import com.example.reviewtracker.domain.User;
import com.example.reviewtracker.mapper.DemoDataMapper;
import com.example.reviewtracker.mapper.DemoDataMapper.NewFinding;
import com.example.reviewtracker.mapper.DemoDataMapper.NewHistory;
import com.example.reviewtracker.mapper.FindingMapper;
import com.example.reviewtracker.mapper.UserMapper;

/**
 * demoプロファイルで起動し、findingsが空のときだけ、架空の設計書、指摘、履歴を登録する（docs/04）。
 * 今の状態は書かず、操作の並びから決める。こうすると、状態と履歴が矛盾しない。
 */
@Service
@Profile("demo")
@Order(2) // 利用者の登録（DemoUserInitializer）の後に動かす
public class DemoFindingInitializer implements ApplicationRunner {

    private static final String REPORTER = "reviewer-a@example.com";
    private static final String DEV_A = "developer-a@example.com";
    private static final String DEV_B = "developer-b@example.com";
    private static final String APP_A = "approver-a@example.com";
    private static final String APP_B = "approver-b@example.com";

    private record Document(String name, String edition) {
    }

    private static final Document ROOM = new Document("会議室予約 画面設計書", "第1.0版");
    private static final Document EQUIPMENT = new Document("備品貸出 データベース設計書", "第1.2版");
    private static final Document LIBRARY = new Document("社内図書 通知機能設計書", "第0.9版");

    /** 状態の移り変わり（docs/02のT-01〜T-05） */
    private enum Action {
        REGISTER(null, FindingStatus.OPEN),
        START(FindingStatus.OPEN, FindingStatus.IN_PROGRESS),
        REQUEST_REVIEW(FindingStatus.IN_PROGRESS, FindingStatus.IN_REVIEW),
        REJECT(FindingStatus.IN_REVIEW, FindingStatus.IN_PROGRESS),
        APPROVE(FindingStatus.IN_REVIEW, FindingStatus.DONE);

        private final FindingStatus from;
        private final FindingStatus to;

        Action(FindingStatus from, FindingStatus to) {
            this.from = from;
            this.to = to;
        }
    }

    /** commentは、確認依頼なら対応内容、差し戻しなら理由。ほかはnull。 */
    private record Step(Action action, String comment) {
    }

    /** 操作は登録から1日おきに行ったことにする。そのため、登録からの日数は、登録後の操作の数以上にする。 */
    private record DemoFinding(Document document, String location, String content, Severity severity,
            String assignee, int dueInDays, int registeredDaysAgo, List<Step> steps) {
    }

    private static final List<DemoFinding> DEMO_FINDINGS = List.of(
            // 未対応 8件
            finding(ROOM, "2.1 予約一覧", "予約が0件のときの表示が書かれていません。", MEDIUM, DEV_A, -3, 14),
            finding(ROOM, "3.2 入力チェック", "終了時刻が開始時刻より前の場合の扱いを決めてください。", HIGH, DEV_A, 0, 7),
            finding(ROOM, "3.4 予約の取り消し", "取り消しできる期限が書かれていません。", MEDIUM, DEV_B, 2, 5),
            finding(EQUIPMENT, "2.3 貸出テーブル", "返却日が空の行の意味を説明してください。", LOW, DEV_B, 5, 4),
            finding(EQUIPMENT, "4.1 索引", "返却期限で検索するときの索引を検討してください。", MEDIUM, APP_A, 7, 3),
            finding(LIBRARY, "1.2 用語", "「返却予定日」と「返却期限」が混在しています。", LOW, DEV_A, 10, 2),
            finding(LIBRARY, "3.1 送信時刻", "休日に通知を送るかどうかを明記してください。", MEDIUM, DEV_B, 12, 1),
            finding(LIBRARY, "4.2 再送", "送信に失敗したときの再送回数が決まっていません。", HIGH, DEV_A, 14, 0),
            // 対応中 7件（うち2件は差し戻し後）
            finding(ROOM, "2.3 検索条件", "日付を指定しない検索の結果を決めてください。", HIGH, DEV_B, -5, 16,
                    start()),
            finding(ROOM, "4.1 権限", "他人の予約を変更できる人が書かれていません。", HIGH, DEV_A, -1, 10,
                    start()),
            finding(EQUIPMENT, "2.1 備品テーブル", "備品番号の重複を防ぐ制約がありません。", HIGH, DEV_A, 1, 8,
                    start()),
            finding(EQUIPMENT, "3.2 削除の方針", "廃棄した備品の貸出履歴を残すか決めてください。", MEDIUM, APP_B, 4, 6,
                    start()),
            finding(LIBRARY, "2.2 通知の宛先", "代理で借りた場合の宛先が不明です。", MEDIUM, DEV_B, 8, 3,
                    start()),
            finding(ROOM, "3.3 重複の確認", "同じ時間帯の予約を防ぐ方法を書いてください。", HIGH, DEV_A, 0, 12,
                    start(),
                    request("登録前に空き状況を確認する手順を追記しました。"),
                    reject("2人が同時に登録した場合の説明が足りません。")),
            finding(LIBRARY, "3.3 件名", "件名だけで用件が分かるようにしてください。", LOW, DEV_B, 6, 9,
                    start(),
                    request("件名に「お知らせ」を加えました。"),
                    reject("返却の案内だと分かる言葉を入れてください。")),
            // 確認待ち 4件（うち1件は再対応後）
            finding(ROOM, "5.1 エラー表示", "通信に失敗したときの文言がありません。", MEDIUM, DEV_B, -2, 11,
                    start(),
                    request("エラー表示の一覧に、通信失敗の文言を追記しました。")),
            finding(EQUIPMENT, "2.4 桁数", "備考の最大文字数を決めてください。", LOW, DEV_A, 3, 8,
                    start(),
                    request("最大500文字とし、項目の一覧に追記しました。")),
            finding(LIBRARY, "2.1 通知の条件", "返却済みの本を対象から外す条件が必要です。", HIGH, APP_A, 5, 7,
                    start(),
                    request("対象の条件に「未返却であること」を追記しました。")),
            finding(EQUIPMENT, "3.1 貸出中の判定", "貸出中かどうかの判定方法を統一してください。", HIGH, DEV_B, 9, 10,
                    start(),
                    request("返却日の有無で判定すると追記しました。"),
                    reject("2.3節の説明と合っていません。"),
                    request("2.3節も、返却日の有無で判定する説明に直しました。")),
            // 完了 6件（うち1件は再対応後。期限を過ぎたものも、期限切れにはならない）
            finding(ROOM, "1.1 目的", "対象とする会議室の範囲を書いてください。", LOW, DEV_A, -12, 25,
                    start(),
                    request("対象の会議室を表にまとめました。"),
                    approve()),
            finding(ROOM, "2.2 並び順", "予約一覧の並び順が決まっていません。", MEDIUM, DEV_B, -8, 20,
                    start(),
                    request("開始時刻の早い順と明記しました。"),
                    approve()),
            finding(EQUIPMENT, "1.3 命名規則", "列名の付け方が統一されていません。", LOW, APP_B, -4, 18,
                    start(),
                    request("列名を英小文字と下線の形式に統一しました。"),
                    approve()),
            finding(EQUIPMENT, "2.2 外部キー", "貸出と利用者の関連が図にありません。", MEDIUM, DEV_A, 0, 13,
                    start(),
                    request("図に関連を追加しました。"),
                    approve()),
            finding(LIBRARY, "1.1 対象範囲", "雑誌を対象に含めるか決めてください。", MEDIUM, DEV_B, 3, 12,
                    start(),
                    request("雑誌は対象外と明記しました。"),
                    approve()),
            finding(LIBRARY, "4.1 送信記録", "通知を送ったことを確認する方法がありません。", HIGH, DEV_A, -6, 22,
                    start(),
                    request("送信日時を記録すると追記しました。"),
                    reject("失敗した場合の記録についても書いてください。"),
                    request("送信の結果と失敗の理由も記録すると追記しました。"),
                    approve()));

    private final UserMapper userMapper;
    private final FindingMapper findingMapper;
    private final DemoDataMapper demoDataMapper;
    private final Clock clock;

    public DemoFindingInitializer(UserMapper userMapper, FindingMapper findingMapper,
            DemoDataMapper demoDataMapper, Clock clock) {
        this.userMapper = userMapper;
        this.findingMapper = findingMapper;
        this.demoDataMapper = demoDataMapper;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (findingMapper.count(new FindingFilter(null, null, null)) > 0) {
            return;
        }
        Map<String, Long> userIds = findUserIds();
        LocalDate today = LocalDate.now(clock);
        // 日時の列は、MySQLコンテナのCURRENT_TIMESTAMPに合わせてUTCで保存する
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)
                .truncatedTo(ChronoUnit.MICROS);
        Map<Document, Long> documentIds = new HashMap<>();
        for (Document document : List.of(ROOM, EQUIPMENT, LIBRARY)) {
            documentIds.put(document, findOrInsert(document));
        }
        for (DemoFinding finding : DEMO_FINDINGS) {
            insert(finding, documentIds.get(finding.document()), userIds, today, now);
        }
    }

    private Map<String, Long> findUserIds() {
        Map<String, Long> ids = new HashMap<>();
        List<String> missing = new ArrayList<>();
        for (DemoUserInitializer.DemoUser demoUser : DemoUserInitializer.DEMO_USERS) {
            // 役割が違うと、担当や承認の履歴がdocs/02と矛盾するため、いないものとして扱う
            Optional<User> user = userMapper.findByEmail(demoUser.email())
                    .filter(found -> found.role() == demoUser.role());
            if (user.isPresent()) {
                ids.put(demoUser.email(), user.get().id());
            } else {
                missing.add("%s（%s）".formatted(demoUser.email(), demoUser.role()));
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "架空の指摘を登録できません。次の利用者がいません：" + String.join("、", missing));
        }
        return ids;
    }

    private long findOrInsert(Document document) {
        return demoDataMapper.findDocumentId(document.name(), document.edition())
                .orElseGet(() -> {
                    demoDataMapper.insertDocument(document.name(), document.edition());
                    return demoDataMapper.lastInsertId();
                });
    }

    private void insert(DemoFinding finding, long documentId, Map<String, Long> userIds,
            LocalDate today, LocalDateTime now) {
        List<Step> steps = finding.steps();
        LocalDateTime registeredAt = now.minusDays(finding.registeredDaysAgo());
        String resolution = steps.stream()
                .filter(step -> step.action() == Action.REQUEST_REVIEW)
                .map(Step::comment)
                .reduce(null, (previous, latest) -> latest);

        demoDataMapper.insertFinding(new NewFinding(documentId, finding.location(), finding.content(),
                finding.severity(), steps.getLast().action().to, userIds.get(REPORTER),
                userIds.get(finding.assignee()), today.plusDays(finding.dueInDays()), resolution,
                steps.size() - 1, registeredAt, registeredAt.plusDays(steps.size() - 1)));
        long findingId = demoDataMapper.lastInsertId();

        for (int i = 0; i < steps.size(); i++) {
            Step step = steps.get(i);
            demoDataMapper.insertHistory(new NewHistory(findingId, step.action().from, step.action().to,
                    step.comment(), userIds.get(operatorOf(step.action(), finding.assignee())),
                    registeredAt.plusDays(i)));
        }
    }

    /** 操作できる人（docs/02）。差し戻しと承認は、担当ではない承認者が行う。 */
    private static String operatorOf(Action action, String assignee) {
        return switch (action) {
            case REGISTER -> REPORTER;
            case START, REQUEST_REVIEW -> assignee;
            case REJECT, APPROVE -> assignee.equals(APP_A) ? APP_B : APP_A;
        };
    }

    private static DemoFinding finding(Document document, String location, String content, Severity severity,
            String assignee, int dueInDays, int registeredDaysAgo, Step... laterSteps) {
        List<Step> steps = new ArrayList<>();
        steps.add(new Step(Action.REGISTER, null));
        steps.addAll(List.of(laterSteps));
        return new DemoFinding(document, location, content, severity, assignee, dueInDays, registeredDaysAgo,
                List.copyOf(steps));
    }

    private static Step start() {
        return new Step(Action.START, null);
    }

    private static Step request(String resolution) {
        return new Step(Action.REQUEST_REVIEW, resolution);
    }

    private static Step reject(String reason) {
        return new Step(Action.REJECT, reason);
    }

    private static Step approve() {
        return new Step(Action.APPROVE, null);
    }
}
