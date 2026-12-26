package com.example.reviewtracker.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.reviewtracker.domain.Assignee;
import com.example.reviewtracker.domain.Document;
import com.example.reviewtracker.domain.FindingDetail;
import com.example.reviewtracker.domain.FindingFilter;
import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.NewFinding;
import com.example.reviewtracker.domain.Role;
import com.example.reviewtracker.mapper.DocumentMapper;
import com.example.reviewtracker.mapper.FindingMapper;
import com.example.reviewtracker.mapper.UserMapper;
import com.example.reviewtracker.service.InvalidFindingException.InputError;

/** 指摘に関する業務ルール。 */
@Service
public class FindingService {

    private static final int PAGE_SIZE = 20;
    private static final int LOCATION_MAX_LENGTH = 100;
    private static final int CONTENT_MAX_LENGTH = 2000;
    /** 対応内容と差し戻しの理由で共通 */
    private static final int COMMENT_MAX_LENGTH = 1000;

    /** 担当に選べる役割（docs/02） */
    private static final List<Role> ASSIGNABLE_ROLES = List.of(Role.DEVELOPER, Role.APPROVER);

    private final FindingMapper findingMapper;
    private final UserMapper userMapper;
    private final DocumentMapper documentMapper;
    private final Clock clock;

    public FindingService(FindingMapper findingMapper, UserMapper userMapper, DocumentMapper documentMapper,
            Clock clock) {
        this.findingMapper = findingMapper;
        this.userMapper = userMapper;
        this.documentMapper = documentMapper;
        this.clock = clock;
    }

    /** 条件に合う指摘を1ページ分取得する。最後より後ろのページを指定されたら、最後のページを返す。 */
    @Transactional(readOnly = true)
    public FindingPage findPage(FindingFilter filter, int requestedPage) {
        int totalCount = findingMapper.count(filter);
        int totalPages = Math.max(1, Math.ceilDiv(totalCount, PAGE_SIZE));
        int page = Math.min(requestedPage, totalPages);

        LocalDate today = LocalDate.now(clock);
        List<FindingPage.Row> rows = findingMapper.findPage(filter, PAGE_SIZE, (page - 1) * PAGE_SIZE).stream()
                .map(finding -> new FindingPage.Row(finding, isOverdue(finding.status(), finding.dueDate(), today)))
                .toList();
        return new FindingPage(rows, totalCount, page, totalPages);
    }

    /** 指摘1件と、その変更履歴、ログインした人が今できる操作。 */
    @Transactional(readOnly = true)
    public FindingDetailView findDetail(LoginUser loginUser, long id) {
        FindingDetail finding = getFinding(id);
        List<FindingDetailView.HistoryRow> histories = findingMapper.findHistories(id).stream()
                .map(history -> new FindingDetailView.HistoryRow(history, toJapanTime(history.operatedAt())))
                .toList();
        boolean overdue = isOverdue(finding.status(), finding.dueDate(), LocalDate.now(clock));
        List<FindingAction> availableActions = Arrays.stream(FindingAction.values())
                .filter(action -> action.isPermitted(loginUser, finding.assigneeId())
                        && action.isAvailableIn(finding.status()))
                .toList();
        return new FindingDetailView(finding, overdue, histories, availableActions);
    }

    private FindingDetail getFinding(long id) {
        return findingMapper.findDetail(id).orElseThrow(() -> new FindingNotFoundException(id));
    }

    /** 担当に選べる人。 */
    @Transactional(readOnly = true)
    public List<Assignee> findAssignees() {
        return userMapper.findByRoles(ASSIGNABLE_ROLES);
    }

    /** 指摘の対象に選べる設計書。 */
    @Transactional(readOnly = true)
    public List<Document> findDocuments() {
        return documentMapper.findAll();
    }

    /** 登録できるのは、役割が指摘者の人だけ（docs/02のT-01）。 */
    public boolean canCreate(LoginUser loginUser) {
        return loginUser.getRole() == Role.REVIEWER;
    }

    public void checkCanCreate(LoginUser loginUser) {
        if (!canCreate(loginUser)) {
            throw new AccessDeniedException("指摘を登録する権限がありません");
        }
    }

    /** 指摘を未対応で登録し、変更履歴の1行目を残す。登録した指摘の番号を返す。 */
    @Transactional
    public long create(LoginUser loginUser, NewFinding input) {
        checkCanCreate(loginUser);
        NewFinding finding = new NewFinding(input.documentId(), normalizeNewlines(input.location()),
                normalizeNewlines(input.content()), input.severity(), input.assigneeId(), input.dueDate());
        List<InputError> errors = validate(finding);
        if (!errors.isEmpty()) {
            throw new InvalidFindingException(errors);
        }

        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        findingMapper.insert(finding, FindingStatus.OPEN, loginUser.getId(), now);
        long id = findingMapper.lastInsertId();
        findingMapper.insertHistory(id, null, FindingStatus.OPEN, null, loginUser.getId(), now);
        return id;
    }

    /**
     * 状態を変え、変更履歴を1行残す。判定の順番はdocs/02のとおりで、入れ替えない。
     * versionは画面を開いたときの値。commentは、確認依頼なら対応内容、差し戻しなら理由。ほかの操作では使わない。
     */
    @Transactional
    public void changeStatus(LoginUser loginUser, long id, FindingAction action, int version, String comment) {
        FindingDetail finding = getFinding(id);
        if (!action.isPermitted(loginUser, finding.assigneeId())) {
            throw new AccessDeniedException("指摘の状態を変える権限がありません");
        }
        if (finding.version() != version) {
            throw new FindingConflictException();
        }
        if (!action.isAvailableIn(finding.status())) {
            throw new InvalidStatusException();
        }
        String savedComment = action.requiresComment() ? validComment(action, comment) : null;

        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        String resolution = action == FindingAction.REQUEST_REVIEW ? savedComment : null;
        // versionの確認からここまでの間に、先に別の更新が入ることもある
        if (findingMapper.updateStatus(id, version, action.getTo(), resolution, now) == 0) {
            throw new FindingConflictException();
        }
        findingMapper.insertHistory(id, finding.status(), action.getTo(), savedComment, loginUser.getId(), now);
    }

    private static String validComment(FindingAction action, String comment) {
        String normalized = normalizeNewlines(comment);
        List<InputError> errors = new ArrayList<>();
        validateText(errors, "comment", action.getCommentLabel(), normalized, COMMENT_MAX_LENGTH);
        if (!errors.isEmpty()) {
            throw new InvalidFindingException(errors);
        }
        return normalized;
    }

    /** 選択肢にない値も、選ばれていないときと同じ扱いにする（docs/03）。 */
    private List<InputError> validate(NewFinding finding) {
        List<InputError> errors = new ArrayList<>();
        if (findDocuments().stream().noneMatch(document -> document.id().equals(finding.documentId()))) {
            errors.add(new InputError("documentId", "設計書を選択肢から選んでください"));
        }
        validateText(errors, "location", "該当箇所", finding.location(), LOCATION_MAX_LENGTH);
        validateText(errors, "content", "内容", finding.content(), CONTENT_MAX_LENGTH);
        if (finding.severity() == null) {
            errors.add(new InputError("severity", "重要度を選択肢から選んでください"));
        }
        if (findAssignees().stream().noneMatch(assignee -> assignee.id().equals(finding.assigneeId()))) {
            errors.add(new InputError("assigneeId", "担当を選択肢から選んでください"));
        }
        if (finding.dueDate() == null) {
            errors.add(new InputError("dueDate", "期限を入力してください"));
        } else if (finding.dueDate().isBefore(LocalDate.now(clock))) {
            errors.add(new InputError("dueDate", "期限は今日以降の日付にしてください"));
        }
        return errors;
    }

    /** 文字数は、MySQLのVARCHARと同じ数え方（コードポイント単位）にする。絵文字も1文字と数える。 */
    private static void validateText(List<InputError> errors, String field, String label, String value,
            int maxLength) {
        if (value == null || value.isBlank()) {
            errors.add(new InputError(field, label + "を入力してください"));
        } else if (value.codePointCount(0, value.length()) > maxLength) {
            errors.add(new InputError(field, "%sは%,d文字以内で入力してください".formatted(label, maxLength)));
        }
    }

    /** ブラウザーは改行を2文字（CRLF）で送る。1文字として数えられるよう、LFにそろえる。 */
    private static String normalizeNewlines(String value) {
        return value == null ? null : value.replace("\r\n", "\n").replace('\r', '\n');
    }

    /** 期限の当日は、まだ期限切れにしない。 */
    private static boolean isOverdue(FindingStatus status, LocalDate dueDate, LocalDate today) {
        return status != FindingStatus.DONE && dueDate.isBefore(today);
    }

    /** 日時はUTCで保存されている（docs/04）。clockの時間帯（日本時間）に直す。 */
    private LocalDateTime toJapanTime(LocalDateTime utc) {
        return LocalDateTime.ofInstant(utc.toInstant(ZoneOffset.UTC), clock.getZone());
    }
}
