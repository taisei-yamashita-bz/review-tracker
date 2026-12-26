package com.example.reviewtracker.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import com.example.reviewtracker.service.FindingAction;
import com.example.reviewtracker.service.FindingConflictException;
import com.example.reviewtracker.service.FindingDetailView;
import com.example.reviewtracker.service.FindingNotFoundException;
import com.example.reviewtracker.service.FindingService;
import com.example.reviewtracker.service.InvalidFindingException;
import com.example.reviewtracker.service.InvalidStatusException;
import com.example.reviewtracker.service.LoginUser;

import jakarta.servlet.http.HttpServletResponse;

/**
 * 指摘詳細と、そこから行う状態の変更。権限、状態、入力の判定は、FindingServiceが行う。
 * 数字でない番号は、ここでは404、一覧の条件では400にする（docs/03）。扱いが違うため、一覧とクラスを分ける。
 */
@Controller
public class FindingDetailController {

    private final FindingService findingService;

    public FindingDetailController(FindingService findingService) {
        this.findingService = findingService;
    }

    @GetMapping("/findings/{id}")
    public String detail(@AuthenticationPrincipal LoginUser loginUser, @PathVariable long id, Model model) {
        return detailView(loginUser, id, model);
    }

    @PostMapping("/findings/{id}/start")
    public String start(@AuthenticationPrincipal LoginUser loginUser, @PathVariable long id,
            StatusChangeForm form, Model model, HttpServletResponse response) {
        return changeStatus(loginUser, id, FindingAction.START, form, model, response);
    }

    @PostMapping("/findings/{id}/request-review")
    public String requestReview(@AuthenticationPrincipal LoginUser loginUser, @PathVariable long id,
            StatusChangeForm form, Model model, HttpServletResponse response) {
        return changeStatus(loginUser, id, FindingAction.REQUEST_REVIEW, form, model, response);
    }

    @PostMapping("/findings/{id}/reject")
    public String reject(@AuthenticationPrincipal LoginUser loginUser, @PathVariable long id,
            StatusChangeForm form, Model model, HttpServletResponse response) {
        return changeStatus(loginUser, id, FindingAction.REJECT, form, model, response);
    }

    @PostMapping("/findings/{id}/approve")
    public String approve(@AuthenticationPrincipal LoginUser loginUser, @PathVariable long id,
            StatusChangeForm form, Model model, HttpServletResponse response) {
        return changeStatus(loginUser, id, FindingAction.APPROVE, form, model, response);
    }

    /** 数字でないversionは、ここに届く前にSpringが400にする。 */
    private String changeStatus(LoginUser loginUser, long id, FindingAction action, StatusChangeForm form,
            Model model, HttpServletResponse response) {
        if (form.version() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        try {
            findingService.changeStatus(loginUser, id, action, form.version(), form.comment());
            return "redirect:/findings/" + id;
        } catch (FindingConflictException | InvalidStatusException e) {
            response.setStatus(HttpStatus.CONFLICT.value());
            model.addAttribute("conflictMessage", e.getMessage());
        } catch (InvalidFindingException e) {
            model.addAttribute("commentError", e.getErrors().getFirst().message());
        }
        if (action.requiresComment()) {
            model.addAttribute("failedAction", action);
            model.addAttribute("comment", form.comment());
        }
        return detailView(loginUser, id, model);
    }

    /** 毎回取得し直すため、更新に失敗した後も最新の内容とversionが出る。 */
    private String detailView(LoginUser loginUser, long id, Model model) {
        FindingDetailView result = findingService.findDetail(loginUser, id);
        model.addAttribute("userName", loginUser.getName());
        model.addAttribute("result", result);
        return "findings/detail";
    }

    @ExceptionHandler({FindingNotFoundException.class, MethodArgumentTypeMismatchException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String notFound(@AuthenticationPrincipal LoginUser loginUser, Model model) {
        model.addAttribute("userName", loginUser.getName());
        return "findings/not-found";
    }
}
