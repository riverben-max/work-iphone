package org.xxg.backend.backend.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;

public class SmsAttempt {
    private Long id;

    @JsonProperty("binding_id")
    private Long bindingId;

    private String status;

    @JsonProperty("poll_count")
    private Integer pollCount;

    @JsonProperty("sms_content")
    private String smsContent;

    @JsonProperty("error_msg")
    private String errorMsg;

    @JsonProperty("ip_address")
    private String ipAddress;

    @JsonProperty("release_result")
    private String releaseResult;

    @JsonProperty("started_at")
    private LocalDateTime startedAt;

    @JsonProperty("finished_at")
    private LocalDateTime finishedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getBindingId() { return bindingId; }
    public void setBindingId(Long bindingId) { this.bindingId = bindingId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getPollCount() { return pollCount; }
    public void setPollCount(Integer pollCount) { this.pollCount = pollCount; }
    public String getSmsContent() { return smsContent; }
    public void setSmsContent(String smsContent) { this.smsContent = smsContent; }
    public String getErrorMsg() { return errorMsg; }
    public void setErrorMsg(String errorMsg) { this.errorMsg = errorMsg; }
    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
    public String getReleaseResult() { return releaseResult; }
    public void setReleaseResult(String releaseResult) { this.releaseResult = releaseResult; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(LocalDateTime startedAt) { this.startedAt = startedAt; }
    public LocalDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(LocalDateTime finishedAt) { this.finishedAt = finishedAt; }
}
