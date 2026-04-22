import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public class SocialSphere {
    private static final int PORT = 8080;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm").withZone(ZoneId.systemDefault());

    private final Store store = new Store();

    public static void main(String[] args) throws Exception {
        new SocialSphere().start();
    }

    private void start() throws Exception {
        store.seed();
        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/", new Router());
        server.setExecutor(Executors.newFixedThreadPool(12));
        server.start();
        System.out.println("SocialSphere is running at http://localhost:" + PORT);
    }

    private final class Router implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                String path = exchange.getRequestURI().getPath();
                String method = exchange.getRequestMethod();
                User user = currentUser(exchange).orElse(null);

                if ("GET".equals(method) && path.equals("/")) {
                    redirect(exchange, user == null ? "/login" : "/feed");
                } else if ("GET".equals(method) && path.equals("/login")) {
                    page(exchange, renderLogin(null));
                } else if ("POST".equals(method) && path.equals("/login")) {
                    login(exchange);
                } else if ("GET".equals(method) && path.equals("/register")) {
                    page(exchange, renderRegister(null));
                } else if ("POST".equals(method) && path.equals("/register")) {
                    register(exchange);
                } else if ("POST".equals(method) && path.equals("/logout")) {
                    logout(exchange);
                } else if (user == null) {
                    redirect(exchange, "/login");
                } else if ("GET".equals(method) && path.equals("/feed")) {
                    page(exchange, shell(user, "Feed", renderFeed(user)));
                } else if ("POST".equals(method) && path.equals("/posts")) {
                    createPost(exchange, user);
                } else if ("POST".equals(method) && path.equals("/posts/update")) {
                    updatePost(exchange, user);
                } else if ("POST".equals(method) && path.equals("/posts/delete")) {
                    deletePost(exchange, user);
                } else if ("POST".equals(method) && path.equals("/like")) {
                    like(exchange, user);
                } else if ("POST".equals(method) && path.equals("/comment")) {
                    comment(exchange, user);
                } else if ("POST".equals(method) && path.equals("/share")) {
                    share(exchange, user);
                } else if ("GET".equals(method) && path.equals("/profile")) {
                    page(exchange, shell(user, "Profile", renderProfile(user)));
                } else if ("POST".equals(method) && path.equals("/profile")) {
                    updateProfile(exchange, user);
                } else if ("GET".equals(method) && path.equals("/people")) {
                    page(exchange, shell(user, "People", renderPeople(user)));
                } else if ("POST".equals(method) && path.equals("/follow")) {
                    follow(exchange, user);
                } else if ("GET".equals(method) && path.equals("/groups")) {
                    page(exchange, shell(user, "Groups", renderGroups(user)));
                } else if ("POST".equals(method) && path.equals("/groups")) {
                    createGroup(exchange, user);
                } else if ("POST".equals(method) && path.equals("/groups/join")) {
                    joinGroup(exchange, user);
                } else if ("GET".equals(method) && path.equals("/nearby")) {
                    page(exchange, shell(user, "Nearby", renderNearby(user)));
                } else if ("GET".equals(method) && path.equals("/security")) {
                    page(exchange, shell(user, "Security", renderSecurity(user)));
                } else {
                    notFound(exchange);
                }
            } catch (Exception ex) {
                ex.printStackTrace();
                send(exchange, 500, "text/plain", "Something went wrong: " + ex.getMessage());
            }
        }
    }

    private void login(HttpExchange exchange) throws IOException {
        Map<String, String> form = form(exchange);
        Optional<User> user = store.findByEmail(form.get("email"));
        if (user.isEmpty() || !Password.verify(form.get("password"), user.get().passwordHash)) {
            page(exchange, renderLogin("Invalid email or password."));
            return;
        }
        String session = UUID.randomUUID().toString();
        store.sessions.put(session, user.get().id);
        exchange.getResponseHeaders().add("Set-Cookie", "SOCIAL_SESSION=" + session + "; HttpOnly; SameSite=Lax; Path=/; Max-Age=86400");
        redirect(exchange, "/feed");
    }

    private void register(HttpExchange exchange) throws IOException {
        Map<String, String> form = form(exchange);
        String name = clean(form.get("name"));
        String email = clean(form.get("email")).toLowerCase(Locale.ROOT);
        String password = form.getOrDefault("password", "");
        if (name.length() < 2 || !email.contains("@") || password.length() < 8) {
            page(exchange, renderRegister("Use a real name, a valid email, and an 8+ character password."));
            return;
        }
        if (store.findByEmail(email).isPresent()) {
            page(exchange, renderRegister("That email is already registered."));
            return;
        }
        User user = store.addUser(name, email, Password.hash(password));
        user.bio = "New here and ready to build a community.";
        user.interests.addAll(tags(form.getOrDefault("interests", "java,community")));
        store.groups.get(1).members.add(user.id);
        String session = UUID.randomUUID().toString();
        store.sessions.put(session, user.id);
        exchange.getResponseHeaders().add("Set-Cookie", "SOCIAL_SESSION=" + session + "; HttpOnly; SameSite=Lax; Path=/; Max-Age=86400");
        redirect(exchange, "/profile");
    }

    private void logout(HttpExchange exchange) throws IOException {
        sessionToken(exchange).ifPresent(store.sessions::remove);
        exchange.getResponseHeaders().add("Set-Cookie", "SOCIAL_SESSION=; HttpOnly; SameSite=Lax; Path=/; Max-Age=0");
        redirect(exchange, "/login");
    }

    private void createPost(HttpExchange exchange, User user) throws IOException {
        Map<String, String> form = form(exchange);
        String body = clean(form.get("body"));
        if (!body.isBlank()) {
            Post post = store.addPost(user.id, body, clean(form.get("mediaUrl")), clean(form.get("mediaType")));
            post.tags.addAll(tags(form.getOrDefault("tags", "")));
        }
        redirect(exchange, "/feed");
    }

    private void updatePost(HttpExchange exchange, User user) throws IOException {
        Map<String, String> form = form(exchange);
        Post post = store.posts.get(parseInt(form.get("postId")));
        if (post != null && post.authorId == user.id) {
            post.body = clean(form.get("body"));
            post.mediaUrl = clean(form.get("mediaUrl"));
            post.mediaType = clean(form.get("mediaType")).isBlank() ? "text" : clean(form.get("mediaType"));
            post.tags.clear();
            post.tags.addAll(tags(form.getOrDefault("tags", "")));
        }
        redirect(exchange, "/profile");
    }

    private void deletePost(HttpExchange exchange, User user) throws IOException {
        Map<String, String> form = form(exchange);
        Post post = store.posts.get(parseInt(form.get("postId")));
        if (post != null && post.authorId == user.id) {
            store.posts.remove(post.id);
        }
        redirect(exchange, "/profile");
    }

    private void like(HttpExchange exchange, User user) throws IOException {
        Map<String, String> form = form(exchange);
        Post post = store.posts.get(parseInt(form.get("postId")));
        if (post != null) {
            if (!post.likes.remove(user.id)) {
                post.likes.add(user.id);
            }
        }
        redirect(exchange, "/feed");
    }

    private void comment(HttpExchange exchange, User user) throws IOException {
        Map<String, String> form = form(exchange);
        Post post = store.posts.get(parseInt(form.get("postId")));
        String text = clean(form.get("text"));
        if (post != null && !text.isBlank()) {
            post.comments.add(new Comment(user.id, text, Instant.now()));
        }
        redirect(exchange, "/feed");
    }

    private void share(HttpExchange exchange, User user) throws IOException {
        Map<String, String> form = form(exchange);
        Post original = store.posts.get(parseInt(form.get("postId")));
        if (original != null) {
            User author = store.users.get(original.authorId);
            Post copy = store.addPost(user.id, "Shared from " + author.name + ": " + original.body, original.mediaUrl, original.mediaType);
            copy.tags.addAll(original.tags);
            original.shares++;
        }
        redirect(exchange, "/feed");
    }

    private void updateProfile(HttpExchange exchange, User user) throws IOException {
        Map<String, String> form = form(exchange);
        user.name = clean(form.get("name"));
        user.photoUrl = clean(form.get("photoUrl"));
        user.bio = clean(form.get("bio"));
        user.privacy = form.getOrDefault("privacy", "public");
        user.city = clean(form.get("city"));
        user.latitude = parseDouble(form.get("latitude"), user.latitude);
        user.longitude = parseDouble(form.get("longitude"), user.longitude);
        user.interests.clear();
        user.interests.addAll(tags(form.getOrDefault("interests", "")));
        redirect(exchange, "/profile");
    }

    private void follow(HttpExchange exchange, User user) throws IOException {
        Map<String, String> form = form(exchange);
        int targetId = parseInt(form.get("userId"));
        if (targetId != user.id && store.users.containsKey(targetId)) {
            if (!user.following.remove(targetId)) {
                user.following.add(targetId);
            }
        }
        redirect(exchange, "/people");
    }

    private void createGroup(HttpExchange exchange, User user) throws IOException {
        Map<String, String> form = form(exchange);
        String name = clean(form.get("name"));
        String description = clean(form.get("description"));
        if (!name.isBlank()) {
            Group group = store.addGroup(name, description, user.id);
            group.tags.addAll(tags(form.getOrDefault("tags", "")));
        }
        redirect(exchange, "/groups");
    }

    private void joinGroup(HttpExchange exchange, User user) throws IOException {
        Map<String, String> form = form(exchange);
        Group group = store.groups.get(parseInt(form.get("groupId")));
        if (group != null) {
            if (!group.members.remove(user.id)) {
                group.members.add(user.id);
            }
        }
        redirect(exchange, "/groups");
    }

    private String renderLogin(String error) {
        return authShell("Welcome Back", "Sign in to your community hub.",
                (error == null ? "" : alert(error)) + """
                <form method="post" action="/login" class="stack">
                    <label>Email<input name="email" type="email" required value="maya@example.com"></label>
                    <label>Password<input name="password" type="password" required value="password123"></label>
                    <button class="primary" type="submit">Log in</button>
                </form>
                <p class="muted">Try seeded account <strong>maya@example.com</strong> / <strong>password123</strong>, or <a href="/register">create an account</a>.</p>
                """);
    }

    private String renderRegister(String error) {
        return authShell("Join SocialSphere", "Create a profile, follow people, and discover groups.",
                (error == null ? "" : alert(error)) + """
                <form method="post" action="/register" class="stack">
                    <label>Name<input name="name" required placeholder="Your name"></label>
                    <label>Email<input name="email" type="email" required placeholder="you@example.com"></label>
                    <label>Password<input name="password" type="password" minlength="8" required placeholder="At least 8 characters"></label>
                    <label>Interests<input name="interests" placeholder="java, photography, music"></label>
                    <button class="primary" type="submit">Create account</button>
                </form>
                <p class="muted">Already a member? <a href="/login">Log in</a>.</p>
                """);
    }

    private String renderFeed(User user) {
        List<Post> posts = store.recommendedPosts(user);
        StringBuilder html = new StringBuilder();
        html.append("""
                <section class="composer panel">
                    <h2>Create Post</h2>
                    <form method="post" action="/posts" class="stack">
                        <textarea name="body" required placeholder="Share a thought, question, launch note, or story..."></textarea>
                        <div class="grid two">
                            <label>Media URL<input name="mediaUrl" placeholder="https://... image or video"></label>
                            <label>Media Type
                                <select name="mediaType">
                                    <option value="text">Text only</option>
                                    <option value="image">Image</option>
                                    <option value="video">Video</option>
                                </select>
                            </label>
                        </div>
                        <label>Tags<input name="tags" placeholder="java, travel, design"></label>
                        <button class="primary" type="submit">Publish</button>
                    </form>
                </section>
                <section class="feed-list">
                """);
        for (Post post : posts) {
            html.append(renderPost(user, post));
        }
        html.append("</section>");
        return html.toString();
    }

    private String renderPost(User viewer, Post post) {
        User author = store.users.get(post.authorId);
        String tags = post.tags.stream().map(t -> "<span class='tag'>#" + esc(t) + "</span>").collect(Collectors.joining());
        String media = "";
        if (!post.mediaUrl.isBlank() && "image".equals(post.mediaType)) {
            media = "<img class='post-media' src='" + escAttr(post.mediaUrl) + "' alt='Post image'>";
        } else if (!post.mediaUrl.isBlank() && "video".equals(post.mediaType)) {
            media = "<video class='post-media' controls src='" + escAttr(post.mediaUrl) + "'></video>";
        }
        String comments = post.comments.stream()
                .map(c -> "<p><strong>" + esc(store.users.get(c.authorId).name) + ":</strong> " + esc(c.text) + "</p>")
                .collect(Collectors.joining());
        return """
                <article class="post panel">
                    <header class="post-head">
                        <div class="avatar">%s</div>
                        <div>
                            <h3>%s</h3>
                            <p class="muted">%s · %s</p>
                        </div>
                    </header>
                    <p class="post-body">%s</p>
                    %s
                    <div class="tags">%s</div>
                    <div class="actions">
                        <form method="post" action="/like"><input type="hidden" name="postId" value="%d"><button>%s %d</button></form>
                        <form method="post" action="/share"><input type="hidden" name="postId" value="%d"><button>Share %d</button></form>
                    </div>
                    <div class="comments">%s</div>
                    <form method="post" action="/comment" class="comment-form">
                        <input type="hidden" name="postId" value="%d">
                        <input name="text" placeholder="Write a comment..." required>
                        <button>Comment</button>
                    </form>
                </article>
                """.formatted(avatar(author), esc(author.name), esc(author.city), TIME.format(post.createdAt), esc(post.body),
                media, tags, post.id, post.likes.contains(viewer.id) ? "Unlike" : "Like", post.likes.size(),
                post.id, post.shares, comments, post.id);
    }

    private String renderProfile(User user) {
        String interests = String.join(", ", user.interests);
        String ownPosts = store.postsBy(user.id).stream()
                .sorted(Comparator.comparing((Post p) -> p.createdAt).reversed())
                .map(this::renderEditablePost)
                .collect(Collectors.joining());
        return """
                <section class="profile-grid">
                    <div class="panel identity">
                        <div class="big-avatar">%s</div>
                        <h2>%s</h2>
                        <p>%s</p>
                        <p class="muted">%s · %s profile</p>
                        <div class="metric-row">
                            <span><strong>%d</strong> following</span>
                            <span><strong>%d</strong> followers</span>
                            <span><strong>%d</strong> posts</span>
                        </div>
                    </div>
                    <form class="panel stack" method="post" action="/profile">
                        <h2>Edit Profile</h2>
                        <label>Name<input name="name" value="%s" required></label>
                        <label>Photo URL<input name="photoUrl" value="%s" placeholder="https://..."></label>
                        <label>Bio<textarea name="bio">%s</textarea></label>
                        <label>Privacy
                            <select name="privacy">
                                <option value="public" %s>Public</option>
                                <option value="friends" %s>Friends only</option>
                                <option value="private" %s>Private</option>
                            </select>
                        </label>
                        <label>City<input name="city" value="%s"></label>
                        <div class="grid two">
                            <label>Latitude<input name="latitude" value="%s"></label>
                            <label>Longitude<input name="longitude" value="%s"></label>
                        </div>
                        <label>Interests<input name="interests" value="%s"></label>
                        <button class="primary" type="submit">Save profile</button>
                    </form>
                </section>
                <section class="panel content-manager">
                    <h2>Manage Your Content</h2>
                    %s
                </section>
                """.formatted(avatar(user), esc(user.name), esc(user.bio), esc(user.city), esc(user.privacy),
                user.following.size(), store.followersOf(user.id).size(), store.postsBy(user.id).size(),
                escAttr(user.name), escAttr(user.photoUrl), esc(user.bio),
                selected(user.privacy, "public"), selected(user.privacy, "friends"), selected(user.privacy, "private"),
                escAttr(user.city), user.latitude, user.longitude, escAttr(interests),
                ownPosts.isBlank() ? "<p class='muted'>You have not published anything yet.</p>" : ownPosts);
    }

    private String renderEditablePost(Post post) {
        return """
                <article class="editor-card">
                    <form method="post" action="/posts/update" class="stack">
                        <input type="hidden" name="postId" value="%d">
                        <label>Post Text<textarea name="body">%s</textarea></label>
                        <div class="grid two">
                            <label>Media URL<input name="mediaUrl" value="%s"></label>
                            <label>Media Type
                                <select name="mediaType">
                                    <option value="text" %s>Text only</option>
                                    <option value="image" %s>Image</option>
                                    <option value="video" %s>Video</option>
                                </select>
                            </label>
                        </div>
                        <label>Tags<input name="tags" value="%s"></label>
                        <div class="actions"><button class="primary">Update</button></div>
                    </form>
                    <form method="post" action="/posts/delete">
                        <input type="hidden" name="postId" value="%d">
                        <button>Delete</button>
                    </form>
                </article>
                """.formatted(post.id, esc(post.body), escAttr(post.mediaUrl), selected(post.mediaType, "text"),
                selected(post.mediaType, "image"), selected(post.mediaType, "video"), escAttr(String.join(", ", post.tags)), post.id);
    }

    private String renderPeople(User user) {
        StringBuilder html = new StringBuilder("<section class='people-grid'>");
        for (User other : store.users.values()) {
            if (other.id == user.id) {
                continue;
            }
            Set<String> shared = new LinkedHashSet<>(user.interests);
            shared.retainAll(other.interests);
            html.append("""
                    <article class="panel person">
                        <div class="avatar">%s</div>
                        <h3>%s</h3>
                        <p>%s</p>
                        <p class="muted">%s · %s km away</p>
                        <div class="tags">%s</div>
                        <form method="post" action="/follow">
                            <input type="hidden" name="userId" value="%d">
                            <button class="primary">%s</button>
                        </form>
                    </article>
                    """.formatted(avatar(other), esc(other.name), esc(other.bio), esc(other.city),
                    Math.round(distanceKm(user, other)), shared.stream().map(t -> "<span class='tag'>#" + esc(t) + "</span>").collect(Collectors.joining()),
                    other.id, user.following.contains(other.id) ? "Unfollow" : "Follow"));
        }
        html.append("</section>");
        return html.toString();
    }

    private String renderGroups(User user) {
        StringBuilder html = new StringBuilder("""
                <section class="panel">
                    <h2>Create Community</h2>
                    <form method="post" action="/groups" class="stack">
                        <div class="grid two">
                            <label>Name<input name="name" required placeholder="Urban Sketchers"></label>
                            <label>Tags<input name="tags" placeholder="art, local, events"></label>
                        </div>
                        <label>Description<textarea name="description" required></textarea></label>
                        <button class="primary">Create group</button>
                    </form>
                </section>
                <section class="people-grid">
                """);
        for (Group group : store.groups.values()) {
            html.append("""
                    <article class="panel group">
                        <h3>%s</h3>
                        <p>%s</p>
                        <p class="muted">%d members · created by %s</p>
                        <div class="tags">%s</div>
                        <form method="post" action="/groups/join">
                            <input type="hidden" name="groupId" value="%d">
                            <button class="primary">%s</button>
                        </form>
                    </article>
                    """.formatted(esc(group.name), esc(group.description), group.members.size(),
                    esc(store.users.get(group.ownerId).name),
                    group.tags.stream().map(t -> "<span class='tag'>#" + esc(t) + "</span>").collect(Collectors.joining()),
                    group.id, group.members.contains(user.id) ? "Leave" : "Join"));
        }
        html.append("</section>");
        return html.toString();
    }

    private String renderNearby(User user) {
        List<User> nearby = store.users.values().stream()
                .filter(u -> u.id != user.id)
                .sorted(Comparator.comparingDouble(u -> distanceKm(user, u)))
                .toList();
        String cards = nearby.stream().map(u -> """
                <article class="panel nearby">
                    <div class="avatar">%s</div>
                    <div>
                        <h3>%s</h3>
                        <p>%s</p>
                        <p class="muted">%s km from %s</p>
                    </div>
                </article>
                """.formatted(avatar(u), esc(u.name), esc(String.join(", ", u.interests)),
                Math.round(distanceKm(user, u)), esc(user.city))).collect(Collectors.joining());
        return """
                <section class="panel map-panel">
                    <h2>Nearby Discovery</h2>
                    <p class="muted">Location-aware matching uses saved coordinates and shared interests. In production this would be backed by consent screens, coarse location settings, and geospatial indexing.</p>
                </section>
                <section class="people-grid">%s</section>
                """.formatted(cards);
    }

    private String renderSecurity(User user) {
        return """
                <section class="panel">
                    <h2>Scalability and Security Notes</h2>
                    <div class="note-grid">
                        <div><strong>Authentication</strong><p>Passwords are salted and hashed with PBKDF2. Sessions use HttpOnly cookies.</p></div>
                        <div><strong>Input Safety</strong><p>User content is HTML-escaped before rendering to reduce XSS risk.</p></div>
                        <div><strong>Data Model</strong><p>The in-memory store mirrors database tables for users, posts, comments, follows, likes, groups, and sessions.</p></div>
                        <div><strong>Scaling Path</strong><p>Move storage to PostgreSQL, add Redis for sessions/feed cache, and publish real-time events over WebSocket.</p></div>
                    </div>
                </section>
                """;
    }

    private String shell(User user, String title, String body) {
        return """
                <!doctype html>
                <html lang="en">
                <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <title>%s · SocialSphere</title>
                    <style>%s</style>
                </head>
                <body>
                    <aside class="sidebar">
                        <div class="brand">SocialSphere</div>
                        <nav>
                            %s
                        </nav>
                        <form method="post" action="/logout"><button class="ghost">Log out</button></form>
                    </aside>
                    <main>
                        <header class="topbar">
                            <div>
                                <p class="eyebrow">Java Social Media Platform</p>
                                <h1>%s</h1>
                            </div>
                            <div class="signed-in"><span class="avatar">%s</span><span>%s</span></div>
                        </header>
                        %s
                    </main>
                </body>
                </html>
                """.formatted(esc(title), css(), nav(title), esc(title), avatar(user), esc(user.name), body);
    }

    private String authShell(String title, String subtitle, String content) {
        return """
                <!doctype html>
                <html lang="en">
                <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <title>%s · SocialSphere</title>
                    <style>%s</style>
                </head>
                <body class="auth-page">
                    <main class="auth-card">
                        <p class="eyebrow">SocialSphere</p>
                        <h1>%s</h1>
                        <p class="muted">%s</p>
                        %s
                    </main>
                </body>
                </html>
                """.formatted(esc(title), css(), esc(title), esc(subtitle), content);
    }

    private String nav(String active) {
        return List.of("Feed", "Profile", "People", "Groups", "Nearby", "Security").stream()
                .map(label -> "<a class='" + (label.equals(active) ? "active" : "") + "' href='/" +
                        (label.equals("Feed") ? "feed" : label.toLowerCase(Locale.ROOT)) + "'>" + label + "</a>")
                .collect(Collectors.joining());
    }

    private String avatar(User user) {
        if (user.photoUrl != null && !user.photoUrl.isBlank()) {
            return "<img src='" + escAttr(user.photoUrl) + "' alt='" + escAttr(user.name) + "'>";
        }
        return esc(user.name.substring(0, 1).toUpperCase(Locale.ROOT));
    }

    private String css() {
        return """
                *{box-sizing:border-box}body{margin:0;font-family:Inter,Arial,sans-serif;background:#f4f7f8;color:#172326}a{color:#176d77}button,input,textarea,select{font:inherit}button{border:0;border-radius:8px;padding:.72rem 1rem;cursor:pointer;background:#dfe9eb;color:#172326;font-weight:700}button.primary{background:#176d77;color:white}button.ghost{background:transparent;color:#dbe7ea;border:1px solid #527178;width:100%}input,textarea,select{width:100%;border:1px solid #c7d4d7;border-radius:8px;padding:.78rem;background:white;color:#172326}textarea{min-height:110px;resize:vertical}label{display:grid;gap:.4rem;font-weight:700;color:#314347}.auth-page{min-height:100vh;display:grid;place-items:center;background:linear-gradient(135deg,#17353a,#f4f7f8 62%)}.auth-card{width:min(460px,92vw);background:white;border-radius:8px;padding:2rem;box-shadow:0 24px 80px rgba(15,42,47,.18)}.sidebar{position:fixed;inset:0 auto 0 0;width:240px;background:#17353a;color:white;padding:1.5rem;display:flex;flex-direction:column;gap:1.3rem}.brand{font-size:1.35rem;font-weight:900;letter-spacing:0}.sidebar nav{display:grid;gap:.4rem}.sidebar a{color:#dbe7ea;text-decoration:none;padding:.78rem;border-radius:8px}.sidebar a.active,.sidebar a:hover{background:#23545c;color:white}main{margin-left:240px;padding:2rem;max-width:1180px}.topbar{display:flex;justify-content:space-between;align-items:center;margin-bottom:1.5rem;gap:1rem}.eyebrow{margin:0 0 .3rem;text-transform:uppercase;font-size:.76rem;font-weight:900;color:#c45235;letter-spacing:.08em}h1,h2,h3,p{margin-top:0}h1{font-size:clamp(2rem,4vw,3.8rem);line-height:1.02;margin-bottom:0}h2{font-size:1.25rem}.muted{color:#607073}.panel{background:white;border:1px solid #dce5e7;border-radius:8px;padding:1.2rem;box-shadow:0 12px 28px rgba(20,46,51,.06)}.stack{display:grid;gap:1rem}.grid.two{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:1rem}.feed-list,.people-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(280px,1fr));gap:1rem;margin-top:1rem}.post{display:grid;gap:.8rem}.post-head,.signed-in,.nearby{display:flex;align-items:center;gap:.8rem}.avatar,.big-avatar{display:grid;place-items:center;background:#f0c36a;color:#172326;font-weight:900;overflow:hidden;border-radius:50%;flex:0 0 auto}.avatar{width:42px;height:42px}.big-avatar{width:110px;height:110px;font-size:2.5rem}.avatar img,.big-avatar img{width:100%;height:100%;object-fit:cover}.post-body{white-space:pre-wrap;line-height:1.55}.post-media{width:100%;max-height:430px;object-fit:cover;border-radius:8px;border:1px solid #dce5e7}.tags{display:flex;flex-wrap:wrap;gap:.4rem}.tag{background:#e9f3f5;color:#176d77;border-radius:999px;padding:.25rem .6rem;font-size:.82rem;font-weight:800}.actions{display:flex;gap:.5rem;flex-wrap:wrap}.comment-form{display:flex;gap:.5rem}.comment-form input{min-width:0}.comments{border-top:1px solid #edf2f3;padding-top:.6rem}.comments p{margin:.3rem 0}.profile-grid{display:grid;grid-template-columns:minmax(260px,360px) 1fr;gap:1rem}.identity{text-align:center;display:grid;justify-items:center;gap:.7rem}.metric-row{display:grid;grid-template-columns:repeat(3,1fr);gap:.6rem;width:100%}.metric-row span{background:#f4f7f8;border-radius:8px;padding:.7rem}.person,.group{display:grid;gap:.7rem;align-content:start}.map-panel{background:#17353a;color:white}.map-panel .muted{color:#c6d6d9}.note-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:1rem}.note-grid div{background:#f4f7f8;border-radius:8px;padding:1rem}.alert{background:#ffe8df;color:#883719;padding:.8rem;border-radius:8px;font-weight:700}.content-manager{margin-top:1rem}.editor-card{display:grid;gap:.8rem;border-top:1px solid #edf2f3;padding:1rem 0}.editor-card:first-of-type{border-top:0}@media (max-width:760px){.sidebar{position:static;width:auto}.sidebar nav{grid-template-columns:repeat(3,1fr)}main{margin:0;padding:1rem}.topbar,.profile-grid,.grid.two{grid-template-columns:1fr;display:grid}.signed-in{justify-self:start}.comment-form{display:grid}}
                """;
    }

    private Optional<User> currentUser(HttpExchange exchange) {
        return sessionToken(exchange).map(store.sessions::get).map(store.users::get);
    }

    private Optional<String> sessionToken(HttpExchange exchange) {
        List<String> cookies = exchange.getRequestHeaders().get("Cookie");
        if (cookies == null) {
            return Optional.empty();
        }
        for (String header : cookies) {
            for (String cookie : header.split(";")) {
                String[] parts = cookie.trim().split("=", 2);
                if (parts.length == 2 && parts[0].equals("SOCIAL_SESSION")) {
                    return Optional.of(parts[1]);
                }
            }
        }
        return Optional.empty();
    }

    private Map<String, String> form(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, String> values = new HashMap<>();
        if (body.isBlank()) {
            return values;
        }
        for (String pair : body.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = decode(parts[0]);
            String value = parts.length > 1 ? decode(parts[1]) : "";
            values.put(key, value);
        }
        return values;
    }

    private String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private void page(HttpExchange exchange, String html) throws IOException {
        send(exchange, 200, "text/html; charset=utf-8", html);
    }

    private void redirect(HttpExchange exchange, String target) throws IOException {
        exchange.getResponseHeaders().add("Location", target);
        exchange.sendResponseHeaders(303, -1);
    }

    private void notFound(HttpExchange exchange) throws IOException {
        send(exchange, 404, "text/plain; charset=utf-8", "Not found");
    }

    private void send(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", contentType);
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Referrer-Policy", "same-origin");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String alert(String message) {
        return "<p class='alert'>" + esc(message) + "</p>";
    }

    private static String selected(String actual, String expected) {
        return expected.equals(actual) ? "selected" : "";
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (Exception ignored) {
            return -1;
        }
    }

    private static double parseDouble(String value, double fallback) {
        try {
            return Double.parseDouble(value);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static Set<String> tags(String value) {
        Set<String> out = new LinkedHashSet<>();
        if (value == null) {
            return out;
        }
        for (String part : value.split(",")) {
            String tag = part.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 -]", "");
            if (!tag.isBlank()) {
                out.add(tag);
            }
        }
        return out;
    }

    private static String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static String escAttr(String value) {
        return esc(value);
    }

    private static double distanceKm(User a, User b) {
        double earthRadius = 6371.0;
        double dLat = Math.toRadians(b.latitude - a.latitude);
        double dLon = Math.toRadians(b.longitude - a.longitude);
        double lat1 = Math.toRadians(a.latitude);
        double lat2 = Math.toRadians(b.latitude);
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * earthRadius * Math.asin(Math.sqrt(h));
    }

    private static final class Password {
        private static String hash(String password) {
            try {
                byte[] salt = new byte[16];
                RANDOM.nextBytes(salt);
                byte[] derived = pbkdf(password.toCharArray(), salt);
                return Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(derived);
            } catch (Exception ex) {
                throw new IllegalStateException("Could not hash password", ex);
            }
        }

        private static boolean verify(String password, String stored) {
            try {
                String[] parts = stored.split(":", 2);
                byte[] salt = Base64.getDecoder().decode(parts[0]);
                byte[] expected = Base64.getDecoder().decode(parts[1]);
                byte[] actual = pbkdf(password.toCharArray(), salt);
                return MessageDigest.isEqual(expected, actual);
            } catch (Exception ex) {
                return false;
            }
        }

        private static byte[] pbkdf(char[] password, byte[] salt) throws Exception {
            PBEKeySpec spec = new PBEKeySpec(password, salt, 120_000, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        }
    }

    private static final class Store {
        private final AtomicInteger userIds = new AtomicInteger(1);
        private final AtomicInteger postIds = new AtomicInteger(1);
        private final AtomicInteger groupIds = new AtomicInteger(1);
        private final Map<Integer, User> users = new LinkedHashMap<>();
        private final Map<Integer, Post> posts = new LinkedHashMap<>();
        private final Map<Integer, Group> groups = new LinkedHashMap<>();
        private final Map<String, Integer> sessions = new HashMap<>();

        private User addUser(String name, String email, String passwordHash) {
            User user = new User(userIds.getAndIncrement(), name, email, passwordHash);
            users.put(user.id, user);
            return user;
        }

        private Post addPost(int authorId, String body, String mediaUrl, String mediaType) {
            Post post = new Post(postIds.getAndIncrement(), authorId, body, mediaUrl, mediaType, Instant.now());
            posts.put(post.id, post);
            return post;
        }

        private Group addGroup(String name, String description, int ownerId) {
            Group group = new Group(groupIds.getAndIncrement(), name, description, ownerId);
            group.members.add(ownerId);
            groups.put(group.id, group);
            return group;
        }

        private Optional<User> findByEmail(String email) {
            return users.values().stream().filter(u -> u.email.equalsIgnoreCase(clean(email))).findFirst();
        }

        private List<User> followersOf(int userId) {
            return users.values().stream().filter(u -> u.following.contains(userId)).toList();
        }

        private List<Post> postsBy(int userId) {
            return posts.values().stream().filter(p -> p.authorId == userId).toList();
        }

        private List<Post> recommendedPosts(User user) {
            return posts.values().stream()
                    .sorted(Comparator.comparingDouble((Post p) -> score(user, p)).reversed()
                            .thenComparing((Post p) -> p.createdAt, Comparator.reverseOrder()))
                    .toList();
        }

        private double score(User user, Post post) {
            User author = users.get(post.authorId);
            double score = post.likes.size() * 1.5 + post.comments.size() * 2.0 + post.shares * 2.5;
            if (post.authorId == user.id) {
                score += 2;
            }
            if (user.following.contains(post.authorId)) {
                score += 10;
            }
            Set<String> overlap = new HashSet<>(user.interests);
            overlap.retainAll(post.tags);
            score += overlap.size() * 4;
            double distance = distanceKm(user, author);
            if (distance < 50) {
                score += 3;
            } else if (distance < 250) {
                score += 1;
            }
            return score;
        }

        private void seed() {
            User maya = addUser("Maya Raman", "maya@example.com", Password.hash("password123"));
            maya.bio = "Java developer building thoughtful community spaces.";
            maya.city = "Chennai";
            maya.latitude = 13.0827;
            maya.longitude = 80.2707;
            maya.interests.addAll(Set.of("java", "design", "music"));

            User arjun = addUser("Arjun Iyer", "arjun@example.com", Password.hash("password123"));
            arjun.bio = "Video creator, backend learner, and weekend cyclist.";
            arjun.city = "Bengaluru";
            arjun.latitude = 12.9716;
            arjun.longitude = 77.5946;
            arjun.interests.addAll(Set.of("java", "video", "cycling"));

            User nisha = addUser("Nisha Kapoor", "nisha@example.com", Password.hash("password123"));
            nisha.bio = "Runs local events for founders and indie makers.";
            nisha.city = "Hyderabad";
            nisha.latitude = 17.3850;
            nisha.longitude = 78.4867;
            nisha.interests.addAll(Set.of("startups", "events", "photography"));

            maya.following.add(arjun.id);
            arjun.following.add(maya.id);
            nisha.following.add(maya.id);

            Group java = addGroup("Java Builders", "A community for backend developers, learners, and architects.", maya.id);
            java.tags.addAll(Set.of("java", "backend", "security"));
            java.members.add(arjun.id);

            Group local = addGroup("Nearby Creators", "Find people around you for shoots, meetups, and collaborations.", nisha.id);
            local.tags.addAll(Set.of("photography", "events", "local"));

            Post p1 = addPost(maya.id, "Launched a prototype feed ranking algorithm today. It blends follows, shared interests, and nearby activity.", "", "text");
            p1.tags.addAll(Set.of("java", "design"));
            p1.likes.add(arjun.id);
            p1.comments.add(new Comment(arjun.id, "That ranking mix feels practical for an MVP.", Instant.now()));

            Post p2 = addPost(arjun.id, "Testing short-form video posts for community tutorials.", "https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4", "video");
            p2.tags.addAll(Set.of("video", "java"));
            p2.likes.add(maya.id);

            Post p3 = addPost(nisha.id, "Planning a weekend creator meetup. Looking for photographers and Java folks who want to demo side projects.", "https://images.unsplash.com/photo-1517048676732-d65bc937f952?auto=format&fit=crop&w=1200&q=80", "image");
            p3.tags.addAll(Set.of("events", "photography", "java"));
        }
    }

    private static final class User {
        private final int id;
        private String name;
        private final String email;
        private final String passwordHash;
        private String photoUrl = "";
        private String bio = "";
        private String privacy = "public";
        private String city = "Chennai";
        private double latitude = 13.0827;
        private double longitude = 80.2707;
        private final Set<String> interests = new LinkedHashSet<>();
        private final Set<Integer> following = new LinkedHashSet<>();

        private User(int id, String name, String email, String passwordHash) {
            this.id = id;
            this.name = name;
            this.email = email;
            this.passwordHash = passwordHash;
        }
    }

    private static final class Post {
        private final int id;
        private final int authorId;
        private String body;
        private String mediaUrl;
        private String mediaType;
        private final Instant createdAt;
        private final Set<String> tags = new LinkedHashSet<>();
        private final Set<Integer> likes = new LinkedHashSet<>();
        private final List<Comment> comments = new ArrayList<>();
        private int shares;

        private Post(int id, int authorId, String body, String mediaUrl, String mediaType, Instant createdAt) {
            this.id = id;
            this.authorId = authorId;
            this.body = body;
            this.mediaUrl = mediaUrl == null ? "" : mediaUrl;
            this.mediaType = mediaType == null ? "text" : mediaType;
            this.createdAt = createdAt;
        }
    }

    private record Comment(int authorId, String text, Instant createdAt) {
    }

    private static final class Group {
        private final int id;
        private final String name;
        private final String description;
        private final int ownerId;
        private final Set<Integer> members = new LinkedHashSet<>();
        private final Set<String> tags = new LinkedHashSet<>();

        private Group(int id, String name, String description, int ownerId) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.ownerId = ownerId;
        }
    }
}
