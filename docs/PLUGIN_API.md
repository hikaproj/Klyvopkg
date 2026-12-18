# Browser Plugin SDK (`window.klyvo`)

Klyvopkg embeds an isolated JavaScript/CSS user-script bridge inside its WebView browser.

## Execution Lifecycle

Each plugin specifies when it executes via `runAt`:
- `DOCUMENT_START`: Injected at `onPageStarted` as soon as navigation begins.
- `DOCUMENT_END`: Injected at `onPageFinished` after the DOM finishes loading.

URL filtering uses glob patterns (`*` wildcard matching against the active page URL).

## `window.klyvo` API Reference

All methods are permission-gated according to the `PluginPermission` flags enabled on the plugin.

| Method | Permission Required | Description |
|---|---|---|
| `window.klyvo.toast(message)` | `TOAST` | Displays a native Android snackbar inside Klyvopkg. |
| `window.klyvo.log(message)` | *(always enabled)* | Appends a timestamped line to the SDK Console log viewer. |
| `window.klyvo.getStorage(key)` | `STORAGE` | Reads a persistent string value scoped per plugin ID. |
| `window.klyvo.setStorage(key, value)` | `STORAGE` | Writes a persistent string value to device storage. |
| `window.klyvo.injectCss(cssText)` | `DOM_CSS` | Appends a `<style>` element to `document.head`. |
| `window.klyvo.downloadAndInspect(url)` | `DOWNLOAD_PACKAGE` | Downloads a remote package file and opens it in Package Inspector. |
| `window.klyvo.getClipboardText()` | `CLIPBOARD` | Reads plain text from the Android clipboard when permitted. |
| `window.klyvo.copyText(text)` | `CLIPBOARD` | Writes text to the Android clipboard. |
| `window.klyvo.getMeta()` | `PAGE_METADATA` | Returns page URL, title, and plugin ID metadata. |

## JSON Import Schema

Plugins can be imported directly from a `.js` URL or a structured `.json` manifest URL:

```json
{
  "id": "example_helper",
  "name": "Download Link Highlighter",
  "description": "Marks package links on release pages",
  "matchPattern": "*github.com*",
  "runAt": "DOCUMENT_END",
  "permissions": ["DOM_CSS", "TOAST", "DOWNLOAD_PACKAGE"],
  "cssPayload": "a[href$='.apk'] { outline: 2px solid #0047AB; }",
  "jsPayload": "window.klyvo.toast('Highlighter active');",
  "enabled": true
}
```
