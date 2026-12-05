package io.projectpulse.backend.admin.dto;

import java.time.Instant;

public class AdminOrgResponse {
    private Long id;
    private String name;
    private String slug;
    private String description;
    private String status;
    private Long ownerId;
    private String ownerEmail;
    private String ownerName;
    private long memberCount;
    private Instant createdAt;

    public AdminOrgResponse() {}

    public AdminOrgResponse(Long id, String name, String slug, String description, String status,
                            Long ownerId, String ownerEmail, String ownerName, long memberCount, Instant createdAt) {
        this.id = id;
        this.name = name;
        this.slug = slug;
        this.description = description;
        this.status = status;
        this.ownerId = ownerId;
        this.ownerEmail = ownerEmail;
        this.ownerName = ownerName;
        this.memberCount = memberCount;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getSlug() { return slug; }
    public String getDescription() { return description; }
    public String getStatus() { return status; }
    public Long getOwnerId() { return ownerId; }
    public String getOwnerEmail() { return ownerEmail; }
    public String getOwnerName() { return ownerName; }
    public long getMemberCount() { return memberCount; }
    public Instant getCreatedAt() { return createdAt; }
}

