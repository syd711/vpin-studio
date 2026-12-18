# VPin Mania REST Client

A Java REST client library for interacting with the VPin Mania API - a pinball cabinet management and ranking system.

## Project Overview

This library provides a type-safe Java client for the VPin Mania REST API, enabling virtual pinball cabinet software to:
- Authenticate users with email/password
- Manage cabinets and player accounts
- Submit and retrieve highscores
- Handle player rankings and leaderboards
- Manage contacts between cabinets
- Track VPS (Virtual Pinball Spreadsheet) table data
- List the Discord challenges and Discord servers/channels of a user and opt out of challenges per server or channel

## Technology Stack

- **Java Version**: 25+
- **Build Tool**: Maven
- **HTTP Client**: Spring RestTemplate
- **JSON Serialization**: Jackson
- **Logging**: SLF4J with Logback

## Project Structure

```
src/main/java/de/mephisto/vpin/connectors/mania/
├── VPinManiaClient.java          # Main entry point - aggregates all sub-clients
├── RestClient.java               # HTTP client wrapper with authentication
├── VPinManiaClientService.java   # Base class for all client services
├── UserClient.java               # User authentication operations
├── AccountClient.java            # Account management operations
├── CabinetClient.java            # Cabinet management operations
├── ContactClient.java            # Contact/friend management
├── HighscoreClient.java          # Highscore submission and retrieval
├── VPSTableClient.java           # VPS table data operations
├── DiscordChallengeClient.java   # Discord challenges, servers/channels and opt-outs of the user
├── model/                        # Data transfer objects
│   ├── User.java
│   ├── UserCabinet.java
│   ├── UserDiscord.java
│   ├── DiscordChallenge.java
│   ├── DiscordChallengeOptOut.java
│   ├── DiscordServer.java
│   ├── DiscordChannel.java
│   ├── LoginResponse.java
│   ├── RegistrationResponse.java
│   ├── MessageResponse.java
│   ├── Account.java
│   ├── Cabinet.java
│   ├── Contact.java
│   ├── TableScore.java
│   ├── RankedAccount.java
│   ├── ManiaVpsTable.java
│   ├── PagedVpsTables.java
│   └── ...
└── util/                         # Utility classes
    ├── AvatarUtil.java
    ├── ImageUtil.java
    └── UploadUtil.java
```

## Architecture

### Client Hierarchy

```
VPinManiaClient (main entry point)
├── RestClient (HTTP operations)
├── UserClient (user authentication)
├── AccountClient (player accounts)
├── CabinetClient (cabinet management)
├── ContactClient (social features)
├── HighscoreClient (scores)
├── VPSTableClient (table metadata)
└── DiscordChallengeClient (Discord challenges, servers and opt-outs)
```

### Authentication

The client uses header-based authentication:
- `VPin-Token`: Session token (from user login or cabinet UUID)
- Automatically added to all requests via `RestClient` interceptor

### Authentication Flow

1. Register with email/password via `UserClient.register()`
2. Verify email via link sent to email
3. Login via `UserClient.login()` to get session token
4. Token is automatically set for subsequent requests

### Base URL Configuration

- **Production**: `https://vpin-mania.net/`
- **Development**: `http://localhost/vpin-mania/server/public/`

## Usage

### Initialization

```java
String host = "https://vpin-mania.net/";
String systemId = "your-cabinet-uuid";

VPinManiaClient client = new VPinManiaClient(host, systemId);
```

### User Authentication

```java
// Register a new user
RegistrationResponse reg = client.getUserClient().register("email@example.com", "password123");

// Login
LoginResponse login = client.getUserClient().login("email@example.com", "password123");
// Token is automatically set for subsequent requests

// Get current user info
User user = client.getUserClient().getCurrentUser();

// Linked Discord account (null if the user is not linked to Discord)
if (user.isDiscordLinked()) {
    String discordId = user.getDiscord().getId();
}

// Logout
client.getUserClient().logout();

// Password reset flow
client.getUserClient().forgotPassword("email@example.com");
client.getUserClient().resetPassword("token-from-email", "newPassword123");
```

### Cabinet Operations

```java
// Get cabinet by ID
Cabinet cabinet = client.getCabinetClient().getCabinet(cabinetId);

// Get cabinet accounts
List<Account> accounts = client.getCabinetClient().getAccounts(cabinetId);

// Update cabinet
client.getCabinetClient().update(cabinetId, cabinet);

```

### Account Operations

```java
// Get accounts for a cabinet
List<Account> accounts = client.getAccountClient().getAccounts(cabinetId);

// Get account info by UUID
Account info = client.getAccountClient().getAccountInfo("account-uuid");

// Create account
Account newAccount = new Account();
newAccount.setDisplayName("Player1");
newAccount.setInitials("P1");
Account created = client.getAccountClient().create(cabinetId, newAccount);

// Update account
client.getAccountClient().update(cabinetId, account);

// Delete account
client.getAccountClient().deleteAccount(cabinetId, accountId);

// Search accounts
List<Account> results = client.getAccountClient().searchAccounts("player-name");
```

### Highscore Operations

```java
// Submit a highscore
TableScore score = new TableScore();
score.setAccountId(accountId);
score.setScore(1000000);
score.setVpsTableId("table-id");
score.setVpsVersionId("version-id");
client.getHighscoreClient().submitOrUpdate(score);

// Get highscores for a table
PaginatedTableScoreDetails scores = client.getHighscoreClient().getHighscoresByTable("vpsTableId");

// Get recent highscores
List<TableScoreDetails> recent = client.getHighscoreClient().getRecentHighscores();

// Get highscores for an account
List<TableScore> accountScores = client.getHighscoreClient().getHighscoresByAccount("account-uuid");
```

### Rankings

```java
// Get player rankings
RankedAccountPagingResult ranks = client.getAccountClient().getRankedAccounts(0, 20);

// Get single rank
RankedAccount rank = client.getAccountClient().getRankedAccount("account-uuid");

// Search rankings
RankedAccountPagingResult searched = client.getAccountClient().searchRankedAccounts(0, 20, "player");
```

### Contact Operations

```java
// Get accepted contacts
List<CabinetContact> contacts = client.getContactClient().getContacts(cabinetId);

// Get pending invites
List<CabinetContact> invites = client.getContactClient().getInvites(cabinetId);

// Create invite
Contact invite = client.getContactClient().createInvite(cabinetId, "target-cabinet-uuid");

// Accept invite
Contact accepted = client.getContactClient().acceptInvite(cabinetId, "sender-cabinet-uuid");

// Delete contact
client.getContactClient().deleteContact(cabinetId, "contact-uuid");
```

### VPS Table Operations

```java
// Get all table IDs
List<String> tableIds = client.getVpsTableClient().getTableIds();

// Get paginated tables
PagedVpsTables tables = client.getVpsTableClient().getVpsTables(0, 20, "desc", "0");

// Get single table
ManiaVpsTable table = client.getVpsTableClient().getVpsTable("vpsTableId", "vpsVersionId");

// Update played count
client.getVpsTableClient().updatePlayedCount("vpsTableId", "vpsVersionId");
```

### Discord Challenges

Challenges are created on Discord servers via the `/challenge create` slash command of the VPin Mania bot.
Every user with a linked Discord account who is a member of the server participates automatically, unless they opted out.
All operations require a logged in user.

```java
// Challenges the user has scores in and the running challenges of the user's Discord servers
// (running challenges first), together with the user's opt-outs
DiscordChallengesResponse response = client.getDiscordChallengeClient().getChallenges();
for (DiscordChallenge challenge : response.getChallenges()) {
    challenge.getTableName();
    challenge.isRunning();
    challenge.getEndsAt();    // null for an open-ended challenge (runs until "/challenge finish")
    challenge.getScore();     // best score of the user, null without a score
    challenge.getPosition();  // leaderboard position of the user, null without a score
    challenge.isOptedOut();
}

// Discord servers with the VPin Mania bot the user is a member of, with their challenge channels and opt-out state
// (409 CONFLICT if the user has no linked Discord account)
for (DiscordServer server : client.getDiscordChallengeClient().getServers()) {
    server.getName();          // null if the server is no longer known
    server.isOptedOut();       // opted out of the whole server
    for (DiscordChannel channel : server.getChannels()) {
        channel.getName();     // without "#", null if the channel is no longer known
        channel.getRunningChallenges();
        server.isParticipating(channel);
    }
}

// Stop participating in the challenges of a single channel or of the whole server (channelId null).
// Scores of the affected running challenges are removed, finished challenges keep their results.
client.getDiscordChallengeClient().optOut("guildId", "channelId");
client.getDiscordChallengeClient().optOut("guildId", null);

// Participate again, scores count from now on (404 if there is no such opt-out)
client.getDiscordChallengeClient().optIn("guildId", "channelId");
```

For a user without a linked Discord account, `getChallenges()` returns an empty challenge list (no error), while
`getServers()` fails with `409 CONFLICT`. Check `User.isDiscordLinked()` first. Opt-outs are stored per Mania user and
are kept when Discord is disconnected.

Notes on `getServers()`:
- Only channels that have (or had) challenges are listed, plus channels the user opted out of.
- Servers or channels the user opted out of that the bot no longer knows (bot removed, channel deleted) are still
  listed with a `null` name, so the opt-out can be removed with `optIn()`.
- A channel's `isOptedOut()` only reflects the channel opt-out. Use `DiscordServer.isParticipating(channel)` to also
  take a server opt-out into account.
- The call queries Discord for the bot's servers and their channels, so it can take a moment.

## API Documentation

Full REST API documentation for the backend is available at:
- `C:\workspace-php\vpin-mania\scripts\REST_API_DOCUMENTATION.md`

### Key API Endpoints

| Domain | Base Path | Description |
|--------|-----------|-------------|
| User Auth | `/api/user/*` | User registration, login, password reset |
| Discord Challenges | `/api/user/discord/challenges/*`, `/api/user/discord/servers` | Challenges of the user, Discord servers/channels, opt-outs per server/channel |
| Cabinet | `/api/cabinet/*` | Cabinet CRUD operations |
| Account | `/api/cabinet/{id}/account/*` | Player account management |
| Highscores | `/api/highscores/*` | Score submission and retrieval |
| Rankings | `/api/players/ranks` | Global player rankings |
| Contacts | `/api/cabinet/{id}/contacts/*` | Friend/contact management |
| VPS Tables | `/api/vps/*` | Table metadata and statistics |
| Deny List | `/api/denylist/*` | Score denial management |

## Building

This is a module of the VPin Studio multi-module build and is built together with it:

```bash
mvn clean install
```

## Testing

The tests are integration tests that require a running VPin Mania server instance, so they are skipped by default.
Run them explicitly from this module directory:

```bash
mvn test -DskipTests=false
```

### Test Configuration

Test classes extend `AbstractManiaClientTest` or `AbstractDatabaseTest`:
- `AbstractManiaClientTest`: Integration tests against the REST API
- `AbstractDatabaseTest`: Tests with direct database access

Test utilities are in `src/test/java/.../utils/`:
- `TestAccount.java`: Account test fixtures
- `TestCabinet.java`: Cabinet test fixtures
- `DeleteUser.java`: Test cleanup utilities
- `DeleteCabinet.java`: Test cleanup utilities

## Model Classes

### Core Models

| Model | Description |
|-------|-------------|
| `User` | Authenticated user with email, API key, linked cabinets and Discord account |
| `UserCabinet` | Cabinet linked to a user (id, uuid, displayName) |
| `UserDiscord` | Discord account linked to a user (id, username) |
| `DiscordChallenge` | Discord challenge with table, dates (no end date for open-ended ones), status and the user's score/position |
| `DiscordChallengeOptOut` | Opt-out of the challenges of a Discord server (channelId null) or channel |
| `DiscordServer` | Discord server of the user with name, icon, opt-out state and challenge channels |
| `DiscordChannel` | Challenge channel of a server with name, challenge counts and opt-out state |
| `LoginResponse` | Login response with token, uuid, email |
| `Account` | Player account with display name, initials, type, visibility |
| `Cabinet` | Virtual pinball cabinet with settings and status |
| `Contact` | Connection between two cabinets |
| `TableScore` | Highscore entry for a specific table |
| `RankedAccount` | Account with ranking points and position |
| `ManiaVpsTable` | VPS table metadata with ratings and play counts |
| `PagedVpsTables` | Paginated VPS tables result |

### Enums

| Enum | Values |
|------|--------|
| `AccountType` | `administrator`, `editor`, `defaultUser` |
| `AccountVisibility` | `searchable`, `private` |
| `ContactStatus` | `invited`, `accepted` |

## Error Handling

The client uses Spring's `ResponseStatusException` for error propagation:

```java
try {
    Account account = client.getAccountClient().getAccount(cabinetId, accountId);
} catch (ResponseStatusException e) {
    // Handle HTTP errors (401, 403, 404, etc.)
    HttpStatus status = e.getStatus();
    String message = e.getReason();
}
```

### Special Error Codes

Some endpoints return a `code` field for specific handling:
```java
// EMAIL_NOT_VERIFIED - user needs to verify email before login
```

## Configuration

### Timeouts

Default HTTP timeout is 15 seconds, configured in `RestClient.java`:

```java
public static final int TIMEOUT = 15000;
```

### Date Format

JSON date serialization uses: `yyyy-MM-dd HH:mm:ss`

## Dependencies

Key dependencies (see `pom.xml` for versions):
- `spring-boot-starter-web` - REST client support
- `jackson-databind` - JSON processing
- `commons-lang3` - Utility functions
- `commons-io` - IO utilities
- `imgscalr-lib` - Image resizing for avatars
- `slf4j-api` / `logback-classic` - Logging

## Development Guidelines

### Adding New API Endpoints

1. Create or update the appropriate client class (e.g., `AccountClient.java`)
2. Add model classes to `model/` package if needed
3. Use `getRestClient().get()`, `.post()`, `.put()`, or `.delete()` methods
4. Handle `HttpClientErrorException` and wrap in `ResponseStatusException`
5. Add corresponding tests

### Code Patterns

All client classes follow this pattern:
- Extend `VPinManiaClientService`
- Use `API` constant prefix for endpoints (`/api/`)
- Include `cabinetId` in path for cabinet-scoped endpoints
- Return model objects or collections
- Log operations with timing info
- Throw `ResponseStatusException` on errors

### Input Validation

```java
// Email validation
UserClient.validateEmail(email);  // returns boolean

// Password validation (min 8 chars)
UserClient.validatePassword(password);  // returns boolean
```
