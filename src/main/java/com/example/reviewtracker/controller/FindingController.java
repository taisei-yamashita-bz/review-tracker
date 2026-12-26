package com.example.reviewtracker.controller;

import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import com.example.reviewtracker.domain.FindingFilter;
import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.Severity;
import com.example.reviewtracker.service.FindingPage;
import com.example.reviewtracker.service.FindingService;
import com.example.reviewtracker.service.LoginUser;

@Controller
public class FindingController {

    private final FindingService findingService;

    public FindingController(FindingService findingService) {
        this.findingService = findingService;
    }

    /** 指摘一覧。空の条件は「指定なし」、決められていない値はSpringが400にする。 */
    @GetMapping("/findings")
    public String list(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(required = false) FindingStatus status,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) Severity severity,
            @RequestParam(defaultValue = "1") int page,
            Model model) {
        if (page < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        FindingFilter filter = new FindingFilter(status, assigneeId, severity);
        FindingPage result = findingService.findPage(filter, page);

        model.addAttribute("userName", loginUser.getName());
        model.addAttribute("canCreate", findingService.canCreate(loginUser));
        model.addAttribute("filter", filter);
        model.addAttribute("result", result);
        model.addAttribute("statuses", FindingStatus.values());
        model.addAttribute("assignees", findingService.findAssignees());
        model.addAttribute("severities", Severity.values());
        model.addAttribute("previousUrl", pageUrl(filter, result.page() - 1));
        model.addAttribute("nextUrl", pageUrl(filter, result.page() + 1));
        return "findings/list";
    }

    /** ページを移っても絞り込みが消えないよう、指定中の条件をURLに付ける。 */
    private static String pageUrl(FindingFilter filter, int page) {
        return UriComponentsBuilder.fromPath("/findings")
                .queryParamIfPresent("status", Optional.ofNullable(filter.status()))
                .queryParamIfPresent("assigneeId", Optional.ofNullable(filter.assigneeId()))
                .queryParamIfPresent("severity", Optional.ofNullable(filter.severity()))
                .queryParam("page", page)
                .toUriString();
    }
}
