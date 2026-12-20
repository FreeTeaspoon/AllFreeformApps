# All Freeform Apps

> **Archived** — Development moved to **HyperOS Tweaks 2.4.0** under **Floating windows**.
> The combined project is private. For migration, disable this standalone
> module, grant HyperOS Tweaks access to System Framework and Security Center, Security Core and System Launcher,
> turn on **Floating windows** and reboot. For rollback, turn off the combined
> feature, re-enable this module and reboot. Keep only one implementation enabled.

LSPosed module for HyperOS 4 that puts every launcher app in the floating-window
**Available apps** list, including apps Xiaomi treats as not resizeable.

Revolut is the usual case: it already opens as a tall small window, it just never
shows up in that picker so you cannot pin it.

## Why

`android.util.MiuiMultiWindowUtils.isForceResizeable()` is hardcoded to `false` on
this build. Security Center's sidebar editor (`DockAppEditActivity`) loads Available
apps from `MiuiMultiWindowUtils.getFreeformSuggestionList()`, which keeps a package
only when that flag is true or the launcher activity is resizeable. Banking apps
that set `resizeableActivity=false` are dropped, then cached in
`sFreeformPackageNotSupport` so later visits stay empty.

## What it hooks

- `MiuiMultiWindowUtils.isForceResizeable` / `packageSupportFreeform` / resize checks
- `getFreeformBlackList` returns empty
- `getFreeformSuggestionList` is filled with every package that has a launcher icon
- `MiuiMultiWindowAdapter.sFreeformPackageNotSupport` is cleared so old cache entries
  cannot hide an app
- `system_server`: `Task.isResizeable` and `mDevEnableNonResizableMultiWindow` so
  those apps launch as a normal freeform window instead of the tall fallback

Default scope: System Framework, Security Center, Security Core, Home.

## Install

1. `./gradlew :app:assembleRelease`
2. Install the APK.
3. LSPosed Manager, Modules, enable **All Freeform Apps** with the recommended scope.
4. Force-stop Security Center to refresh the picker. Reboot if you also want the
   `system_server` launch hooks.

```bash
adb logcat -s AllFreeformApps
```
