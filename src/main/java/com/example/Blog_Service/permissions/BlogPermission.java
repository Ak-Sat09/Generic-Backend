package com.example.Blog_Service.permissions;

import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One person invited to edit one story. The invite link's token is kept only as a SHA-256 hash.
 * Records are kept after they end, so the owner can see who declined or was removed.
 */
@Data
@NoArgsConstructor
@Document(collection = "blog_permissions")
public class BlogPermission {

    public enum Role { EDITOR, VIEWER }

    /**
     * PENDING: old-style invite waiting for the person to accept. ACCEPTED: has access.
     * REQUESTED: a reader asked to edit and waits for the author. DECLINED, REVOKED: ended.
     */
    public enum Status { PENDING, ACCEPTED, REQUESTED, DECLINED, REVOKED }

    @Id
    private String id;
    @Indexed
    private String blogId;
    /** Lower case. The invite can only be accepted by an account with this email. */
    @Indexed
    private String email;
    /** The account, once known (accepted invite or edit request). Access itself is matched by email. */
    @Indexed
    private Long userId;
    private Role role;
    private Status status;
    /** The author who added this person; null for an edit request. */
    private Long invitedBy;
    @Indexed(unique = true, sparse = true)
    private String tokenHash;
    private Instant expiresAt;
    private Instant createdAt;
    private Instant respondedAt;
}
