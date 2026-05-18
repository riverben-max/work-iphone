package org.xxg.backend.backend.service.herosms;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeroSmsClientTest {
    @Test
    void parseAccessNumber() {
        HeroSmsResponse response = HeroSmsClient.parseGetNumber("ACCESS_NUMBER:12345:447700900000");

        assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
        assertEquals("12345", response.getActivationId());
        assertEquals("447700900000", response.getPhone());
    }

    @Test
    void parseStatusWaitCodeAsPending() {
        HeroSmsResponse response = HeroSmsClient.parseStatus("STATUS_WAIT_CODE");

        assertEquals(HeroSmsResponse.Type.PENDING, response.getType());
    }

    @Test
    void parseStatusWaitRetryAsPending() {
        HeroSmsResponse response = HeroSmsClient.parseStatus("STATUS_WAIT_RETRY:WAIT_LINK");

        assertEquals(HeroSmsResponse.Type.PENDING, response.getType());
    }

    @Test
    void parseStatusWaitRetryWithSmsCodeAsSuccess() {
        HeroSmsResponse response = HeroSmsClient.parseStatus("STATUS_WAIT_RETRY:843298 腾讯视频验证码。60秒内有效，请勿向任何人泄露");

        assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
        assertEquals("843298", response.getCode());
        assertEquals("843298 腾讯视频验证码。60秒内有效，请勿向任何人泄露", response.getSmsContent());
    }

    @Test
    void parseStatusOkAsCode() {
        HeroSmsResponse response = HeroSmsClient.parseStatus("STATUS_OK:123456");

        assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
        assertEquals("123456", response.getCode());
    }

    @Test
    void parseStatusOkExtractsCodeAndKeepsLongSmsTextAsContent() {
        HeroSmsResponse response = HeroSmsClient.parseStatus("STATUS_OK:366637 腾讯视频验证码，60秒内有效，请勿泄露");

        assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
        assertEquals("366637", response.getCode());
        assertEquals("366637 腾讯视频验证码，60秒内有效，请勿泄露", response.getSmsContent());
    }

    @Test
    void parseFullSmsExtractsCodeAndKeepsText() {
        HeroSmsResponse response = HeroSmsClient.parseFullSms("FULL_SMS:[Tencent] 190272 腾讯视频验证码。60秒内有效");

        assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
        assertEquals("190272", response.getCode());
        assertEquals("[Tencent] 190272 腾讯视频验证码。60秒内有效", response.getSmsContent());
    }

    @Test
    void parseProviderErrors() {
        assertEquals("NO_NUMBERS", HeroSmsClient.parseGetNumber("NO_NUMBERS").getErrorCode());
        assertEquals("NO_BALANCE", HeroSmsClient.parseGetNumber("NO_BALANCE").getErrorCode());
        assertEquals("BAD_KEY", HeroSmsClient.parseStatus("BAD_KEY").getErrorCode());
        assertEquals("BANNED", HeroSmsClient.parseStatus("BANNED").getErrorCode());
        assertEquals("CHANNELS_LIMIT", HeroSmsClient.parseStatus("CHANNELS_LIMIT").getErrorCode());
        assertEquals("NOT_FOUND", HeroSmsClient.parseStatus("{\"title\":\"NOT_FOUND\",\"details\":\"Activation Not Found\"}").getErrorCode());
    }

    @Test
    void parseBalance() {
        HeroSmsResponse response = HeroSmsClient.parseBalance("ACCESS_BALANCE:12.34");

        assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
        assertEquals("12.34", response.getBalance());
        assertEquals("BAD_KEY", HeroSmsClient.parseBalance("BAD_KEY").getErrorCode());
    }

    @Test
    void parseSetStatus() {
        assertEquals(HeroSmsResponse.Type.SUCCESS, HeroSmsClient.parseSetStatus("ACCESS_READY").getType());
        assertEquals(HeroSmsResponse.Type.SUCCESS, HeroSmsClient.parseSetStatus("ACCESS_CANCEL").getType());
        assertEquals(HeroSmsResponse.Type.SUCCESS, HeroSmsClient.parseSetStatus("ACCESS_RETRY_GET").getType());
        assertEquals("BAD_ACTION", HeroSmsClient.parseSetStatus("BAD_ACTION").getErrorCode());
        assertEquals("BAD_STATUS", HeroSmsClient.parseSetStatus("{\"title\":\"BAD_STATUS\"}").getErrorCode());
    }

    @Test
    void setStatusSendsActivationIdAndRequestedStatus() throws Exception {
        AtomicReference<String> query = new AtomicReference<>("");
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/stubs/handler_api.php", exchange -> {
            query.set(exchange.getRequestURI().getRawQuery());
            byte[] body = "ACCESS_RETRY_GET".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/stubs/handler_api.php";
            HeroSmsClient client = new HeroSmsClient(baseUrl, 1000, 1000);

            HeroSmsResponse response = client.setStatus("key", "336039180", 3);

            assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
            assertEquals("ACCESS_RETRY_GET", response.getRaw());
            assertEquals("api_key=key&action=setStatus&id=336039180&status=3", query.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void reactivateSendsDocumentedPostRequestAndParsesActivation() throws Exception {
        AtomicReference<String> method = new AtomicReference<>("");
        AtomicReference<String> query = new AtomicReference<>("");
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/stubs/handler_api.php", exchange -> {
            method.set(exchange.getRequestMethod());
            query.set(exchange.getRequestURI().getRawQuery());
            byte[] body = ("{\"activationId\":\"reactivated-1\",\"phoneNumber\":\"447700900000\","
                    + "\"activationEndTime\":\"2026-02-19T10:37:46+00:00\"}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/stubs/handler_api.php";
            HeroSmsClient client = new HeroSmsClient(baseUrl, 1000, 1000);

            HeroSmsResponse response = client.reactivate("key", "336039180");

            assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
            assertEquals("reactivated-1", response.getActivationId());
            assertEquals("447700900000", response.getPhone());
            assertEquals("POST", method.get());
            assertEquals("api_key=key&action=reactivate&id=336039180", query.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rentNumberSendsDurationWithoutSyntheticOperatorAndParsesSuccessfulResponse() throws Exception {
        AtomicReference<String> query = new AtomicReference<>("");
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/stubs/handler_api.php", exchange -> {
            query.set(exchange.getRequestURI().getRawQuery());
            byte[] body = "{\"status\":\"success\",\"phone\":{\"id\":1049,\"endDate\":\"2026-05-09T18:30:00\",\"number\":\"447898135245\"}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/stubs/handler_api.php";
            HeroSmsClient client = new HeroSmsClient(baseUrl, 1000, 1000);

            HeroSmsResponse response = client.rentNumber("key", "ot", "44", 168);

            assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
            assertEquals("1049", response.getActivationId());
            assertEquals("447898135245", response.getPhone());
            assertEquals("2026-05-09T18:30:00", response.getRentExpiresAt());
            assertEquals("api_key=key&action=getRentNumber&service=ot&country=44&duration=168", query.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void continueRentNumberSendsRentIdAndAdditionalHours() throws Exception {
        AtomicReference<String> query = new AtomicReference<>("");
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/stubs/handler_api.php", exchange -> {
            query.set(exchange.getRequestURI().getRawQuery());
            byte[] body = "{\"status\":\"success\",\"phone\":{\"id\":1049,\"endDate\":\"2026-05-09T18:30:00\",\"number\":\"447898135245\"}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/stubs/handler_api.php";
            HeroSmsClient client = new HeroSmsClient(baseUrl, 1000, 1000);

            HeroSmsResponse response = client.continueRentNumber("key", "1049", 144);

            assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
            assertEquals("2026-05-09T18:30:00", response.getRentExpiresAt());
            assertEquals("api_key=key&action=continueRentNumber&id=1049&duration=144", query.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void getWebOffersUsesHeroSmsWebOfferEndpoint() throws Exception {
        AtomicReference<String> path = new AtomicReference<>("");
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/api/v1/left-menu/service/ot/country/16/offers", exchange -> {
            path.set(exchange.getRequestURI().getPath());
            byte[] body = "{\"data\":{\"ot\":{\"operators\":[]}}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/stubs/handler_api.php";
            HeroSmsClient client = new HeroSmsClient(baseUrl, 1000, 1000);

            Map<String, Object> response = client.getWebOffers("ot", "16");

            assertEquals("/api/v1/left-menu/service/ot/country/16/offers", path.get());
            assertEquals("ot", ((Map<?, ?>) response.get("data")).keySet().iterator().next());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rentNumberParsesProviderJsonErrorFromHttp400() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/stubs/handler_api.php", exchange -> {
            byte[] body = "{\"title\":\"BAD_DURATION\",\"details\":\"Invalid rental period.\",\"info\":{\"min\":2,\"max\":1344,\"intraday\":[2,4,12],\"byDays\":24}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(400, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/stubs/handler_api.php";
            HeroSmsClient client = new HeroSmsClient(baseUrl, 1000, 1000);

            HeroSmsResponse response = client.rentNumber("key", "ot", "44", 168);

            assertEquals(HeroSmsResponse.Type.ERROR, response.getType());
            assertEquals("BAD_DURATION", response.getErrorCode());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void parseRentStatusExtractsLatestSmsCode() {
        HeroSmsResponse response = HeroSmsClient.parseRentStatus("""
                {"status":"success","quantity":"2","values":{
                  "0":{"phoneFrom":"AUTHMSG","text":"旧验证码 111111","service":"ot","date":"2026-05-02T18:20:00"},
                  "1":{"phoneFrom":"AUTHMSG","text":"190272 腾讯视频验证码。60秒内有效","service":"ot","date":"2026-05-02T18:30:00"}
                }}
                """);

        assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
        assertEquals("190272", response.getCode());
        assertEquals("190272 腾讯视频验证码。60秒内有效", response.getSmsContent());
    }

    @Test
    void parseRentStatusWithoutMessagesAsPending() {
        HeroSmsResponse response = HeroSmsClient.parseRentStatus("{\"status\":\"success\",\"quantity\":0,\"values\":{}}");

        assertEquals(HeroSmsResponse.Type.PENDING, response.getType());
    }

    @Test
    void parseHeroSmsNativeRentNumberResponse() {
        HeroSmsResponse response = HeroSmsClient.parseRentNumber("""
                {"activationId":"336792239","phoneNumber":"447346334531","activationCost":0.25,
                 "currency":840,"countryCode":16,"countryPhoneCode":44,
                 "activationTime":"2026-05-02 15:15:19",
                 "activationEndTime":"2026-05-09 15:15:19",
                 "activationOperator":"vodafone","serviceCode":"ot","subtype":2}
                """);

        assertEquals(HeroSmsResponse.Type.SUCCESS, response.getType());
        assertEquals("336792239", response.getActivationId());
        assertEquals("447346334531", response.getPhone());
        assertEquals("2026-05-09 15:15:19", response.getRentExpiresAt());
    }

    @Test
    void parseRentErrors() {
        assertEquals("NO_BALANCE", HeroSmsClient.parseRentNumber("{\"status\":\"error\",\"message\":\"NO_BALANCE\"}").getErrorCode());
        assertEquals("CANT_CANCEL", HeroSmsClient.parseSetRentStatus("{\"status\":\"error\",\"message\":\"CANT_CANCEL\"}").getErrorCode());
        assertEquals("SERVER_ERROR", HeroSmsClient.parseRentStatus("{\"status\":\"error\",\"message\":\"SERVER_ERROR\"}").getErrorCode());
    }

    @SuppressWarnings("unchecked")
    @Test
    void parseRentListValuesObject() {
        Map<String, Object> response = HeroSmsClient.parseRentList("""
                {"status":"success","values":{
                  "0":{"id":"12345","phone":"447898135245","endDate":"2026-05-09T18:30:00"},
                  "1":{"id":"12346","phone":"12025550100","date":"2026-05-02 10:00:00"}
                }}
                """);

        List<Map<String, Object>> items = (List<Map<String, Object>>) response.get("items");
        assertEquals("success", response.get("rawStatus"));
        assertEquals(2, items.size());
        assertEquals("12345", items.get(0).get("rentId"));
        assertEquals("447898135245", items.get(0).get("phone"));
        assertEquals("2026-05-09T18:30:00", items.get(0).get("createdAt"));
        assertEquals("hero_sms", items.get(0).get("source"));
        assertEquals("2026-05-02 10:00:00", items.get(1).get("createdAt"));
        assertTrue(String.valueOf(items.get(1).get("remainingTime")).matches("\\d+:\\d{2}:\\d{2}"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void parseRentListHistoryArray() {
        Map<String, Object> response = HeroSmsClient.parseRentList("""
                [
                  {"id":"635468024","date":"0000-00-00 00:00:00","phone":"7********0","sms":"Your code is ***","cost":0,"status":"4","currency":840}
                ]
                """);

        List<Map<String, Object>> items = (List<Map<String, Object>>) response.get("items");
        assertEquals("success", response.get("rawStatus"));
        assertEquals(1, items.size());
        assertEquals("635468024", items.get(0).get("rentId"));
        assertEquals("7********0", items.get(0).get("phone"));
        assertEquals("0000-00-00 00:00:00", items.get(0).get("createdAt"));
        assertEquals("4", items.get(0).get("status"));
        assertEquals("hero_sms", items.get(0).get("source"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void parseRentListValuesArray() {
        Map<String, Object> response = HeroSmsClient.parseRentList("""
                {"status":"success","values":[
                  {"id":"12345","phone":"447898135245","time":"164:30:49"}
                ]}
                """);

        List<Map<String, Object>> items = (List<Map<String, Object>>) response.get("items");
        assertEquals(1, items.size());
        assertEquals("12345", items.get(0).get("rentId"));
        assertEquals("447898135245", items.get(0).get("phone"));
        assertEquals("164:30:49", items.get(0).get("remainingTime"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void parseRentListCalculatesRemainingTimeFromActivationDate() {
        String activationDate = LocalDateTime.now().minusHours(3).minusMinutes(5)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        Map<String, Object> response = HeroSmsClient.parseRentList("""
                {"status":"success","values":[
                  {"id":"12345","phone":"447898135245","date":"%s"}
                ]}
                """.formatted(activationDate));

        List<Map<String, Object>> items = (List<Map<String, Object>>) response.get("items");
        assertEquals(1, items.size());
        assertTrue(String.valueOf(items.get(0).get("remainingTime")).startsWith("164:"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void parseRentListNoNumbersAsEmptyList() {
        Map<String, Object> response = HeroSmsClient.parseRentList("NO_NUMBERS");

        List<Map<String, Object>> items = (List<Map<String, Object>>) response.get("items");
        assertEquals("NO_NUMBERS", response.get("rawStatus"));
        assertEquals(0, items.size());
    }

    @SuppressWarnings("unchecked")
    @Test
    void parseActiveActivationsMapsCurrentNumbersAndRemainingTime() {
        String activationTime = LocalDateTime.now().minusHours(15).minusMinutes(8)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        Map<String, Object> response = HeroSmsClient.parseActiveActivations("""
                {"status":"success","data":[
                  {"activationId":"336039180","serviceCode":"ot","phoneNumber":"447378185624",
                   "activationStatus":"4","smsCode":"366637","smsText":"Your code is 366637",
                   "activationTime":"%s"}
                ]}
                """.formatted(activationTime));

        List<Map<String, Object>> items = (List<Map<String, Object>>) response.get("items");
        assertEquals("success", response.get("rawStatus"));
        assertEquals(1, items.size());
        assertEquals("336039180", items.get(0).get("rentId"));
        assertEquals("447378185624", items.get(0).get("phone"));
        assertEquals("4", items.get(0).get("status"));
        assertEquals("366637", items.get(0).get("smsCode"));
        assertTrue(String.valueOf(items.get(0).get("remainingTime")).startsWith("152:"));
        assertEquals("hero_sms_active", items.get(0).get("source"));
    }

    @Test
    void parseRentListProviderErrorThrowsClearMessage() {
        RuntimeException error = assertThrows(RuntimeException.class, () -> HeroSmsClient.parseRentList("BAD_KEY"));

        assertEquals("HeroSMS getHistory 失败: BAD_KEY", error.getMessage());
    }

    @Test
    void getRentListUsesHistoryOffsetAndSize() throws Exception {
        AtomicReference<String> query = new AtomicReference<>("");
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/stubs/handler_api.php", exchange -> {
            query.set(exchange.getRequestURI().getRawQuery());
            byte[] body = "[{\"id\":\"12345\",\"phone\":\"447898135245\",\"date\":\"2026-05-02 10:00:00\"}]"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/stubs/handler_api.php";
            HeroSmsClient client = new HeroSmsClient(baseUrl, 1000, 1000);

            Map<String, Object> response = client.getRentList("key", 2, 25);

            assertEquals("success", response.get("rawStatus"));
            assertEquals("api_key=key&action=getHistory&offset=25&size=25", query.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void getActiveActivationsUsesDocumentedStartAndLimit() throws Exception {
        AtomicReference<String> query = new AtomicReference<>("");
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/stubs/handler_api.php", exchange -> {
            query.set(exchange.getRequestURI().getRawQuery());
            byte[] body = "{\"status\":\"success\",\"data\":[]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/stubs/handler_api.php";
            HeroSmsClient client = new HeroSmsClient(baseUrl, 1000, 1000);

            Map<String, Object> response = client.getActiveActivations("key", 25, 50);

            assertEquals("success", response.get("rawStatus"));
            assertEquals("api_key=key&action=getActiveActivations&start=25&limit=50", query.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void parseJsonAcceptsCountryArrayResponse() throws Exception {
        HeroSmsClient client = new HeroSmsClient("https://example.test/stubs/handler_api.php", 1000, 1000);
        Method parser = HeroSmsClient.class.getDeclaredMethod("parseJsonObject", String.class);
        parser.setAccessible(true);

        Object parsed = parser.invoke(client, "[{\"id\":3,\"rus\":\"Китай\",\"eng\":\"China\",\"chn\":\"中国\",\"visible\":1}]");

        List<?> countries = assertInstanceOf(List.class, parsed);
        Map<?, ?> china = assertInstanceOf(Map.class, countries.get(0));
        assertEquals(3, china.get("id"));
        assertEquals("中国", china.get("chn"));
    }

    @Test
    void parseJsonKeepsObjectResponseCompatibility() throws Exception {
        HeroSmsClient client = new HeroSmsClient("https://example.test/stubs/handler_api.php", 1000, 1000);
        Method parser = HeroSmsClient.class.getDeclaredMethod("parseJsonObject", String.class);
        parser.setAccessible(true);

        Object parsed = parser.invoke(client, "{\"3\":{\"id\":3,\"eng\":\"China\",\"chn\":\"中国\"}}");

        Map<?, ?> countries = assertInstanceOf(Map.class, parsed);
        Map<?, ?> china = assertInstanceOf(Map.class, countries.get("3"));
        assertEquals("中国", china.get("chn"));
    }
}
