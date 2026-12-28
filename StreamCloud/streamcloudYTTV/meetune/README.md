# StreamCloud Music TV module

This source snapshot comes from
[yashoncode/meetube-tv](https://github.com/yashoncode/meetube-tv), commit
`5568ee58ab7d31acb53fcdc37f3caffbad387b05`, under
`android/meetune/src/main/`. It is compiled into StreamCloud's TV APK and is
not installed as a separate package.

The Activity and playback/download services run in StreamCloud's isolated
`:youtube` process. The TV Music navigation item launches the bundled Activity.
The screen uses a standalone music account flow because StreamCloud's TV
navigation does not originate from the upstream YouTube client's WebView account handoff.

The upstream build configuration was adapted to StreamCloud's Android Gradle
Plugin, Kotlin, Compose, Media3, OkHttp, and YouTube API baselines. The app's
existing `youtubeapi`, `sharedutils`, and `mediaserviceinterfaces` projects
replace the upstream TV app's generated local Maven artifacts.

The original MeeTube TV and MeeTune TV projects are GPL-3.0. The bundled music
screens and player credit Nuvio One and BitChord as upstream describes. See the bundled
`../upstream/LICENSE` and the upstream repository's README and license for
attribution and terms.
