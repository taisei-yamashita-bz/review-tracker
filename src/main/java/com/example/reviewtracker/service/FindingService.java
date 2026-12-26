package com.example.reviewtracker.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.reviewtracker.domain.Assignee;
import com.example.reviewtracker.domain.FindingFilter;
import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.FindingSummary;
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
                .map(finding -> new FindingPage.Row(finding, isOverdue(finding, today)))
                .toList();
        return new FindingPage(rows, totalCount, page, totalPages);
    }

    /** 担当に選べる人。 */
    @Transactional(readOnly = true)
    public List<Assignee> findAssignees() {
        return userMapper.findByRoles(ASSIGNABLE_ROLES);
    }

    /** 期限の当日は、まだ期限切れにしない。 */
    private static boolean isOverdue(FindingSummary finding, LocalDate today) {
        return finding.status() != FindingStatus.DONE && finding.dueDate().isBefore(today);
    }
}
