# SocialSphere Java Social Media Platform

SocialSphere is a dependency-free Java web application that demonstrates the main building blocks of a social media platform:

- User registration, login, logout, profile editing, photos, bios, interests, privacy settings, and secure password hashing.
- Text, image, and video posts with tags, likes, comments, and sharing.
- Relationship management through follow and unfollow actions.
- Interest-based groups that users can create, join, and leave.
- Personalized feed ranking based on follows, shared interests, engagement, and nearby activity.
- Location-based discovery using saved latitude and longitude values.
- Security notes and a clear path toward database, cache, and WebSocket-backed scaling.

## Run

```sh
./scripts/run.sh
```

Then open:

```text
http://localhost:8080
```

Seeded login:

```text
Email: maya@example.com
Password: password123
```

## Project Structure

```text
src/SocialSphere.java   # Application server, in-memory data store, UI, and routing
scripts/run.sh          # Compile and run helper
README.md               # Project overview
```

## Production Upgrade Ideas

- Replace the in-memory store with PostgreSQL tables for users, posts, comments, groups, follows, likes, and sessions.
- Add Spring Security or Jakarta Security for a larger production deployment.
- Add WebSocket support for real-time comments, notifications, and chat.
- Use object storage for uploaded images and videos.
- Add geospatial indexes for nearby-user discovery.
- Add CSRF tokens, rate limits, moderation queues, and audit logs.
