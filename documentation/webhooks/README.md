# Webhooks

Webhooks send an HTTP call to your own endpoint whenever something happens on the cabinet. Use them to integrate
VPin Studio with home automation (Home Assistant, Node-RED, n8n, IFTTT, …) or your own services.

Webhooks are configured in **Preferences → Webhooks**. A **webhook set** has a name, an "Enabled" flag and one
webhook per event source. Disabled sets and webhooks without endpoint URL are not called.

## Event sources

| Webhook | `type` | Events | `id` |
|---|---|---|---|
| Games | `game` | create (new table found or uploaded), update (you saved the table data, the VPS link or the version), delete (table deleted from the frontend) | game id |
| Highscores | `score` | update, once per changed highscore position | **game id** |
| Players | `player` | create, update, delete | player id |
| Game Pause / Unpause | `pause` / `unpause` | update (pause menu shown / hidden) | game id |
| Table Launch / Exit | `launch` / `exit` | update | game id |

Only the event types checked for a webhook are sent. Internal updates of a table (highscore event logs, VPS update
checks, launches) don't send a "game update".

## Requests

| Event | Method | URL | Body |
|---|---|---|---|
| create | `POST` | endpoint | JSON payload |
| update | `PUT` (or `POST`, see "Update Method") | endpoint | JSON payload |
| delete | `DELETE` | `<endpoint>/<id>`, custom parameters as query parameters | none |

Each webhook can add **custom parameters** (`key=value;key=value`, sent in the payload) and **HTTP headers**
(`Name=Value;…`, e.g. `Authorization=Bearer <token>`). A value may contain `=`.

A call counts as successful if the endpoint answers with a 2xx status, the response body is ignored. Connect timeout
is 5 s, the request timeout 10 s. A receiver that can't be reached is retried once after 2 s. Calls to the same
endpoint are sent one after another in event order.

Use **Send Test** to send a sample call (`"test": true`, `"id": 0`). The result of the last call of every webhook is
shown below it.

## Payload

```json
{
  "type": "score",
  "event": "update",
  "timestamp": "2026-11-29T14:20:00.123Z",
  "webhookSet": "Home Assistant",
  "data": {
    "game": {
      "id": 42,
      "name": "Attack from Mars",
      "gameName": "Attack from Mars (Bally 1995)",
      "fileName": "Attack from Mars (Bally 1995).vpx",
      "rom": "afm_113b",
      "emulatorId": 1,
      "emulator": "Visual Pinball X",
      "vpsTableId": "…",
      "vpsVersionId": "…"
    },
    "position": 1,
    "score": 7500000000,
    "formattedScore": "7.500.000.000",
    "initials": "ABC",
    "player": "Alice",
    "oldScore": 6200000000,
    "oldInitials": "XYZ",
    "scoreCount": 4,
    "origin": "USER_INITIATED"
  },
  "token": "my-custom-parameter",
  "id": 42
}
```

- `id` and the custom parameters are sent exactly as in older versions. `type`, `event`, `timestamp`, `webhookSet`,
  `data` (and `test`) were added in a later version.
- A custom parameter with the name of an added field wins over that field. `id` always wins.
- `data` for `game`, `pause`, `unpause`, `launch` and `exit` contains the game fields shown above, for `player` the
  fields `id`, `name` and `initials`. Delete calls have no `data`.

## REST API

The server also offers a small API to manage webhook sets from other tools:

| Method | Path | Description |
|---|---|---|
| `GET` | `/api/v1/webhooks` | All webhook sets |
| `POST` | `/api/v1/webhooks` | Create or replace a set (matched by `uuid`, generated when missing; `name` is required) |
| `DELETE` | `/api/v1/webhooks/{uuid}` | Delete a set, `false` if it doesn't exist |
| `POST` | `/api/v1/webhooks/test` | Send a sample call: `{"type": "game", "eventType": "update", "webhook": {…}}` |
| `GET` | `/api/v1/webhooks/status` | The result of the last call of every webhook since the server start |
