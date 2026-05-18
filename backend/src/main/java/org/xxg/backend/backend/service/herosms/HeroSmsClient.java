package org.xxg.backend.backend.service.herosms;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class HeroSmsClient {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern SMS_CODE_PATTERN = Pattern.compile("(?<!\\d)(\\d{4,8})(?!\\d)");
    private static final int RENT_HOURS = 168;
    private static final DateTimeFormatter SPACE_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final String baseUrl;
    private final RestTemplate restTemplate;

    public HeroSmsClient(
            @Value("${hero-sms.base-url:https://hero-sms.com/stubs/handler_api.php}") String baseUrl,
            @Value("${hero-sms.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${hero-sms.read-timeout-ms:10000}") int readTimeoutMs) {
        this.baseUrl = baseUrl;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        this.restTemplate = new RestTemplate(factory);
    }

    public HeroSmsResponse getBalance(String apiKey) {
        String raw = request(apiKey, "getBalance", null, null, null, null);
        return parseBalance(raw);
    }

    public HeroSmsResponse getNumber(String apiKey, String serviceCode, String countryId) {
        String raw = request(apiKey, "getNumber", serviceCode, countryId, null, null);
        return parseGetNumber(raw);
    }

    public Map<String, Object> getRentAvailability(String apiKey, String serviceCode, String countryId, int rentHours) {
        return parseJsonMap(request(apiKey, "getRentServicesAndCountries", serviceCode, countryId, null, null, rentHours, "any"));
    }

    public Map<String, Object> getWebOffers(String serviceCode, String countryId) {
        String url = UriComponentsBuilder.fromHttpUrl(baseUrl)
                .replacePath("/api/v1/left-menu/service/{service}/country/{country}/offers")
                .replaceQuery(null)
                .buildAndExpand(serviceCode, countryId)
                .encode()
                .toUriString();
        return parseJsonMap(restTemplate.getForObject(url, String.class));
    }

    public HeroSmsResponse rentNumber(String apiKey, String serviceCode, String countryId, int rentHours) {
        String raw = request(apiKey, "getRentNumber", serviceCode, countryId, null, null, rentHours, null);
        return parseRentNumber(raw);
    }

    public HeroSmsResponse continueRentNumber(String apiKey, String rentId, int rentHours) {
        String raw = request(apiKey, "continueRentNumber", null, null, rentId, null, rentHours, null);
        return parseRentNumber(raw);
    }

    public HeroSmsResponse getStatus(String apiKey, String activationId) {
        String raw = request(apiKey, "getStatus", null, null, activationId, null);
        return parseStatus(raw);
    }

    public HeroSmsResponse getFullSms(String apiKey, String activationId) {
        String raw = request(apiKey, "getFullSms", null, null, activationId, null);
        return parseFullSms(raw);
    }

    public HeroSmsResponse getRentStatus(String apiKey, String rentId) {
        String raw = request(apiKey, "getRentStatus", null, null, rentId, null);
        return parseRentStatus(raw);
    }

    public HeroSmsResponse setStatus(String apiKey, String activationId, int status) {
        String raw = request(apiKey, "setStatus", null, null, activationId, String.valueOf(status));
        return parseSetStatus(raw);
    }

    public HeroSmsResponse reactivate(String apiKey, String activationId) {
        String raw = postRequest(apiKey, "reactivate", activationId);
        return parseReactivate(raw);
    }

    public HeroSmsResponse setRentStatus(String apiKey, String rentId, int status) {
        String raw = request(apiKey, "setRentStatus", null, null, rentId, String.valueOf(status));
        return parseSetRentStatus(raw);
    }

    public Map<String, Object> getRentList(String apiKey, int page, int length) {
        int safeLength = Math.max(length, 1);
        int offset = Math.max(page - 1, 0) * safeLength;
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(baseUrl)
                .queryParam("api_key", apiKey)
                .queryParam("action", "getHistory")
                .queryParam("offset", offset)
                .queryParam("size", safeLength);
        try {
            return parseRentList(restTemplate.getForObject(builder.build().encode().toUri(), String.class));
        } catch (RestClientResponseException e) {
            String body = e.getResponseBodyAsString();
            if (body != null && !body.isBlank()) {
                return parseRentList(body);
            }
            throw e;
        }
    }

    public Map<String, Object> getActiveActivations(String apiKey, int start, int limit) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(baseUrl)
                .queryParam("api_key", apiKey)
                .queryParam("action", "getActiveActivations")
                .queryParam("start", Math.max(start, 0))
                .queryParam("limit", Math.min(Math.max(limit, 1), 100));
        try {
            return parseActiveActivations(restTemplate.getForObject(builder.build().encode().toUri(), String.class));
        } catch (RestClientResponseException e) {
            String body = e.getResponseBodyAsString();
            if (body != null && !body.isBlank()) {
                return parseActiveActivations(body);
            }
            throw e;
        }
    }

    public Object getCountries(String apiKey) {
        return parseJsonObject(request(apiKey, "getCountries", null, null, null, null));
    }

    public Map<String, Object> getPrices(String apiKey, String serviceCode) {
        return parseJsonMap(request(apiKey, "getPrices", serviceCode, null, null, null));
    }

    private String request(String apiKey, String action, String serviceCode, String countryId, String activationId, String status) {
        return request(apiKey, action, serviceCode, countryId, activationId, status, null, null);
    }

    private String request(String apiKey, String action, String serviceCode, String countryId, String activationId, String status, Integer rentHours, String operator) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(baseUrl)
                .queryParam("api_key", apiKey)
                .queryParam("action", action);
        if (serviceCode != null && !serviceCode.isBlank()) {
            builder.queryParam("service", serviceCode);
        }
        if (countryId != null && !countryId.isBlank()) {
            builder.queryParam("country", countryId);
        }
        if (activationId != null && !activationId.isBlank()) {
            builder.queryParam("id", activationId);
        }
        if (status != null && !status.isBlank()) {
            builder.queryParam("status", status);
        }
        if (rentHours != null && rentHours > 0) {
            builder.queryParam("duration", rentHours);
        }
        if (operator != null && !operator.isBlank()) {
            builder.queryParam("operator", operator);
        }
        try {
            return restTemplate.getForObject(builder.build().encode().toUri(), String.class);
        } catch (RestClientResponseException e) {
            String body = e.getResponseBodyAsString();
            if (body != null && !body.isBlank()) {
                return body;
            }
            throw e;
        }
    }

    private String postRequest(String apiKey, String action, String activationId) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(baseUrl)
                .queryParam("api_key", apiKey)
                .queryParam("action", action);
        if (activationId != null && !activationId.isBlank()) {
            builder.queryParam("id", activationId);
        }
        try {
            return restTemplate.postForObject(builder.build().encode().toUri(), null, String.class);
        } catch (RestClientResponseException e) {
            String body = e.getResponseBodyAsString();
            if (body != null && !body.isBlank()) {
                return body;
            }
            throw e;
        }
    }

    public static HeroSmsResponse parseGetNumber(String raw) {
        String normalized = normalize(raw);
        if (normalized.startsWith("ACCESS_NUMBER:")) {
            String[] parts = normalized.split(":", 3);
            if (parts.length == 3) {
                return HeroSmsResponse.number(normalized, parts[1], parts[2]);
            }
        }
        return errorFromRaw(normalized);
    }

    public static HeroSmsResponse parseBalance(String raw) {
        String normalized = normalize(raw);
        if (normalized.startsWith("ACCESS_BALANCE:")) {
            return HeroSmsResponse.balance(normalized, normalized.substring("ACCESS_BALANCE:".length()).trim());
        }
        return errorFromRaw(normalized);
    }

    public static HeroSmsResponse parseStatus(String raw) {
        String normalized = normalize(raw);
        if (normalized.startsWith("STATUS_OK:")) {
            String text = normalized.substring("STATUS_OK:".length()).trim();
            String code = extractSmsCode(text);
            return HeroSmsResponse.code(normalized, code.isBlank() ? text : code, text);
        }
        if (normalized.startsWith("STATUS_WAIT_RETRY:")) {
            String text = normalized.substring("STATUS_WAIT_RETRY:".length()).trim();
            String code = extractSmsCode(text);
            if (!code.isBlank()) {
                return HeroSmsResponse.code(normalized, code, text);
            }
            return HeroSmsResponse.pending(normalized);
        }
        if (normalized.equals("STATUS_WAIT_CODE") || normalized.equals("STATUS_WAIT_RETRY")) {
            return HeroSmsResponse.pending(normalized);
        }
        if (normalized.equals("STATUS_CANCEL")) {
            return HeroSmsResponse.error(normalized, "STATUS_CANCEL");
        }
        return errorFromRaw(normalized);
    }

    public static HeroSmsResponse parseFullSms(String raw) {
        String normalized = normalize(raw);
        if (normalized.startsWith("FULL_SMS:")) {
            String text = normalized.substring("FULL_SMS:".length()).trim();
            String code = extractSmsCode(text);
            return HeroSmsResponse.code(normalized, code, text);
        }
        return errorFromRaw(normalized);
    }

    public static HeroSmsResponse parseSetStatus(String raw) {
        String normalized = normalize(raw);
        if (normalized.startsWith("ACCESS_")) {
            return HeroSmsResponse.success(normalized);
        }
        if (normalized.startsWith("{")) {
            return jsonError(parseJsonMapStatic(normalized), normalized);
        }
        return errorFromRaw(normalized);
    }

    public static HeroSmsResponse parseReactivate(String raw) {
        return parseRentNumber(raw);
    }

    public static HeroSmsResponse parseRentNumber(String raw) {
        String normalized = normalize(raw);
        Map<String, Object> root = parseJsonMapStatic(normalized);
        String activationId = firstNotBlank(stringValue(root.get("activationId")), stringValue(root.get("id")));
        String phoneNumber = firstNotBlank(stringValue(root.get("phoneNumber")), stringValue(root.get("number")));
        String activationEndTime = firstNotBlank(stringValue(root.get("activationEndTime")), stringValue(root.get("endDate")));
        if (!activationId.isBlank() && !phoneNumber.isBlank()) {
            return HeroSmsResponse.rentNumber(normalized, activationId, phoneNumber, activationEndTime);
        }
        if (isSuccess(root)) {
            Object phoneRaw = root.get("phone");
            if (phoneRaw instanceof Map<?, ?> phone) {
                String rentId = stringValue(phone.get("id"));
                String number = stringValue(phone.get("number"));
                String endDate = stringValue(phone.get("endDate"));
                if (!rentId.isBlank() && !number.isBlank()) {
                    return HeroSmsResponse.rentNumber(normalized, rentId, number, endDate);
                }
            }
            return HeroSmsResponse.error(normalized, "BAD_RENT_RESPONSE");
        }
        return jsonError(root, normalized);
    }

    public static HeroSmsResponse parseRentStatus(String raw) {
        String normalized = normalize(raw);
        Map<String, Object> root = parseJsonMapStatic(normalized);
        if (!isSuccess(root)) {
            return jsonError(root, normalized);
        }
        Object valuesRaw = root.get("values");
        if (!(valuesRaw instanceof Map<?, ?> values) || values.isEmpty()) {
            return HeroSmsResponse.pending(normalized);
        }
        Map<?, ?> latest = null;
        for (Object value : values.values()) {
            if (value instanceof Map<?, ?> item) {
                latest = item;
            }
        }
        if (latest == null) {
            return HeroSmsResponse.pending(normalized);
        }
        String text = stringValue(latest.get("text"));
        String code = extractSmsCode(text);
        if (code.isBlank()) {
            return HeroSmsResponse.pending(normalized);
        }
        return HeroSmsResponse.code(normalized, code, text);
    }

    public static HeroSmsResponse parseSetRentStatus(String raw) {
        String normalized = normalize(raw);
        Map<String, Object> root = parseJsonMapStatic(normalized);
        if (isSuccess(root)) {
            return HeroSmsResponse.success(normalized);
        }
        return jsonError(root, normalized);
    }

    public static Map<String, Object> parseRentList(String raw) {
        String normalized = normalize(raw);
        if ("NO_NUMBERS".equalsIgnoreCase(normalized)) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("items", List.of());
            empty.put("rawStatus", "NO_NUMBERS");
            return empty;
        }

        if (normalized.startsWith("[")) {
            List<Map<String, Object>> items = new ArrayList<>();
            Object parsed = parseJsonObjectStatic(normalized);
            if (parsed instanceof List<?> values) {
                for (Object value : values) {
                    addRentListItem(items, value);
                }
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("items", items);
            result.put("rawStatus", "success");
            return result;
        }

        Map<String, Object> root = parseJsonMapStatic(normalized);
        if (!isSuccess(root)) {
            HeroSmsResponse error = jsonError(root, normalized);
            throw new RuntimeException("HeroSMS getHistory 失败: " + error.getErrorCode());
        }

        List<Map<String, Object>> items = new ArrayList<>();
        Object valuesRaw = root.get("values");
        if (valuesRaw instanceof Map<?, ?> values) {
            for (Object value : values.values()) {
                addRentListItem(items, value);
            }
        } else if (valuesRaw instanceof List<?> values) {
            for (Object value : values) {
                addRentListItem(items, value);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("rawStatus", firstNotBlank(stringValue(root.get("status")), "success"));
        return result;
    }

    public static Map<String, Object> parseActiveActivations(String raw) {
        String normalized = normalize(raw);
        Map<String, Object> root = parseJsonMapStatic(normalized);
        if (!isSuccess(root)) {
            HeroSmsResponse error = jsonError(root, normalized);
            throw new RuntimeException("HeroSMS getActiveActivations 失败: " + error.getErrorCode());
        }
        List<Map<String, Object>> items = new ArrayList<>();
        Object dataRaw = root.get("data");
        if (dataRaw instanceof List<?> data) {
            for (Object value : data) {
                addActiveActivationItem(items, value);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("rawStatus", firstNotBlank(stringValue(root.get("status")), "success"));
        return result;
    }

    private static void addActiveActivationItem(List<Map<String, Object>> items, Object value) {
        if (!(value instanceof Map<?, ?> itemRaw)) {
            return;
        }
        String activationId = firstNotBlank(
                stringValue(itemRaw.get("activationId")),
                stringValue(itemRaw.get("id")),
                stringValue(itemRaw.get("rentId")));
        String phone = firstNotBlank(
                stringValue(itemRaw.get("phoneNumber")),
                stringValue(itemRaw.get("phone")),
                stringValue(itemRaw.get("number")));
        if (activationId.isBlank() && phone.isBlank()) {
            return;
        }
        String activationTime = firstNotBlank(
                stringValue(itemRaw.get("activationTime")),
                stringValue(itemRaw.get("date")),
                stringValue(itemRaw.get("createdAt")),
                stringValue(itemRaw.get("created_at")));
        String endTime = firstNotBlank(
                stringValue(itemRaw.get("activationEndTime")),
                stringValue(itemRaw.get("endDate")));
        String remainingTime = firstNotBlank(
                stringValue(itemRaw.get("time")),
                remainingTimeFromEndAt(endTime),
                remainingTimeFromStartAt(activationTime));

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("rentId", activationId);
        item.put("phone", phone);
        item.put("createdAt", firstNotBlank(endTime, activationTime));
        item.put("remainingTime", remainingTime.isBlank() ? null : remainingTime);
        item.put("status", firstNotBlank(stringValue(itemRaw.get("activationStatus")), stringValue(itemRaw.get("status"))));
        item.put("smsCode", stringValue(itemRaw.get("smsCode")));
        item.put("smsText", stringValue(itemRaw.get("smsText")));
        item.put("source", "hero_sms_active");
        items.add(item);
    }

    private static void addRentListItem(List<Map<String, Object>> items, Object value) {
        if (!(value instanceof Map<?, ?> itemRaw)) {
            return;
        }
        String rentId = firstNotBlank(
                stringValue(itemRaw.get("id")),
                stringValue(itemRaw.get("activationId")),
                stringValue(itemRaw.get("rentId")));
        String phone = firstNotBlank(
                stringValue(itemRaw.get("phone")),
                stringValue(itemRaw.get("phoneNumber")),
                stringValue(itemRaw.get("number")));
        if (rentId.isBlank() && phone.isBlank()) {
            return;
        }
        String remainingTime = firstNotBlank(
                stringValue(itemRaw.get("time")),
                remainingTimeFromEndAt(firstNotBlank(
                        stringValue(itemRaw.get("endDate")),
                        stringValue(itemRaw.get("activationEndTime")))),
                remainingTimeFromStartAt(firstNotBlank(
                        stringValue(itemRaw.get("date")),
                        stringValue(itemRaw.get("createdAt")),
                        stringValue(itemRaw.get("created_at")),
                        stringValue(itemRaw.get("activationTime")))));
        String createdAt = firstNotBlank(
                stringValue(itemRaw.get("endDate")),
                stringValue(itemRaw.get("activationEndTime")),
                stringValue(itemRaw.get("date")),
                stringValue(itemRaw.get("createdAt")),
                stringValue(itemRaw.get("created_at")),
                stringValue(itemRaw.get("activationTime")));

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("rentId", rentId);
        item.put("phone", phone);
        item.put("createdAt", createdAt.isBlank() ? null : createdAt);
        item.put("remainingTime", remainingTime.isBlank() ? null : remainingTime);
        item.put("status", firstNotBlank(stringValue(itemRaw.get("status")), stringValue(itemRaw.get("activationStatus"))));
        item.put("source", "hero_sms");
        items.add(item);
    }

    private static String remainingTimeFromStartAt(String value) {
        LocalDateTime startAt = parseDateTime(value);
        if (startAt == null) {
            return "";
        }
        return formatRemaining(Duration.between(LocalDateTime.now(), startAt.plusHours(RENT_HOURS)));
    }

    private static String remainingTimeFromEndAt(String value) {
        LocalDateTime endAt = parseDateTime(value);
        if (endAt == null) {
            return "";
        }
        return formatRemaining(Duration.between(LocalDateTime.now(), endAt));
    }

    private static LocalDateTime parseDateTime(String value) {
        String clean = value == null ? "" : value.trim();
        if (clean.isBlank() || clean.startsWith("0000-00-00")) {
            return null;
        }
        try {
            return LocalDateTime.parse(clean);
        } catch (Exception ignore) {
            try {
                return LocalDateTime.parse(clean, SPACE_DATE_TIME);
            } catch (Exception e) {
                return null;
            }
        }
    }

    private static String formatRemaining(Duration duration) {
        long seconds = Math.max(0L, duration.getSeconds());
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long restSeconds = seconds % 60L;
        return String.format("%d:%02d:%02d", hours, minutes, restSeconds);
    }

    private static HeroSmsResponse errorFromRaw(String raw) {
        if (raw != null && raw.trim().startsWith("{")) {
            return jsonError(parseJsonMapStatic(raw), raw);
        }
        String code = raw;
        int colon = raw.indexOf(':');
        if (colon > 0) {
            code = raw.substring(0, colon);
        }
        if (code.isBlank()) {
            code = "EMPTY_RESPONSE";
        }
        return HeroSmsResponse.error(raw, code);
    }

    private static HeroSmsResponse jsonError(Map<String, Object> root, String raw) {
        String message = stringValue(root.get("message"));
        if (message.isBlank()) {
            message = stringValue(root.get("error"));
        }
        if (message.isBlank()) {
            message = stringValue(root.get("title"));
        }
        return HeroSmsResponse.error(raw, message.isBlank() ? "BAD_RENT_RESPONSE" : message);
    }

    private static String firstNotBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static boolean isSuccess(Map<String, Object> root) {
        return "success".equalsIgnoreCase(stringValue(root.get("status")));
    }

    private static String extractSmsCode(String text) {
        Matcher matcher = SMS_CODE_PATTERN.matcher(text == null ? "" : text);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static String normalize(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private static String stringValue(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseJsonMapStatic(String raw) {
        String normalized = normalize(raw);
        if (!normalized.startsWith("{")) {
            return Map.of("status", "error", "message", normalized.isBlank() ? "EMPTY_RESPONSE" : normalized);
        }
        try {
            Object parsed = JSON.readValue(normalized, Object.class);
            if (parsed instanceof Map<?, ?> map) {
                return (Map<String, Object>) map;
            }
            return Map.of("status", "error", "message", "BAD_JSON_RESPONSE");
        } catch (Exception e) {
            return Map.of("status", "error", "message", "BAD_JSON_RESPONSE");
        }
    }

    private static Object parseJsonObjectStatic(String raw) {
        try {
            return JSON.readValue(normalize(raw), Object.class);
        } catch (Exception e) {
            return Map.of("status", "error", "message", "BAD_JSON_RESPONSE");
        }
    }

    private Object parseJsonObject(String raw) {
        String normalized = normalize(raw);
        if (!normalized.startsWith("{") && !normalized.startsWith("[")) {
            throw new RuntimeException("HeroSMS API 返回异常: " + normalized);
        }
        try {
            return JSON.readValue(normalized, Object.class);
        } catch (Exception e) {
            throw new RuntimeException("HeroSMS API JSON 解析失败: " + e.getMessage(), e);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJsonMap(String raw) {
        Object parsed = parseJsonObject(raw);
        if (!(parsed instanceof Map<?, ?>)) {
            throw new RuntimeException("HeroSMS API 返回异常: " + normalize(raw));
        }
        return (Map<String, Object>) parsed;
    }
}
