# AutoFarm

A client-side Fabric mod for **Minecraft Java 1.21.11**.

## Control menu

Press **Right Shift** to open the AutoFarm control center.

- **Start PK** selects PK mode for the entered player and sends `/deploy`. Automatic timed payments are paused while PK mode is selected.
- **MMK / AFK** stops PK mode and sends `/afk`.
- **ALL-IN** requests `/coins` and pays the exact balance only when the server response contains an unambiguous whole-number balance. Abbreviated values such as `2.3k` are deliberately rejected.
- **Auto-pay** toggles the existing timed `/pay TheLucaLPG 2` payment.
- **Stop modes** returns the mode state to IDLE.

The menu is client-side. It does not bypass server rules or guarantee that server commands are accepted. PK mode currently selects the mode and sends `/deploy`; the rest of the server-specific menu interaction/follow sequence is not implemented yet.

## Requirements

- Minecraft Java Edition 1.21.11
- Fabric Loader 0.20.1 or newer
- Fabric API 0.141.7+1.21.11
- Java 21

## Build

Run `gradle build` with JDK 21. The distributable JAR is created in `build/libs/`.

## License

MIT


## Remote controller support

The worker client also accepts public chat control requests from the configured controller account `TheLucaLPG`:
- `!afctl pk <player>`
- `!afctl kk <player>`
- `!afctl mmk`
- `!afctl drop`
- `!afctl stop`
- `!afctl payon` / `!afctl payoff`

Only worker clients with this updated build installed respond. The requests are sent as public chat messages and are visible to the server. PK/KK deploy the worker client, not the controller client.
