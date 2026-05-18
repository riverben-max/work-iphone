package org.xxg.backend.backend.service.herosms;

public class HeroSmsPublicException extends RuntimeException {
    private final String errorCode;
    private final String publicMessage;

    public HeroSmsPublicException(String errorCode, String publicMessage) {
        super(publicMessage);
        this.errorCode = errorCode == null || errorCode.isBlank() ? "INTERNAL_ERROR" : errorCode.trim();
        this.publicMessage = publicMessage == null || publicMessage.isBlank() ? "接码失败" : publicMessage.trim();
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getPublicMessage() {
        return publicMessage;
    }
}
