package com.example.Blog_Service.permissions;

import com.example.Blog_Service.entity.Blog;
import com.example.Blog_Service.permissions.BlogPermission.Status;
import com.example.Blog_Service.repo.BlogRepo;
import com.example.userservice.account.AccountLinkService;
import com.example.userservice.common.SecureTokens;
import com.example.userservice.common.UserServiceException;
import com.example.userservice.notify.AccountMailer;
import com.example.userservice.user.User;
import com.example.userservice.user.UserRepository;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * Who may edit a story: its author, plus people the author invited by email who accepted.
 * Works like sharing in Google Docs: invite, accept or decline, resend, remove.
 */
@Service
public class BlogPermissionService {

    private static final Logger log = LoggerFactory.getLogger(BlogPermissionService.class);
    static final Duration INVITE_TTL = Duration.ofDays(7);
    static final int DAILY_INVITES_PER_OWNER = 20;
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final BlogPermissionRepo permissions;
    private final BlogRepo blogs;
    private final UserRepository users;
    private final AccountMailer mailer;
    private final AccountLinkService links;
    private final Clock clock;
    private final Cache<String, AtomicInteger> invitesToday =
            CacheBuilder.newBuilder().expireAfterWrite(1, TimeUnit.DAYS).maximumSize(10_000).build();

    @Autowired
    BlogPermissionService(BlogPermissionRepo permissions, BlogRepo blogs, UserRepository users, AccountMailer mailer,
                          AccountLinkService links) {
        this(permissions, blogs, users, mailer, links, Clock.systemUTC());
    }

    BlogPermissionService(BlogPermissionRepo permissions, BlogRepo blogs, UserRepository users, AccountMailer mailer,
                          AccountLinkService links, Clock clock) {
        this.permissions = permissions;
        this.blogs = blogs;
        this.users = users;
        this.mailer = mailer;
        this.links = links;
        this.clock = clock;
    }

    /** The author, or someone whose editor invite was accepted and not removed. */
    public boolean canEdit(Blog blog, Long userId) {
        return userId != null && (userId.equals(blog.getAuthorId())
                || permissions.existsByBlogIdAndUserIdAndStatus(blog.getId(), userId, Status.ACCEPTED));
    }

    public Access access(String blogId, Long userId) {
        Blog blog = blog(blogId);
        boolean owner = userId != null && userId.equals(blog.getAuthorId());
        return new Access(owner, owner || canEdit(blog, userId));
    }

    public PersonView invite(String blogId, Long ownerId, String rawEmail, String appUrl) {
        Blog blog = ownedBy(blogId, ownerId);
        String email = normalizeEmail(rawEmail);
        User owner = users.findById(ownerId).orElseThrow(() -> new PermissionException(HttpStatus.UNAUTHORIZED, "Please log in again"));
        if (email.equalsIgnoreCase(Objects.toString(owner.getEmail(), ""))) {
            throw new PermissionException(HttpStatus.BAD_REQUEST, "You already own this story");
        }
        Optional<BlogPermission> current = permissions.findFirstByBlogIdAndEmailAndStatusIn(blogId, email,
                EnumSet.of(Status.PENDING, Status.ACCEPTED));
        if (current.filter(p -> p.getStatus() == Status.ACCEPTED).isPresent()) {
            throw new PermissionException(HttpStatus.CONFLICT, email + " can already edit this story");
        }
        countInvite(ownerId);
        BlogPermission permission = current.orElseGet(BlogPermission::new);
        if (permission.getId() == null) {
            permission.setBlogId(blogId);
            permission.setEmail(email);
            permission.setRole(BlogPermission.Role.EDITOR);
            permission.setInvitedBy(ownerId);
        }
        return send(permission, blog, owner, appUrl);
    }

    /** Sends the invite again with a fresh link (pending, declined or expired invites). */
    public PersonView resend(String blogId, Long ownerId, String permissionId, String appUrl) {
        Blog blog = ownedBy(blogId, ownerId);
        BlogPermission permission = inBlog(blogId, permissionId);
        if (permission.getStatus() == Status.ACCEPTED) {
            throw new PermissionException(HttpStatus.CONFLICT, permission.getEmail() + " can already edit this story");
        }
        countInvite(ownerId);
        User owner = users.findById(ownerId).orElseThrow(() -> new PermissionException(HttpStatus.UNAUTHORIZED, "Please log in again"));
        return send(permission, blog, owner, appUrl);
    }

    /** Takes access away, or cancels a pending invite. Takes effect immediately. */
    public PersonView revoke(String blogId, Long ownerId, String permissionId) {
        ownedBy(blogId, ownerId);
        BlogPermission permission = inBlog(blogId, permissionId);
        permission.setStatus(Status.REVOKED);
        permission.setTokenHash(null);
        permission.setRespondedAt(clock.instant());
        return view(permissions.save(permission), clock.instant());
    }

    public List<PersonView> people(String blogId, Long ownerId) {
        ownedBy(blogId, ownerId);
        Instant now = clock.instant();
        return permissions.findByBlogIdOrderByCreatedAtDesc(blogId).stream().map(p -> view(p, now)).toList();
    }

    /** What the invite page shows. Only someone holding the link's token gets here. */
    public InviteView invitation(String rawToken) {
        BlogPermission permission = byToken(rawToken);
        Blog blog = blogs.findById(permission.getBlogId())
                .orElseThrow(() -> new PermissionException(HttpStatus.NOT_FOUND, "This story no longer exists"));
        String inviter = users.findById(permission.getInvitedBy()).map(User::getName).orElse("Someone");
        return new InviteView(blog.getId(), blog.getTitle(), inviter, maskEmail(permission.getEmail()),
                effectiveStatus(permission, clock.instant()), permission.getRole().name());
    }

    /** Only the account with the invited email may accept, so a forwarded link is useless to others. */
    public InviteView accept(String rawToken, Long userId) {
        BlogPermission permission = usable(rawToken);
        User user = users.findById(userId).orElseThrow(() -> new PermissionException(HttpStatus.UNAUTHORIZED, "Please log in again"));
        if (user.getEmail() == null || !user.getEmail().equalsIgnoreCase(permission.getEmail())) {
            throw new PermissionException(HttpStatus.FORBIDDEN,
                    "This invite was sent to " + maskEmail(permission.getEmail()) + ". Log in with that email to accept it.");
        }
        permission.setStatus(Status.ACCEPTED);
        permission.setUserId(userId);
        permission.setTokenHash(null);
        permission.setRespondedAt(clock.instant());
        permissions.save(permission);
        log.info("User {} accepted edit access to blog {}", userId, permission.getBlogId());
        return invitationFor(permission);
    }

    /** Anyone holding the link may decline; no login needed. */
    public InviteView decline(String rawToken) {
        BlogPermission permission = usable(rawToken);
        permission.setStatus(Status.DECLINED);
        permission.setTokenHash(null);
        permission.setRespondedAt(clock.instant());
        permissions.save(permission);
        return invitationFor(permission);
    }

    public List<SharedStory> sharedWith(Long userId) {
        List<BlogPermission> accepted = permissions.findByUserIdAndStatus(userId, Status.ACCEPTED);
        Map<String, Blog> byId = blogs.findAllById(accepted.stream().map(BlogPermission::getBlogId).toList()).stream()
                .collect(Collectors.toMap(Blog::getId, b -> b));
        return accepted.stream()
                .filter(p -> byId.containsKey(p.getBlogId()))
                .map(p -> new SharedStory(p.getBlogId(), byId.get(p.getBlogId()).getTitle(), p.getRole().name(), p.getRespondedAt()))
                .toList();
    }

    private PersonView send(BlogPermission permission, Blog blog, User owner, String appUrl) {
        Instant now = clock.instant();
        String raw = SecureTokens.random();
        permission.setTokenHash(SecureTokens.sha256(raw));
        permission.setStatus(Status.PENDING);
        permission.setUserId(null);
        permission.setRespondedAt(null);
        permission.setCreatedAt(now);
        permission.setExpiresAt(now.plus(INVITE_TTL));
        BlogPermission saved = permissions.save(permission);
        try {
            mailer.sendEditInvite(saved.getEmail(), owner.getName(), blog.getTitle(), links.origin(appUrl) + "/invites/" + raw);
        } catch (UserServiceException e) {
            throw new PermissionException(HttpStatus.SERVICE_UNAVAILABLE, "Invite saved, but the email could not be sent. Try Resend in a minute.");
        }
        return view(saved, now);
    }

    private InviteView invitationFor(BlogPermission permission) {
        Blog blog = blogs.findById(permission.getBlogId()).orElse(null);
        String inviter = users.findById(permission.getInvitedBy()).map(User::getName).orElse("Someone");
        return new InviteView(permission.getBlogId(), blog == null ? "" : blog.getTitle(), inviter,
                maskEmail(permission.getEmail()), permission.getStatus().name(), permission.getRole().name());
    }

    private BlogPermission usable(String rawToken) {
        BlogPermission permission = byToken(rawToken);
        if (!"PENDING".equals(effectiveStatus(permission, clock.instant()))) {
            throw new PermissionException(HttpStatus.GONE, "This invite has expired or was cancelled. Ask the author to send a new one.");
        }
        return permission;
    }

    private BlogPermission byToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 200) {
            throw new PermissionException(HttpStatus.NOT_FOUND, "This invite link is not valid");
        }
        return permissions.findByTokenHash(SecureTokens.sha256(rawToken))
                .orElseThrow(() -> new PermissionException(HttpStatus.NOT_FOUND, "This invite link is not valid, or was already used"));
    }

    private Blog blog(String blogId) {
        return blogs.findById(blogId).orElseThrow(() -> new PermissionException(HttpStatus.NOT_FOUND, "Story not found"));
    }

    private Blog ownedBy(String blogId, Long userId) {
        Blog blog = blog(blogId);
        if (userId == null || !userId.equals(blog.getAuthorId())) {
            throw new PermissionException(HttpStatus.FORBIDDEN, "Only the author can manage who edits this story");
        }
        return blog;
    }

    private BlogPermission inBlog(String blogId, String permissionId) {
        return permissions.findById(permissionId)
                .filter(p -> p.getBlogId().equals(blogId))
                .orElseThrow(() -> new PermissionException(HttpStatus.NOT_FOUND, "Person not found on this story"));
    }

    private void countInvite(Long ownerId) {
        String key = ownerId + ":" + LocalDate.now(clock.withZone(INDIA));
        AtomicInteger count = invitesToday.asMap().computeIfAbsent(key, k -> new AtomicInteger());
        if (count.incrementAndGet() > DAILY_INVITES_PER_OWNER) {
            throw new PermissionException(HttpStatus.TOO_MANY_REQUESTS, "You can send up to " + DAILY_INVITES_PER_OWNER + " invites a day");
        }
    }

    private PersonView view(BlogPermission p, Instant now) {
        String name = p.getUserId() == null ? null : users.findById(p.getUserId()).map(User::getName).orElse(null);
        return new PersonView(p.getId(), p.getEmail(), name, p.getRole().name(), effectiveStatus(p, now), p.getCreatedAt(), p.getRespondedAt());
    }

    /** A pending invite past its date shows as EXPIRED. */
    static String effectiveStatus(BlogPermission p, Instant now) {
        if (p.getStatus() == Status.PENDING && p.getExpiresAt() != null && !p.getExpiresAt().isAfter(now)) {
            return "EXPIRED";
        }
        return p.getStatus().name();
    }

    static String normalizeEmail(String raw) {
        String email = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (email.length() > 254 || !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}")) {
            throw new PermissionException(HttpStatus.BAD_REQUEST, "Enter a valid email address");
        }
        return email;
    }

    /** an***@gmail.com */
    static String maskEmail(String email) {
        int at = email.indexOf('@');
        return email.substring(0, Math.min(2, Math.max(at, 0))) + "***" + email.substring(Math.max(at, 0));
    }

    public record Access(boolean owner, boolean canEdit) {
    }

    public record PersonView(String id, String email, String name, String role, String status, Instant invitedAt, Instant respondedAt) {
    }

    public record InviteView(String blogId, String storyTitle, String invitedBy, String email, String status, String role) {
    }

    public record SharedStory(String blogId, String title, String role, Instant since) {
    }
}
