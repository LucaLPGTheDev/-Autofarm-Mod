# AutoFarm

A client-side Fabric mod for **Minecraft Java 1.21.11**.

## Features

- Automatically jumps every 30 seconds while in a loaded world. If the timer expires while you are airborne, it waits until you land.
- Sends `/pay TheLucaLPG 2` every 60 seconds.
- Timers pause when you are not in a loaded world.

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

This mod sends the payment command as the logged-in player. Make sure the server permits automated commands and that the account has enough funds. The payment recipient and amount are currently hard-coded as requested.

## License

MIT
