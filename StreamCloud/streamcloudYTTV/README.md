# Embedded YouTube TV client

StreamCloud's Android TV YouTube tab uses the Android TV client from
[yashoncode/meetube-tv](https://github.com/yashoncode/meetube-tv), vendored at
upstream commit `9396ad297b967d983fd6d61f51115418ce9e1863`.

The TV interface and native video bridge run only in StreamCloud's TV build.
The embedded activity has no separate launcher entry, uses StreamCloud's
application ID, and returns to StreamCloud when Back exits the YouTube home
screen. Its WebView runs in the isolated `:youtube` process with its own Android
WebView data directory.

The app uses StreamCloud branding. Upstream self-updates, donation links, and
standalone companion apps are not offered from this embedded client. The
upstream license and third-party notices remain in `upstream/`.

## Build

From this directory's parent:

```sh
cd streamcloudYTTV/upstream
npm ci
npm run build
cd ../..
./gradlew :app:assembleTvDebug
```

The web assets are generated under the upstream directory's ignored Android
assets folder and are packaged only into the TV APK. Android builds use
StreamCloud's existing Media3 and OkHttp versions; the upstream fast-fallback
OkHttp 5 option is omitted because the app pins OkHttp 4.12.
