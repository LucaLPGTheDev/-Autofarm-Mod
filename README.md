# AutoFarm

A client-side Fabric mod for **Minecraft Java 1.21.11**.

## Features

- Automatically jumps every 30 seconds while in a loaded world. If the timer expires while you are airborne, it waits until you land.
- Sends `/pay TheLucaLPG 2` every 60 seconds.
- Accepts the controller chat command `!af mk <username>` and sends `/pay <username> 2` once from each client running this mod.
- Only accepts group-payment commands from the Minecraft account named `TheLucaLPG` (case-insensitive).
- Timers pause when you are not in a loaded world.

## Group payment command

From the controller account **TheLucaLPG**, send this as a normal server chat message:

```text
!af mk TheLucaLPG
```

Every connected client running this updated mod will send `/pay TheLucaLPG 2` from its own account. Replace the example recipient with any valid Minecraft username (1–16 letters, numbers, or underscores).

This works only when the server delivers the controller's player-chat message to the other clients. It does not discover or control clients that are offline, on another server, or not running this mod. The command is visible in chat and is not encrypted.

## Requirements

- Minecraft Java Edition 1.21.11
- Fabric Loader 0.20.1 or newer
- Fabric API 0.141.7+1.21.11
- Java 21

## Install

1. Install Fabric for Minecraft 1.21.11.
2. Install the matching Fabric API.
3. Download the built mod JAR from the repository's Actions build artifact.
4. Put the mod JAR in your Minecraft `mods` folder.
5. Launch the Fabric 1.21.11 profile.

## Build from source

Install JDK 21 and Gradle 9.2.1, then run:

```sh
gradle build
```

The distributable JAR is created in `build/libs/`.

## Notes

This mod sends payment commands as the logged-in player. Make sure the server permits automated commands and that each account owner has agreed to the payments. The timed payment to `TheLucaLPG` remains enabled alongside the group command.

## License

MIT
