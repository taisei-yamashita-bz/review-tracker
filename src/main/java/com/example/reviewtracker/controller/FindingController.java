package com.example.reviewtracker.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.example.reviewtracker.service.LoginUser;

@Controller
public class FindingController {

    /** 仮の画面。一覧の中身はF-02で作る。 */
    @GetMapping("/findings")
    public String list(@AuthenticationPrincipal LoginUser loginUser, Model model) {
        model.addAttribute("userName", loginUser.getName());
        return "findings/list";
    }
}
