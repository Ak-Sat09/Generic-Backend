package com.example.Blog_Service.permissions;

import com.example.Blog_Service.entity.Blog;
import com.example.Blog_Service.permissions.BlogPermission.Role;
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
import static org.mockito.Mockito.verify;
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
        when(blogs.save(any(Blog.class))).thenAnswer(call -> call.getArgument(0));
        user(OWNER, "Anmol", "anmol@example.com");
        user(PRIYA, "Priya", "priya@example.com");
        user(STRANGER, "Sam", "sam@example.com");
        when(links.origin(any())).thenReturn("https://chronicle09.vercel.app");
    }

    @Test
    void addedEditorCanEditStraightAwayWithoutAccepting() {
        service.grant("b1", OWNER, "Priya@Example.com", Role.EDITOR, "https://chronicle09.vercel.app");

        assertThat(service.canEdit(blog, PRIYA)).isTrue();
        assertThat(service.canEdit(blog, STRANGER)).isFalse();
        verify(mailer).sendAccessGranted("priya@example.com", "Anmol", "Learn OS - Part 3", "edit", "https://chronicle09.vercel.app/blogs/b1");
        assertThat(service.sharedWith(PRIYA)).extracting("role").containsExactly("EDITOR");
    }

    @Test
    void accessFollowsTheEmailSoPeopleCanRegisterLater() {
        service.grant("b1", OWNER, "newperson@example.com", Role.EDITOR, null);
        assertThat(rows.get(0).getUserId()).isNull();

        user(55L, "New", "newperson@example.com");
        assertThat(service.canEdit(blog, 55L)).isTrue();
    }

    @Test
    void viewerCanReadPrivatePostButNotEdit() {
        blog.setVisibility(Blog.Visibility.PRIVATE);
        assertThat(service.canView(blog, PRIYA)).isFalse();
        assertThat(service.canView(blog, null)).isFalse();
        assertThat(service.canView(blog, OWNER)).isTrue();

        service.grant("b1", OWNER, "priya@example.com", Role.VIEWER, null);

        assertThat(service.canView(blog, PRIYA)).isTrue();
        assertThat(service.canEdit(blog, PRIYA)).isFalse();
        assertThat(service.canView(blog, STRANGER)).isFalse();
        assertStatus(() -> service.access("b1", STRANGER), HttpStatus.NOT_FOUND);
    }

    @Test
    void privatePostsAreHiddenFromTheListForOthers() {
        Blog open = new Blog();
        open.setId("b2");
        open.setAuthorId(OWNER);
        blog.setVisibility(Blog.Visibility.PRIVATE);

        assertThat(service.visibleTo(List.of(blog, open), null)).containsExactly(open);
        assertThat(service.visibleTo(List.of(blog, open), OWNER)).containsExactly(blog, open);
        service.grant("b1", OWNER, "priya@example.com", Role.VIEWER, null);
        assertThat(service.visibleTo(List.of(blog, open), PRIYA)).containsExactly(blog, open);
        assertThat(service.visibleTo(List.of(blog, open), STRANGER)).containsExactly(open);
    }

    @Test
    void onlyMeBlocksEvenAddedEditors() {
        service.grant("b1", OWNER, "priya@example.com", Role.EDITOR, null);
        service.updateSettings("b1", OWNER, null, Blog.EditPolicy.ONLY_ME);

        assertThat(service.canEdit(blog, PRIYA)).isFalse();
        assertThat(service.canEdit(blog, OWNER)).isTrue();
        assertStatus(() -> service.requestEdit("b1", STRANGER, null), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.updateSettings("b1", PRIYA, Blog.Visibility.PRIVATE, null), HttpStatus.FORBIDDEN);
    }

    @Test
    void requestToEditEmailsTheOwnerWhoApproves() {
        assertThat(service.access("b1", PRIYA).canRequest()).isTrue();

        service.requestEdit("b1", PRIYA, "https://chronicle09.vercel.app");
        String token = ownerLinkToken();

        assertThat(service.canEdit(blog, PRIYA)).isFalse();
        assertThat(service.access("b1", PRIYA).requested()).isTrue();
        assertStatus(() -> service.requestEdit("b1", PRIYA, null), HttpStatus.CONFLICT);

        assertStatus(() -> service.request(token, STRANGER), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.answerByToken(token, PRIYA, true, null), HttpStatus.FORBIDDEN);
        assertThat(service.request(token, OWNER).requesterEmail()).isEqualTo("priya@example.com");

        service.answerByToken(token, OWNER, true, null);

        assertThat(service.canEdit(blog, PRIYA)).isTrue();
        verify(mailer).sendEditRequestAnswered(eq("priya@example.com"), eq("Learn OS - Part 3"), eq(true), anyString());
        assertStatus(() -> service.answerByToken(token, OWNER, false, null), HttpStatus.NOT_FOUND);
    }

    @Test
    void declinedRequestGivesNoAccessAndTheOwnerCanAnswerFromTheDialog() {
        service.requestEdit("b1", PRIYA, null);
        String id = rows.get(0).getId();

        service.answerById("b1", id, OWNER, false, null);

        assertThat(service.canEdit(blog, PRIYA)).isFalse();
        assertThat(service.people("b1", OWNER)).extracting("status").containsExactly("DECLINED");
        assertStatus(() -> service.answerById("b1", id, OWNER, true, null), HttpStatus.CONFLICT);
    }

    @Test
    void cannotRequestAPrivatePostYouCannotSee() {
        blog.setVisibility(Blog.Visibility.PRIVATE);
        assertStatus(() -> service.requestEdit("b1", STRANGER, null), HttpStatus.NOT_FOUND);
    }

    @Test
    void approvingAViewerRequestReplacesViewerWithEditor() {
        service.grant("b1", OWNER, "priya@example.com", Role.VIEWER, null);
        service.requestEdit("b1", PRIYA, null);
        String requestId = rows.get(1).getId();

        service.answerById("b1", requestId, OWNER, true, null);

        assertThat(service.canEdit(blog, PRIYA)).isTrue();
        assertThat(rows.stream().filter(p -> p.getStatus() == Status.ACCEPTED)).hasSize(1);
    }

    @Test
    void removingAccessTakesEffectImmediately() {
        service.grant("b1", OWNER, "priya@example.com", Role.EDITOR, null);

        service.revoke("b1", OWNER, rows.get(0).getId());

        assertThat(service.canEdit(blog, PRIYA)).isFalse();
    }

    @Test
    void addingAgainChangesTheRoleInsteadOfDuplicating() {
        service.grant("b1", OWNER, "priya@example.com", Role.VIEWER, null);
        service.grant("b1", OWNER, "priya@example.com", Role.EDITOR, null);

        assertThat(rows).hasSize(1);
        assertThat(service.canEdit(blog, PRIYA)).isTrue();
    }

    @Test
    void listsOnCreateGiveAccessAndSkipTheOwner() {
        service.grantOnCreate(blog, List.of("priya@example.com", "anmol@example.com"), List.of("sam@example.com", "priya@example.com"), null);

        assertThat(service.canEdit(blog, PRIYA)).isTrue();
        assertThat(service.canEdit(blog, STRANGER)).isFalse();
        blog.setVisibility(Blog.Visibility.PRIVATE);
        assertThat(service.canView(blog, STRANGER)).isTrue();
        assertThat(rows).hasSize(2);
    }

    @Test
    void badEmailInTheListIsRejected() {
        assertStatus(() -> service.checkEmails(List.of("ok@example.com", "not-an-email")), HttpStatus.BAD_REQUEST);
        assertThat(service.checkEmails(null)).isEmpty();
    }

    @Test
    void onlyTheOwnerManagesPeople() {
        assertStatus(() -> service.grant("b1", STRANGER, "x@example.com", Role.EDITOR, null), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.people("b1", PRIYA), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.grant("b1", OWNER, "anmol@example.com", Role.EDITOR, null), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.grant("b1", OWNER, "not-an-email", Role.EDITOR, null), HttpStatus.BAD_REQUEST);
    }

    @Test
    void oldPendingInvitesCanStillBeAccepted() {
        BlogPermission old = new BlogPermission();
        old.setBlogId("b1");
        old.setEmail("priya@example.com");
        old.setRole(Role.EDITOR);
        old.setStatus(Status.PENDING);
        old.setInvitedBy(OWNER);
        old.setTokenHash(com.example.userservice.common.SecureTokens.sha256("old-token"));
        old.setCreatedAt(clock.now);
        old.setExpiresAt(clock.now.plus(Duration.ofDays(7)));
        permissions.save(old);

        assertStatus(() -> service.accept("old-token", STRANGER), HttpStatus.FORBIDDEN);
        service.accept("old-token", PRIYA);
        assertThat(service.canEdit(blog, PRIYA)).isTrue();
    }

    @Test
    void ownerAlwaysEditsAndAccessReportsIt() {
        assertThat(service.canEdit(blog, OWNER)).isTrue();
        assertThat(service.access("b1", OWNER).owner()).isTrue();
        assertThat(service.access("b1", null).canEdit()).isFalse();
        assertThat(service.access("b1", null).canRequest()).isTrue();
        assertThat(BlogPermissionService.maskEmail("priya@example.com")).isEqualTo("pr***@example.com");
    }

    private String ownerLinkToken() {
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendEditRequest(eq("anmol@example.com"), eq("Priya"), eq("priya@example.com"), eq("Learn OS - Part 3"), link.capture());
        assertThat(link.getValue()).startsWith("https://chronicle09.vercel.app/requests/");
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
                    case "findByBlogIdAndEmailAndStatusIn" -> rows.stream().filter(p -> p.getBlogId().equals(args[0])
                            && p.getEmail().equals(args[1]) && ((Collection<Status>) args[2]).contains(p.getStatus())).toList();
                    case "findByEmailAndStatus" -> rows.stream().filter(p -> p.getEmail().equals(args[0]) && p.getStatus() == args[1]).toList();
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
