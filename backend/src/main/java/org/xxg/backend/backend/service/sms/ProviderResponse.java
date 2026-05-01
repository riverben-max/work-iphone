package org.xxg.backend.backend.service.sms;

public class ProviderResponse {
    public enum Type {
        SUCCESS,
        PENDING,
        ERROR
    }

    private final Type type;
    private final String raw;
    private final String content;

    private ProviderResponse(Type type, String raw, String content) {
        this.type = type;
        this.raw = raw;
        this.content = content;
    }

    public static ProviderResponse success(String raw, String content) {
        return new ProviderResponse(Type.SUCCESS, raw, content);
    }

    public static ProviderResponse pending(String raw) {
        return new ProviderResponse(Type.PENDING, raw, null);
    }

    public static ProviderResponse error(String raw) {
        return new ProviderResponse(Type.ERROR, raw, null);
    }

    public Type getType() { return type; }
    public String getRaw() { return raw; }
    public String getContent() { return content; }
}
