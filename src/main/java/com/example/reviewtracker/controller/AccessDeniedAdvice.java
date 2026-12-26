package com.example.reviewtracker.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;

import com.example.reviewtracker.service.LoginUser;

/** 操作する権限がないときの403の画面。CSRFトークンの不一致は、ここに届く前にSpring Securityが拒否する。 */
@ControllerAdvice
public class AccessDeniedAdvice {

    @ExceptionHandler(AccessDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public String accessDenied(@AuthenticationPrincipal LoginUser loginUser, Model model) {
        model.addAttribute("userName", loginUser.getName());
        return "access-denied";
    }
}
