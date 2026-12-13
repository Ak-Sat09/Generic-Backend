package com.example.Blog_Service.permissions;

import com.example.Blog_Service.entity.Blog;
import com.example.Blog_Service.permissions.BlogPermission.Role;
import com.example.Blog_Service.permissions.BlogPermission.Status;
import com.example.Blog_Service.repo.BlogRepo;
import com.example.userservice.account.AccountLinkService;
import com.example.userservice.common.SecureTokens;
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
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Who may read and edit a story, like sharing in Google Docs.
 * <ul>
 *   <li>The author can always read and edit.</li>
 *   <li>People the author adds by email get access straight away (editor or viewer), matched by email,
 *       so they can register later with that email.</li>
 *   <li>If the post allows it, a reader can ask to edit; the author approves or declines.</li>
 *   <li>A private post can be read only by the author and the people added.</li>
 * </ul>
 */
@Service
public class BlogPermissionService {

    private static final Logger log = LoggerFactory.getLogger(BlogPermissionService.class);
    static final Duration INVITE_TTL = Duration.ofDays(7);
    static final int DAILY_INVITES_PER_OWNER = 50;
    static final int DAILY_REQUESTS_PER_USER = 10;
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Set<Status> ACTIVE = EnumSet.of(Status.PENDING, Status.ACCEPTED, Status.REQUESTED);

    private final BlogPermissionRepo permissions;
    private final BlogRepo blogs;
    private final UserRepository users;
    private final AccountMailer mailer;
    private final AccountLinkService links;
    private final Clock clock;
    private final Cache<String, AtomicInteger> dailyCounts =
            CacheBuilder.newBuilder().expireAfterWrite(1, TimeUnit.DAYS).maximumSize(20_000).build();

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

    // ── checks ──────────────────────────────────────────────────────────────

    /** The author always; others only with an editor grant, and never when the post is set to "only me". */
    public boolean canEdit(Blog blog, Long userId) {
        if (userId == null) return false;
        if (userId.equals(blog.getAuthorId())) return true;
        if (Blog.policyOf(blog) == Blog.EditPolicy.ONLY_ME) return false;
        return hasGrant(blog.getId(), userId, EnumSet.of(Role.EDITOR));
    }

    public boolean canView(Blog blog, Long userId) {
        if (!Blog.isPrivate(blog)) return true;
        if (userId == null) return false;
        return userId.equals(blog.getAuthorId()) || hasGrant(blog.getId(), userId, EnumSet.allOf(Role.class));
    }

    /** Filters a list down to what this visitor may read (one lookup for all private posts). */
    public List<Blog> visibleTo(List<Blog> all, Long userId) {
        if (all.stream().noneMatch(Blog::isPrivate)) return all;
        Set<String> granted = userId == null ? Set.of()
                : emailOf(userId).map(e -> permissions.findByEmailAndStatus(e, Status.ACCEPTED).stream()
                .map(BlogPermission::getBlogId).collect(Collectors.toSet())).orElse(Set.of());
        return all.stream()
                .filter(b -> !Blog.isPrivate(b) || Objects.equals(userId, b.getAuthorId()) || granted.contains(b.getId()))
                .toList();
    }

    /** Everything the story page needs to decide which buttons to show. */
    public Access access(String blogId, Long userId) {
        Blog blog = blog(blogId);
        if (!canView(blog, userId)) {
            throw new PermissionException(HttpStatus.NOT_FOUND, "Story not found");
        }
        boolean owner = userId != null && userId.equals(blog.getAuthorId());
        boolean canEdit = canEdit(blog, userId);
        boolean requested = !canEdit && userId != null && emailOf(userId)
                .map(e -> permissions.findByBlogIdAndEmailAndStatusIn(blogId, e, EnumSet.of(Status.REQUESTED)).size() > 0)
                .orElse(false);
        boolean canRequest = !canEdit && !requested && Blog.policyOf(blog) == Blog.EditPolicy.ANYONE_CAN_REQUEST;
        return new Access(owner, canEdit, canRequest, requested,
                Blog.isPrivate(blog) ? "PRIVATE" : "PUBLIC", Blog.policyOf(blog).name());
    }

    // ── author: settings and people ─────────────────────────────────────────

    public Access updateSettings(String blogId, Long ownerId, Blog.Visibility visibility, Blog.EditPolicy policy) {
        Blog blog = ownedBy(blogId, ownerId);
        if (visibility != null) blog.setVisibility(visibility);
        if (policy != null) blog.setEditPolicy(policy);
        blogs.save(blog);
        return access(blogId, ownerId);
    }

    /** Adds someone straight away (no accept step) and emails them. Adding again changes their role. */
    public PersonView grant(String blogId, Long ownerId, String rawEmail, Role role, String appUrl) {
        Blog blog = ownedBy(blogId, ownerId);
        User owner = user(ownerId);
        countDaily("grant:" + ownerId, DAILY_INVITES_PER_OWNER, "You can add up to " + DAILY_INVITES_PER_OWNER + " people a day");
        BlogPermission saved = grantTo(blog, owner, normalizeEmail(rawEmail), role == null ? Role.EDITOR : role, appUrl);
        return view(saved, clock.instant());
    }

    /**
     * Gives access to the editors and viewers listed when the post was created. Bad emails were already
     * rejected by {@link #checkEmails}; a failed email send is logged and does not undo the post.
     */
    public void grantOnCreate(Blog blog, Collection<String> editors, Collection<String> viewers, String appUrl) {
        Map<String, Role> people = new LinkedHashMap<>();
        checkEmails(viewers).forEach(e -> people.put(e, Role.VIEWER));
        checkEmails(editors).forEach(e -> people.put(e, Role.EDITOR));
        if (people.isEmpty()) return;
        User owner = user(blog.getAuthorId());
        people.forEach((email, role) -> {
            if (!email.equalsIgnoreCase(Objects.toString(owner.getEmail(), ""))) {
                grantTo(blog, owner, email, role, appUrl);
            }
        });
    }

    /** Normalizes a list of emails, rejecting the whole list if any is not an email. */
    public List<String> checkEmails(Collection<String> raw) {
        return raw == null ? List.of() : raw.stream().filter(Objects::nonNull).filter(s -> !s.isBlank())
                .map(BlogPermissionService::normalizeEmail).distinct().toList();
    }

    public PersonView revoke(String blogId, Long ownerId, String permissionId) {
        ownedBy(blogId, ownerId);
        BlogPermission permission = inBlog(blogId, permissionId);
        close(permission, Status.REVOKED);
        return view(permission, clock.instant());
    }

    public List<PersonView> people(String blogId, Long ownerId) {
        ownedBy(blogId, ownerId);
        Instant now = clock.instant();
        return permissions.findByBlogIdOrderByCreatedAtDesc(blogId).stream().map(p -> view(p, now)).toList();
    }

    /** Used when the story itself is deleted. */
    public void deleteAllFor(String blogId) {
        permissions.deleteByBlogId(blogId);
    }

    // ── readers: ask to edit ────────────────────────────────────────────────

    public PersonView requestEdit(String blogId, Long userId, String appUrl) {
        Blog blog = blog(blogId);
        if (!canView(blog, userId)) throw new PermissionException(HttpStatus.NOT_FOUND, "Story not found");
        if (canEdit(blog, userId)) throw new PermissionException(HttpStatus.CONFLICT, "You can already edit this story");
        if (Blog.policyOf(blog) != Blog.EditPolicy.ANYONE_CAN_REQUEST) {
            throw new PermissionException(HttpStatus.FORBIDDEN, "The author is not taking edit requests for this story");
        }
        User requester = user(userId);
        if (requester.getEmail() == null) {
            throw new PermissionException(HttpStatus.BAD_REQUEST, "Add an email to your account to ask for edit access");
        }
        String email = requester.getEmail().toLowerCase(Locale.ROOT);
        if (!permissions.findByBlogIdAndEmailAndStatusIn(blogId, email, EnumSet.of(Status.REQUESTED)).isEmpty()) {
            throw new PermissionException(HttpStatus.CONFLICT, "You already asked. The author will get back to you.");
        }
        countDaily("request:" + userId, DAILY_REQUESTS_PER_USER, "You can send up to " + DAILY_REQUESTS_PER_USER + " edit requests a day");

        Instant now = clock.instant();
        String raw = SecureTokens.random();
        BlogPermission request = new BlogPermission();
        request.setBlogId(blogId);
        request.setEmail(email);
        request.setUserId(userId);
        request.setRole(Role.EDITOR);
        request.setStatus(Status.REQUESTED);
        request.setTokenHash(SecureTokens.sha256(raw));
        request.setCreatedAt(now);
        BlogPermission saved = permissions.save(request);

        User owner = users.findById(blog.getAuthorId()).orElse(null);
        if (owner != null && owner.getEmail() != null) {
            quietly(m -> m.sendEditRequest(owner.getEmail(), requester.getName(), email, blog.getTitle(),
                    links.origin(appUrl) + "/requests/" + raw));
        }
        log.info("User {} asked to edit blog {}", userId, blogId);
        return view(saved, now);
    }

    /** What the author's approve page shows. Only the author can open it, even with the link. */
    public RequestView request(String rawToken, Long ownerId) {
        BlogPermission request = byToken(rawToken);
        Blog blog = ownedBy(request.getBlogId(), ownerId);
        return requestView(request, blog);
    }

    public RequestView answerByToken(String rawToken, Long ownerId, boolean approve, String appUrl) {
        BlogPermission request = byToken(rawToken);
        return answer(request.getBlogId(), ownerId, request, approve, appUrl);
    }

    public RequestView answerById(String blogId, String permissionId, Long ownerId, boolean approve, String appUrl) {
        return answer(blogId, ownerId, inBlog(blogId, permissionId), approve, appUrl);
    }

    // ── old-style invites (sent before direct access existed) ───────────────

    public InviteView invitation(String rawToken) {
        BlogPermission permission = byToken(rawToken);
        Blog blog = blog(permission.getBlogId());
        String inviter = permission.getInvitedBy() == null ? "Someone"
                : users.findById(permission.getInvitedBy()).map(User::getName).orElse("Someone");
        return new InviteView(blog.getId(), blog.getTitle(), inviter, maskEmail(permission.getEmail()),
                effectiveStatus(permission, clock.instant()), permission.getRole().name());
    }

    public InviteView accept(String rawToken, Long userId) {
        BlogPermission permission = pendingInvite(rawToken);
        User user = user(userId);
        if (user.getEmail() == null || !user.getEmail().equalsIgnoreCase(permission.getEmail())) {
            throw new PermissionException(HttpStatus.FORBIDDEN,
                    "This invite was sent to " + maskEmail(permission.getEmail()) + ". Log in with that email to accept it.");
        }
        permission.setUserId(userId);
        close(permission, Status.ACCEPTED);
        return invitation(permission);
    }

    public InviteView decline(String rawToken) {
        BlogPermission permission = pendingInvite(rawToken);
        close(permission, Status.DECLINED);
        return invitation(permission);
    }

    public List<SharedStory> sharedWith(Long userId) {
        String email = emailOf(userId).orElse(null);
        if (email == null) return List.of();
        List<BlogPermission> granted = permissions.findByEmailAndStatus(email, Status.ACCEPTED);
        Map<String, Blog> byId = blogs.findAllById(granted.stream().map(BlogPermission::getBlogId).toList()).stream()
                .collect(Collectors.toMap(Blog::getId, b -> b, (a, b) -> a));
        return granted.stream()
                .filter(p -> byId.containsKey(p.getBlogId()))
                .map(p -> new SharedStory(p.getBlogId(), byId.get(p.getBlogId()).getTitle(), p.getRole().name(), p.getRespondedAt()))
                .toList();
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private BlogPermission grantTo(Blog blog, User owner, String email, Role role, String appUrl) {
        if (email.equalsIgnoreCase(Objects.toString(owner.getEmail(), ""))) {
            throw new PermissionException(HttpStatus.BAD_REQUEST, "You already own this story");
        }
        Instant now = clock.instant();
        List<BlogPermission> current = permissions.findByBlogIdAndEmailAndStatusIn(blog.getId(), email, ACTIVE);
        BlogPermission permission = current.isEmpty() ? new BlogPermission() : current.get(0);
        if (permission.getId() == null) {
            permission.setBlogId(blog.getId());
            permission.setEmail(email);
            permission.setCreatedAt(now);
        }
        permission.setRole(role);
        permission.setInvitedBy(owner.getId());
        permission.setStatus(Status.ACCEPTED);
        permission.setTokenHash(null);
        permission.setExpiresAt(null);
        permission.setRespondedAt(now);
        BlogPermission saved = permissions.save(permission);
        current.stream().skip(1).forEach(p -> close(p, Status.REVOKED));
        quietly(m -> m.sendAccessGranted(email, owner.getName(), blog.getTitle(), role == Role.EDITOR ? "edit" : "read",
                links.origin(appUrl) + "/blogs/" + blog.getId()));
        return saved;
    }

    private RequestView answer(String blogId, Long ownerId, BlogPermission request, boolean approve, String appUrl) {
        Blog blog = ownedBy(blogId, ownerId);
        if (!request.getBlogId().equals(blogId) || request.getStatus() != Status.REQUESTED) {
            throw new PermissionException(HttpStatus.CONFLICT, "This request was already answered");
        }
        if (approve) {
            // replace any viewer access this person had with the new editor access
            permissions.findByBlogIdAndEmailAndStatusIn(blogId, request.getEmail(), EnumSet.of(Status.ACCEPTED))
                    .forEach(p -> close(p, Status.REVOKED));
            request.setInvitedBy(ownerId);
        }
        close(request, approve ? Status.ACCEPTED : Status.DECLINED);
        quietly(m -> m.sendEditRequestAnswered(request.getEmail(), blog.getTitle(), approve,
                links.origin(appUrl) + "/blogs/" + blogId));
        return requestView(request, blog);
    }

    private void close(BlogPermission permission, Status status) {
        permission.setStatus(status);
        permission.setTokenHash(null);
        permission.setRespondedAt(clock.instant());
        permissions.save(permission);
    }

    private boolean hasGrant(String blogId, Long userId, Set<Role> roles) {
        return emailOf(userId).map(e -> permissions.findByBlogIdAndEmailAndStatusIn(blogId, e, EnumSet.of(Status.ACCEPTED))
                .stream().anyMatch(p -> roles.contains(p.getRole()))).orElse(false);
    }

    private Optional<String> emailOf(Long userId) {
        return users.findById(userId).map(User::getEmail).filter(Objects::nonNull).map(e -> e.toLowerCase(Locale.ROOT));
    }

    private void quietly(Consumer<AccountMailer> send) {
        try {
            send.accept(mailer);
        } catch (RuntimeException e) {
            log.warn("Could not send a sharing email: {}", e.getMessage());
        }
    }

    private RequestView requestView(BlogPermission request, Blog blog) {
        String name = request.getUserId() == null ? null : users.findById(request.getUserId()).map(User::getName).orElse(null);
        return new RequestView(request.getId(), blog.getId(), blog.getTitle(), name, request.getEmail(), request.getStatus().name());
    }

    private InviteView invitation(BlogPermission permission) {
        Blog blog = blogs.findById(permission.getBlogId()).orElse(null);
        String inviter = permission.getInvitedBy() == null ? "Someone"
                : users.findById(permission.getInvitedBy()).map(User::getName).orElse("Someone");
        return new InviteView(permission.getBlogId(), blog == null ? "" : blog.getTitle(), inviter,
                maskEmail(permission.getEmail()), permission.getStatus().name(), permission.getRole().name());
    }

    private BlogPermission pendingInvite(String rawToken) {
        BlogPermission permission = byToken(rawToken);
        if (!"PENDING".equals(effectiveStatus(permission, clock.instant()))) {
            throw new PermissionException(HttpStatus.GONE, "This invite has expired or was cancelled. Ask the author to add you again.");
        }
        return permission;
    }

    private BlogPermission byToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 200) {
            throw new PermissionException(HttpStatus.NOT_FOUND, "This link is not valid");
        }
        return permissions.findByTokenHash(SecureTokens.sha256(rawToken))
                .orElseThrow(() -> new PermissionException(HttpStatus.NOT_FOUND, "This link is not valid, or was already used"));
    }

    private Blog blog(String blogId) {
        return blogs.findById(blogId).orElseThrow(() -> new PermissionException(HttpStatus.NOT_FOUND, "Story not found"));
    }

    private User user(Long userId) {
        return users.findById(userId).orElseThrow(() -> new PermissionException(HttpStatus.UNAUTHORIZED, "Please log in again"));
    }

    private Blog ownedBy(String blogId, Long userId) {
        Blog blog = blog(blogId);
        if (userId == null || !userId.equals(blog.getAuthorId())) {
            throw new PermissionException(HttpStatus.FORBIDDEN, "Only the author can do this");
        }
        return blog;
    }

    private BlogPermission inBlog(String blogId, String permissionId) {
        return permissions.findById(permissionId)
                .filter(p -> p.getBlogId().equals(blogId))
                .orElseThrow(() -> new PermissionException(HttpStatus.NOT_FOUND, "Person not found on this story"));
    }

    private void countDaily(String who, int limit, String message) {
        String key = who + ":" + LocalDate.now(clock.withZone(INDIA));
        if (dailyCounts.asMap().computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet() > limit) {
            throw new PermissionException(HttpStatus.TOO_MANY_REQUESTS, message);
        }
    }

    private PersonView view(BlogPermission p, Instant now) {
        String name = p.getUserId() == null ? null : users.findById(p.getUserId()).map(User::getName).orElse(null);
        return new PersonView(p.getId(), p.getEmail(), name, p.getRole().name(), effectiveStatus(p, now), p.getCreatedAt(), p.getRespondedAt());
    }

    /** An old pending invite past its date shows as EXPIRED. */
    static String effectiveStatus(BlogPermission p, Instant now) {
        if (p.getStatus() == Status.PENDING && p.getExpiresAt() != null && !p.getExpiresAt().isAfter(now)) {
            return "EXPIRED";
        }
        return p.getStatus().name();
    }

    static String normalizeEmail(String raw) {
        String email = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (email.length() > 254 || !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}")) {
            throw new PermissionException(HttpStatus.BAD_REQUEST, "Not a valid email address: " + (raw == null ? "" : raw.trim()));
        }
        return email;
    }

    /** an***@gmail.com */
    static String maskEmail(String email) {
        int at = email.indexOf('@');
        return email.substring(0, Math.min(2, Math.max(at, 0))) + "***" + email.substring(Math.max(at, 0));
    }

    public record Access(boolean owner, boolean canEdit, boolean canRequest, boolean requested, String visibility, String editPolicy) {
    }

    public record PersonView(String id, String email, String name, String role, String status, Instant invitedAt, Instant respondedAt) {
    }

    public record RequestView(String id, String blogId, String storyTitle, String requesterName, String requesterEmail, String status) {
    }

    public record InviteView(String blogId, String storyTitle, String invitedBy, String email, String status, String role) {
    }

    public record SharedStory(String blogId, String title, String role, Instant since) {
    }
}
