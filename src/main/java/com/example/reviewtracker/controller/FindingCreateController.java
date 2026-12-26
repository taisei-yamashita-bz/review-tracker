package com.example.reviewtracker.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import com.example.reviewtracker.domain.Severity;
import com.example.reviewtracker.service.FindingService;
import com.example.reviewtracker.service.InvalidFindingException;
import com.example.reviewtracker.service.LoginUser;

/** 指摘登録。権限と入力の判定は、FindingServiceが行う。 */
@Controller
public class FindingCreateController {

    private final FindingService findingService;

    public FindingCreateController(FindingService findingService) {
        this.findingService = findingService;
    }

    @GetMapping("/findings/new")
    public String open(@AuthenticationPrincipal LoginUser loginUser, Model model) {
        findingService.checkCanCreate(loginUser);
        model.addAttribute("form", new FindingForm());
        return inputView(loginUser, model);
    }

    /** 再読み込みで二重に登録されないよう、登録後は詳細画面へリダイレクトする。 */
    @PostMapping("/findings")
    public String create(@AuthenticationPrincipal LoginUser loginUser,
            @ModelAttribute("form") FindingForm form, BindingResult bindingResult, Model model) {
        try {
            // 日付や番号に変換できない値はnullになり、必須の項目がない入力としてサービスが必ず拒否する
            long id = findingService.create(loginUser, form.toNewFinding());
            return "redirect:/findings/" + id;
        } catch (InvalidFindingException e) {
            for (InvalidFindingException.InputError error : e.getErrors()) {
                // 変換できなかった項目には、messages.propertiesのメッセージがすでに付いている
                if (!bindingResult.hasFieldErrors(error.field())) {
                    bindingResult.rejectValue(error.field(), "invalid", error.message());
                }
            }
            return inputView(loginUser, model);
        }
    }

    private String inputView(LoginUser loginUser, Model model) {
        model.addAttribute("userName", loginUser.getName());
        model.addAttribute("documents", findingService.findDocuments());
        model.addAttribute("severities", Severity.values());
        model.addAttribute("assignees", findingService.findAssignees());
        return "findings/new";
    }
}
