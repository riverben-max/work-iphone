package org.xxg.backend.backend.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;

public class HeroSmsAttempt {
    private Long id;

    @JsonProperty("link_id")
    private Long linkId;

    @JsonProperty("activation_id")
    private String activationId;

    @JsonProperty("provider_order_type")
    private String providerOrderType;

    @JsonProperty("provider_order_id")
    private String providerOrderId;

    private String phone;

    @JsonProperty("service_code")
    private String serviceCode;

    @JsonProperty("country_id")
    private String countryId;

    private String status;

    @JsonProperty("poll_count")
    private Integer pollCount;

    @JsonProperty("sms_code")
    private String smsCode;

    @JsonProperty("sms_content")
    private String smsContent;

    @JsonProperty("ignored_sms_code")
    private String ignoredSmsCode;

    @JsonProperty("error_msg")
    private String errorMsg;

    @JsonProperty("error_code")
    private String errorCode;

    @JsonProperty("ip_address")
    private String ipAddress;

    @JsonProperty("finish_result")
    private String finishResult;

    @JsonProperty("first_sms_seconds")
    private Integer firstSmsSeconds;

    @JsonProperty("rent_expires_at")
    private LocalDateTime rentExpiresAt;

    @JsonProperty("started_at")
    private LocalDateTime startedAt;

    @JsonProperty("finished_at")
    private LocalDateTime finishedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getLinkId() { return linkId; }
    public void setLinkId(Long linkId) { this.linkId = linkId; }
    public String getActivationId() { return activationId; }
    public void setActivationId(String activationId) { this.activationId = activationId; }
    public String getProviderOrderType() { return providerOrderType; }
    public void setProviderOrderType(String providerOrderType) { this.providerOrderType = providerOrderType; }
    public String getProviderOrderId() { return providerOrderId; }
    public void setProviderOrderId(String providerOrderId) { this.providerOrderId = providerOrderId; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getServiceCode() { return serviceCode; }
    public void setServiceCode(String serviceCode) { this.serviceCode = serviceCode; }
    public String getCountryId() { return countryId; }
    public void setCountryId(String countryId) { this.countryId = countryId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getPollCount() { return pollCount; }
    public void setPollCount(Integer pollCount) { this.pollCount = pollCount; }
    public String getSmsCode() { return smsCode; }
    public void setSmsCode(String smsCode) { this.smsCode = smsCode; }
    public String getSmsContent() { return smsContent; }
    public void setSmsContent(String smsContent) { this.smsContent = smsContent; }
    public String getIgnoredSmsCode() { return ignoredSmsCode; }
    public void setIgnoredSmsCode(String ignoredSmsCode) { this.ignoredSmsCode = ignoredSmsCode; }
    public String getErrorMsg() { return errorMsg; }
    public void setErrorMsg(String errorMsg) { this.errorMsg = errorMsg; }
    public String getErrorCode() { return errorCode; }
    public void setErrorCode(String errorCode) { this.errorCode = errorCode; }
    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
    public String getFinishResult() { return finishResult; }
    public void setFinishResult(String finishResult) { this.finishResult = finishResult; }
    public Integer getFirstSmsSeconds() { return firstSmsSeconds; }
    public void setFirstSmsSeconds(Integer firstSmsSeconds) { this.firstSmsSeconds = firstSmsSeconds; }
    public LocalDateTime getRentExpiresAt() { return rentExpiresAt; }
    public void setRentExpiresAt(LocalDateTime rentExpiresAt) { this.rentExpiresAt = rentExpiresAt; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(LocalDateTime startedAt) { this.startedAt = startedAt; }
    public LocalDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(LocalDateTime finishedAt) { this.finishedAt = finishedAt; }
}
