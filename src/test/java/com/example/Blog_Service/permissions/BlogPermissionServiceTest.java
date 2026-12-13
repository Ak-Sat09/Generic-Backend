package com.example.Blog_Service.permissions;

import com.example.Blog_Service.entity.Blog;
import com.example.Blog_Service.permissions.BlogPermission.Status;
import com.example.Blog_Service.repo.BlogRepo;
import com.example.userservice.account.AccountLinkService;
import com.example.userservice.notify.AccountMailer;
import com.example.userservice.user.User;
import com.example.userservice.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BlogPermissionServiceTest {

    private static final long OWNER = 42L;
    private static final long PRIYA = 7L;
    private static final long STRANGER = 8L;

    private final List<BlogPermission> rows = new ArrayList<>();
    private final BlogPermissionRepo permissions = fakeRepo(rows);
    private final BlogRepo blogs = mock(BlogRepo.class);
    private final UserRepository users = mock(UserRepository.class);
    private final AccountMailer mailer = mock(AccountMailer.class);
    private final AccountLinkService links = mock(AccountLinkService.class);
    private final MovableClock clock = new MovableClock(Instant.parse("2026-12-13T10:00:00Z"));
    private final BlogPermissionService service = new BlogPermissionService(permissions, blogs, users, mailer, links, clock);
    private Blog blog;

    @BeforeEach
    void setUp() {
        blog = new Blog();
        blog.setId("b1");
        blog.setTitle("Learn OS - Part 3");
        blog.setAuthorId(OWNER);
        when(blogs.findById("b1")).thenReturn(Optional.of(blog));
        when(blogs.findAllById(any())).thenReturn(List.of(blog));
        user(OWNER, "Anmol", "anmol@example.com");
        user(PRIYA, "Priya", "priya@example.com");
        user(STRANGER, "Sam", "sam@example.com");
        when(links.origin(any())).thenReturn("https://chronicle09.vercel.app");
    }

    @Test
    void acceptedInviteLetsThatPersonEdit() {
        String token = inviteAndGetToken("Priya@Example.com");
        assertThat(service.canEdit(blog, PRIYA)).isFalse();

        assertThat(service.invitation(token).status()).isEqualTo("PENDING");
        service.accept(token, PRIYA);

        assertThat(service.canEdit(blog, PRIYA)).isTrue();
        assertThat(service.canEdit(blog, STRANGER)).isFalse();
        assertThat(service.sharedWith(PRIYA)).extracting("title").containsExactly("Learn OS - Part 3");
        assertThat(service.people("b1", OWNER)).extracting("status").containsExactly("ACCEPTED");
    }

    @Test
    void aForwardedLinkDoesNotWorkForAnotherAccount() {
        String token = inviteAndGetToken("priya@example.com");

        assertStatus(() -> service.accept(token, STRANGER), HttpStatus.FORBIDDEN);
        assertThat(service.canEdit(blog, STRANGER)).isFalse();
        assertThat(service.invitation(token).status()).isEqualTo("PENDING");
    }

    @Test
    void declineIsFinalAndTheOwnerSeesIt() {
        String token = inviteAndGetToken("priya@example.com");

        service.decline(token);

        assertThat(service.people("b1", OWNER)).extracting("status").containsExactly("DECLINED");
        assertStatus(() -> service.accept(token, PRIYA), HttpStatus.NOT_FOUND);
    }

    @Test
    void invitesExpireAfterSevenDays() {
        String token = inviteAndGetToken("priya@example.com");
        clock.now = clock.now.plus(Duration.ofDays(8));

        assertThat(service.invitation(token).status()).isEqualTo("EXPIRED");
        assertStatus(() -> service.accept(token, PRIYA), HttpStatus.GONE);
    }

    @Test
    void removingAccessTakesEffectImmediately() {
        String token = inviteAndGetToken("priya@example.com");
        service.accept(token, PRIYA);
        String id = rows.get(0).getId();

        service.revoke("b1", OWNER, id);

        assertThat(service.canEdit(blog, PRIYA)).isFalse();
    }

    @Test
    void onlyTheOwnerManagesPeople() {
        assertStatus(() -> service.invite("b1", STRANGER, "x@example.com", null), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.people("b1", PRIYA), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.invite("b1", OWNER, "anmol@example.com", null), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.invite("b1", OWNER, "not-an-email", null), HttpStatus.BAD_REQUEST);
    }

    @Test
    void cannotInviteSomeoneWhoAlreadyHasAccess() {
        service.accept(inviteAndGetToken("priya@example.com"), PRIYA);

        assertStatus(() -> service.invite("b1", OWNER, "priya@example.com", null), HttpStatus.CONFLICT);
    }

    @Test
    void invitingAgainReplacesTheOldLink() {
        String first = inviteAndGetToken("priya@example.com");
        String second = inviteAndGetToken("priya@example.com");

        assertThat(rows).hasSize(1);
        assertStatus(() -> service.accept(first, PRIYA), HttpStatus.NOT_FOUND);
        service.accept(second, PRIYA);
        assertThat(service.canEdit(blog, PRIYA)).isTrue();
    }

    @Test
    void dailyInviteLimit() {
        for (int i = 0; i < BlogPermissionService.DAILY_INVITES_PER_OWNER; i++) {
            service.invite("b1", OWNER, "person" + i + "@example.com", null);
        }

        assertStatus(() -> service.invite("b1", OWNER, "one-more@example.com", null), HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void ownerAlwaysEditsAndAccessReportsIt() {
        assertThat(service.canEdit(blog, OWNER)).isTrue();
        assertThat(service.access("b1", OWNER)).isEqualTo(new BlogPermissionService.Access(true, true));
        assertThat(service.access("b1", null)).isEqualTo(new BlogPermissionService.Access(false, false));
        assertThat(BlogPermissionService.maskEmail("priya@example.com")).isEqualTo("pr***@example.com");
    }

    private String inviteAndGetToken(String email) {
        org.mockito.Mockito.clearInvocations(mailer);
        service.invite("b1", OWNER, email, "https://chronicle09.vercel.app");
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(mailer).sendEditInvite(eq(email.trim().toLowerCase()), eq("Anmol"), eq("Learn OS - Part 3"), link.capture());
        assertThat(link.getValue()).startsWith("https://chronicle09.vercel.app/invites/");
        return link.getValue().substring(link.getValue().lastIndexOf('/') + 1);
    }

    private void user(long id, String name, String email) {
        User user = new User(id, name, email, "hash", Instant.EPOCH);
        when(users.findById(id)).thenReturn(Optional.of(user));
    }

    private static void assertStatus(Runnable call, HttpStatus status) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(PermissionException.class, e -> assertThat(e.getStatus()).isEqualTo(status));
    }

    @SuppressWarnings("unchecked")
    private static BlogPermissionRepo fakeRepo(List<BlogPermission> rows) {
        return (BlogPermissionRepo) Proxy.newProxyInstance(BlogPermissionRepo.class.getClassLoader(), new Class<?>[]{BlogPermissionRepo.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "save" -> {
                        BlogPermission p = (BlogPermission) args[0];
                        if (p.getId() == null) {
                            p.setId(UUID.randomUUID().toString());
                            rows.add(p);
                        }
                        yield p;
                    }
                    case "findById" -> rows.stream().filter(p -> p.getId().equals(args[0])).findFirst();
                    case "findByTokenHash" -> rows.stream().filter(p -> Objects.equals(p.getTokenHash(), args[0])).findFirst();
                    case "findByBlogIdOrderByCreatedAtDesc" -> rows.stream().filter(p -> p.getBlogId().equals(args[0]))
                            .sorted(Comparator.comparing(BlogPermission::getCreatedAt).reversed()).toList();
                    case "findFirstByBlogIdAndEmailAndStatusIn" -> rows.stream().filter(p -> p.getBlogId().equals(args[0])
                            && p.getEmail().equals(args[1]) && ((Collection<Status>) args[2]).contains(p.getStatus())).findFirst();
                    case "existsByBlogIdAndUserIdAndStatus" -> rows.stream().anyMatch(p -> p.getBlogId().equals(args[0])
                            && Objects.equals(p.getUserId(), args[1]) && p.getStatus() == args[2]);
                    case "findByUserIdAndStatus" -> rows.stream().filter(p -> Objects.equals(p.getUserId(), args[0]) && p.getStatus() == args[1]).toList();
                    case "toString" -> "fakeRepo";
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    static final class MovableClock extends Clock {
        Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
