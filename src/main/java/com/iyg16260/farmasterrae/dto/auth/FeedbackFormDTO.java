package com.iyg16260.farmasterrae.dto.auth;

import lombok.Getter;
import lombok.Setter;

/** Form backing object that can carry a success or error banner back to its view. */
@Getter
@Setter
public class FeedbackFormDTO {

    public static final String SUCCESS_TYPE = "success";
    public static final String ERROR_TYPE = "error";

    private String message;
    private String messageType;

    public void showSuccess(String text) {
        this.message = text;
        this.messageType = SUCCESS_TYPE;
    }

    public void showError(String text) {
        this.message = text;
        this.messageType = ERROR_TYPE;
    }
}
