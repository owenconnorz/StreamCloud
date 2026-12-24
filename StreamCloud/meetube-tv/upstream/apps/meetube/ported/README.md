# Code ported from other projects

Code in the app's own scripts that was written after another project's, with that project's licence.

| Where | What | From | Licence | Source |
|---|---|---|---|---|
| `src/youtube/player/sentences.ts` (built into `parse.js`) | The subtitle style "Sentence by sentence": a port to TypeScript of Electric Eel's `Sentences.java`, and of how its ExoPlayer 2.10 WebVTT decoder (`WebvttDecoder`, `WebvttCueParser`, `WebvttSubtitle`) reads a file. Ported by okanakgul05 (pull request 35) | Electric Eel commit fb8b57122afd96f57d97eaddc025ef6ce3fca8f8 (2026-12-12) | Electric Eel: MIT, Copyright (c) 2020-present yuliskov, see `electriceel-LICENSE.txt`. ExoPlayer: Apache License 2.0, Copyright (C) 2016 The Android Open Source Project, see `exoplayer-LICENSE.txt`; changed here: its WebVTT reading written anew in TypeScript, only what the sentences take | https://github.com/cygnusx-1-org/electriceel |

`sentences.ts` is a port, not a copy: the same rules and numbers, the same sentences at the same times for the same file (checked against Electric Eel's own code run on the same files), with the differences it lists in its comments (marked "Not as in Electric Eel"). It makes no network calls.
