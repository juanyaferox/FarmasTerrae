package com.iyg16260.farmasterrae.controller;

import com.iyg16260.farmasterrae.dto.auth.ChangePasswordRequestDTO;
import com.iyg16260.farmasterrae.dto.auth.ForgotPasswordRequestDTO;
import com.iyg16260.farmasterrae.dto.auth.RegisterFormDTO;
import com.iyg16260.farmasterrae.dto.auth.ResetPasswordRequestDTO;
import com.iyg16260.farmasterrae.enums.EntityType;
import com.iyg16260.farmasterrae.enums.Operation;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.service.AuthService;
import com.iyg16260.farmasterrae.service.PasswordResetService;
import com.iyg16260.farmasterrae.utils.AuthMessages;
import com.iyg16260.farmasterrae.utils.SuccessMessageUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindingResult;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/auth")
public class AuthController {

    private static final String FORGOT_VIEW = "auth/forgot-password";
    private static final String RESET_VIEW = "auth/reset-password";
    private static final String REGISTER_VIEW = "auth/register";
    private static final String CHANGE_VIEW = "auth/new-password";
    private static final String FORGOT_FORM = "forgotPasswordRequest";
    private static final String RESET_FORM = "resetPasswordRequest";
    private static final String REGISTER_FORM = "registerForm";
    private static final String CHANGE_FORM = "changePasswordRequest";
    private static final String REGISTRATION_REJECTED_CODE = "registration.rejected";
    private static final String REFERRER_POLICY_HEADER = "Referrer-Policy";
    private static final String NO_REFERRER = "no-referrer";

    private final AuthService authService;
    private final PasswordResetService passwordResetService;

    public AuthController(AuthService authService, PasswordResetService passwordResetService) {
        this.authService = authService;
        this.passwordResetService = passwordResetService;
    }

    @GetMapping("/forgotPassword")
    public ModelAndView showForgotPasswordForm() {
        return view(FORGOT_VIEW, FORGOT_FORM, new ForgotPasswordRequestDTO());
    }

    @PostMapping("/forgotPassword")
    public ModelAndView requestPasswordReset(@Valid @ModelAttribute(FORGOT_FORM) ForgotPasswordRequestDTO request,
                                             BindingResult result) {
        if (!result.hasErrors()) {
            passwordResetService.requestPasswordReset(request);
        }
        return view(FORGOT_VIEW, FORGOT_FORM, request);
    }

    /** The link value sits in the URL, so this page must never leak it through the Referer header. */
    @GetMapping("/resetPassword")
    public ModelAndView showResetPasswordForm(@RequestParam(required = false) String token,
                                              HttpServletResponse response) {
        response.setHeader(REFERRER_POLICY_HEADER, NO_REFERRER);
        ResetPasswordRequestDTO request = ResetPasswordRequestDTO.forToken(token);
        if (isPresentButUnusable(token)) {
            request.showError(AuthMessages.INVALID_OR_EXPIRED_LINK);
        }
        return view(RESET_VIEW, RESET_FORM, request);
    }

    @PostMapping("/resetPassword")
    public ModelAndView resetPassword(@Valid @ModelAttribute(RESET_FORM) ResetPasswordRequestDTO request,
                                      BindingResult result) {
        if (result.hasErrors()) {
            request.showError(AuthMessages.RESET_FORM_INVALID);
        } else {
            passwordResetService.resetPassword(request);
        }
        request.clearSecretInputs();
        return view(RESET_VIEW, RESET_FORM, request);
    }

    @GetMapping("/register")
    public ModelAndView showRegisterForm() {
        return view(REGISTER_VIEW, REGISTER_FORM, new RegisterFormDTO());
    }

    @PostMapping("/register")
    public ModelAndView register(@Valid @ModelAttribute(REGISTER_FORM) RegisterFormDTO form, BindingResult result,
                                 RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            return registerFormWithErrors(form, result);
        }
        try {
            authService.registerUser(form);
        } catch (ResponseStatusException e) {
            return registrationRejected(form, result, e);
        }
        SuccessMessageUtils.buildSuccessMessage(redirectAttributes, EntityType.USERS, Operation.POST);
        return new ModelAndView("redirect:/auth");
    }

    @GetMapping("/changePassword")
    public ModelAndView showChangePasswordForm() {
        return view(CHANGE_VIEW, CHANGE_FORM, new ChangePasswordRequestDTO());
    }

    @PostMapping("/changePassword")
    public ModelAndView changePassword(@Valid @ModelAttribute(CHANGE_FORM) ChangePasswordRequestDTO request,
                                       BindingResult result, @AuthenticationPrincipal User principal,
                                       HttpServletRequest httpRequest) {
        if (result.hasErrors()) {
            request.showError(AuthMessages.CHANGE_FORM_INVALID);
        } else {
            authService.changePassword(request, principal, currentSessionId(httpRequest));
        }
        request.clearSecretInputs();
        return view(CHANGE_VIEW, CHANGE_FORM, request);
    }

    private boolean isPresentButUnusable(String rawToken) {
        return StringUtils.hasText(rawToken) && !passwordResetService.isResetTokenUsable(rawToken);
    }

    /** Keeps the non-secret fields and answers with the status of the rejection (e.g. 409 on a duplicate). */
    private static ModelAndView registrationRejected(RegisterFormDTO form, BindingResult result,
                                                     ResponseStatusException rejection) {
        result.reject(REGISTRATION_REJECTED_CODE, rejection.getReason());
        ModelAndView modelAndView = registerFormWithErrors(form, result);
        modelAndView.setStatus(rejection.getStatusCode());
        return modelAndView;
    }

    private static ModelAndView registerFormWithErrors(RegisterFormDTO form, BindingResult result) {
        form.clearSecretInputs();
        return view(REGISTER_VIEW, REGISTER_FORM, form).addObject("error", summarizeErrors(result));
    }

    private static String summarizeErrors(BindingResult result) {
        ObjectError globalError = result.getGlobalError();
        if (globalError != null && globalError.getDefaultMessage() != null) {
            return globalError.getDefaultMessage();
        }
        return AuthMessages.REVIEW_FIELDS;
    }

    private static String currentSessionId(HttpServletRequest httpRequest) {
        HttpSession session = httpRequest.getSession(false);
        return session == null ? null : session.getId();
    }

    private static ModelAndView view(String viewName, String formName, Object form) {
        return new ModelAndView(viewName).addObject(formName, form);
    }
}
