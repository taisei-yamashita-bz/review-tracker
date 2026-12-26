package com.example.reviewtracker.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.example.reviewtracker.service.FindingNotFoundException;
import com.example.reviewtracker.service.FindingService;
import com.example.reviewtracker.service.LoginUser;

/**
 * 指摘詳細。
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
        model.addAttribute("userName", loginUser.getName());
        model.addAttribute("result", findingService.findDetail(id));
        return "findings/detail";
    }

    @ExceptionHandler({FindingNotFoundException.class, MethodArgumentTypeMismatchException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String notFound(@AuthenticationPrincipal LoginUser loginUser, Model model) {
        model.addAttribute("userName", loginUser.getName());
        return "findings/not-found";
    }
}
