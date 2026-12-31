# NestPilot UI dump helper

Android's stock `uiautomator dump` waits up to ten seconds for the UI to become
idle and returns `ERROR: could not get idle state.` for apps with continuous
animations (for example the NetEase Cloud Music home screen). NestPilot instead
runs this tiny JUnit 3 test in the guest via `app_process`, with the device's
`android.test.base.jar`, `android.test.runner.jar`, `android.test.mock.jar`
and `uiautomator.jar` on the classpath. (The stock `uiautomator runtest`
launcher on this image omits `android.test.base.jar`, which its runner needs.)
The test calls `UiDevice.dumpWindowHierarchy`, which only reads the active
accessibility root and does not wait for idle. It retries for up to about
1.8 seconds when a window transition leaves the root momentarily null.

The compiled dex jar is shipped as
`app/src/main/assets/uiautomator/nestpilot-uiautomator.jar`. The test source is
in `src/`; `stubs/` contains compile-time declarations only (they are not put in
the shipped jar). Rebuild after changing the helper with:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\tools\uiautomator-helper\build.ps1
```

The helper class is `org.nestbox.app.pilot.NestPilotUiDumpTest`. It accepts the
`output` instrumentation argument as a file name under `/data/local/tmp`
(default `nestpilot-ui.xml`). `VirtualPhone.kt` copies the jar from app assets
into the guest's `/data/local/tmp` and invokes this runner with
`-e class org.nestbox.app.pilot.NestPilotUiDumpTest -e output <name>
-e jars <jar path>`.
