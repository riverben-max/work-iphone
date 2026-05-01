package org.xxg.backend.backend.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;

public class PhoneCardBinding {
    private Long id;

    @JsonProperty("card_id")
    private Long cardId;

    @JsonProperty("phone_number_id")
    private Long phoneNumberId;

    @JsonProperty("token_hash")
    private String tokenHash;

    @JsonProperty("token_suffix")
    private String tokenSuffix;

    private String status;

    @JsonProperty("current_attempt_id")
    private Long currentAttemptId;

    @JsonProperty("expires_at")
    private LocalDateTime expiresAt;

    @JsonProperty("membership_days")
    private Integer membershipDays;

    @JsonProperty("success_count")
    private Integer successCount;

    @JsonProperty("max_success_count")
    private Integer maxSuccessCount;

    @JsonProperty("revoked_at")
    private LocalDateTime revokedAt;

    @JsonProperty("used_at")
    private LocalDateTime usedAt;

    @JsonProperty("created_at")
    private LocalDateTime createdAt;

    @JsonProperty("updated_at")
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCardId() { return cardId; }
    public void setCardId(Long cardId) { this.cardId = cardId; }
    public Long getPhoneNumberId() { return phoneNumberId; }
    public void setPhoneNumberId(Long phoneNumberId) { this.phoneNumberId = phoneNumberId; }
    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
    public String getTokenSuffix() { return tokenSuffix; }
    public void setTokenSuffix(String tokenSuffix) { this.tokenSuffix = tokenSuffix; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getCurrentAttemptId() { return currentAttemptId; }
    public void setCurrentAttemptId(Long currentAttemptId) { this.currentAttemptId = currentAttemptId; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    public Integer getMembershipDays() { return membershipDays; }
    public void setMembershipDays(Integer membershipDays) { this.membershipDays = membershipDays; }
    public Integer getSuccessCount() { return successCount; }
    public void setSuccessCount(Integer successCount) { this.successCount = successCount; }
    public Integer getMaxSuccessCount() { return maxSuccessCount; }
    public void setMaxSuccessCount(Integer maxSuccessCount) { this.maxSuccessCount = maxSuccessCount; }
    public LocalDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(LocalDateTime revokedAt) { this.revokedAt = revokedAt; }
    public LocalDateTime getUsedAt() { return usedAt; }
    public void setUsedAt(LocalDateTime usedAt) { this.usedAt = usedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
