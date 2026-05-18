package org.xxg.backend.backend.service.herosms;

public class HeroSmsResponse {
    public enum Type {
        SUCCESS,
        PENDING,
        ERROR
    }

    private final Type type;
    private final String raw;
    private final String activationId;
    private final String phone;
    private final String code;
    private final String smsContent;
    private final String balance;
    private final String rentExpiresAt;
    private final String errorCode;

    private HeroSmsResponse(Type type, String raw, String activationId, String phone, String code, String smsContent,
                            String balance, String rentExpiresAt, String errorCode) {
        this.type = type;
        this.raw = raw;
        this.activationId = activationId;
        this.phone = phone;
        this.code = code;
        this.smsContent = smsContent;
        this.balance = balance;
        this.rentExpiresAt = rentExpiresAt;
        this.errorCode = errorCode;
    }

    public static HeroSmsResponse number(String raw, String activationId, String phone) {
        return new HeroSmsResponse(Type.SUCCESS, raw, activationId, phone, null, null, null, null, null);
    }

    public static HeroSmsResponse rentNumber(String raw, String rentId, String phone, String rentExpiresAt) {
        return new HeroSmsResponse(Type.SUCCESS, raw, rentId, phone, null, null, null, rentExpiresAt, null);
    }

    public static HeroSmsResponse code(String raw, String code) {
        return new HeroSmsResponse(Type.SUCCESS, raw, null, null, code, null, null, null, null);
    }

    public static HeroSmsResponse code(String raw, String code, String smsContent) {
        return new HeroSmsResponse(Type.SUCCESS, raw, null, null, code, smsContent, null, null, null);
    }

    public static HeroSmsResponse balance(String raw, String balance) {
        return new HeroSmsResponse(Type.SUCCESS, raw, null, null, null, null, balance, null, null);
    }

    public static HeroSmsResponse success(String raw) {
        return new HeroSmsResponse(Type.SUCCESS, raw, null, null, null, null, null, null, null);
    }

    public static HeroSmsResponse pending(String raw) {
        return new HeroSmsResponse(Type.PENDING, raw, null, null, null, null, null, null, null);
    }

    public static HeroSmsResponse error(String raw, String errorCode) {
        return new HeroSmsResponse(Type.ERROR, raw, null, null, null, null, null, null, errorCode);
    }

    public Type getType() { return type; }
    public String getRaw() { return raw; }
    public String getActivationId() { return activationId; }
    public String getPhone() { return phone; }
    public String getCode() { return code; }
    public String getSmsContent() { return smsContent; }
    public String getBalance() { return balance; }
    public String getRentExpiresAt() { return rentExpiresAt; }
    public String getErrorCode() { return errorCode; }
}
