package com.example.reviewtracker.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.reviewtracker.domain.Assignee;
import com.example.reviewtracker.domain.FindingDetail;
import com.example.reviewtracker.domain.FindingFilter;
import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.Role;
import com.example.reviewtracker.mapper.FindingMapper;
import com.example.reviewtracker.mapper.UserMapper;

/** 指摘に関する業務ルール。 */
@Service
public class FindingService {

    private static final int PAGE_SIZE = 20;

    /** 担当に選べる役割（docs/02） */
    private static final List<Role> ASSIGNABLE_ROLES = List.of(Role.DEVELOPER, Role.APPROVER);

    private final FindingMapper findingMapper;
    private final UserMapper userMapper;
    private final Clock clock;

    public FindingService(FindingMapper findingMapper, UserMapper userMapper, Clock clock) {
        this.findingMapper = findingMapper;
        this.userMapper = userMapper;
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

    /** 指摘1件と、その変更履歴。 */
    @Transactional(readOnly = true)
    public FindingDetailView findDetail(long id) {
        FindingDetail finding = findingMapper.findDetail(id)
                .orElseThrow(() -> new FindingNotFoundException(id));
        List<FindingDetailView.HistoryRow> histories = findingMapper.findHistories(id).stream()
                .map(history -> new FindingDetailView.HistoryRow(history, toJapanTime(history.operatedAt())))
                .toList();
        boolean overdue = isOverdue(finding.status(), finding.dueDate(), LocalDate.now(clock));
        return new FindingDetailView(finding, overdue, histories);
    }

    /** 担当に選べる人。 */
    @Transactional(readOnly = true)
    public List<Assignee> findAssignees() {
        return userMapper.findByRoles(ASSIGNABLE_ROLES);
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
