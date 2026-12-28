# CallStrip

Makes Truecaller's big caller pop-up small. During a call it shows the caller's name in a slim banner and closes the large pop-up and the after-call screen.

**Install:** download the APK from the [latest release](https://github.com/Amrit-PTU/CallStrip/releases/latest) (Android 12 or newer).

You need the Truecaller app: CallStrip only shows what Truecaller already found. It may stop working when Truecaller changes its pop-up.

## Set up

1. Open CallStrip, allow **phone state** (to know when a call starts and ends) and turn on the **CallStrip accessibility service** (to read and close Truecaller's pop-up).
2. In Truecaller's settings, set the caller ID style to the classic pop-up, not full screen.
3. Press **Preview banner**. Drag the banner to move it; tap it to dismiss it.

Closing the large pop-up and closing the after-call screen can each be switched off.

## Privacy

The service only looks at Truecaller's own windows. It reads the name, and takes a picture of the pop-up in memory to match its colour. Nothing is stored or sent. The app has no internet permission.

## Building

- JDK 17 or newer (JDK 21 recommended). Point `JAVA_HOME` at it, or set `org.gradle.java.installations.paths` in your **user** `~/.gradle/gradle.properties`.
- Android SDK with platform 37. Android Studio creates `local.properties` (`sdk.dir=…`) for you; otherwise create it by hand. It is git-ignored.

```
./gradlew assembleRelease        # app/build/outputs/apk/release/app-release.apk
```

Release builds are signed with the debug key of the computer that builds them. Android only installs updates signed with the same key.

## Licence

MIT, see [LICENSE](LICENSE). This is an independent project, not made or approved by Truecaller. It contains no Truecaller code.
