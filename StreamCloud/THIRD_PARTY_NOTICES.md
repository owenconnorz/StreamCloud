# Third-party notices

## YouTube search-filter parameter encoding

The filter field mapping and protobuf parameter format in
`app/src/main/java/com/streamcloud/app/data/youtube/YouTubeSearchFilters.kt` are
adapted from `SearchFilterHelper` in
[MediaServiceCore](https://github.com/yashoncode/MediaServiceCore).

Copyright (c) 2020-present yuliskov. Licensed under the MIT License:

> Permission is hereby granted, free of charge, to any person obtaining a copy
> of this software and associated documentation files (the "Software"), to deal
> in the Software without restriction, including without limitation the rights
> to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
> copies of the Software, and to permit persons to whom the Software is
> furnished to do so, subject to the following conditions:
>
> The above copyright notice and this permission notice shall be included in
> all copies or substantial portions of the Software.
>
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
> IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
> FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
> AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
> LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
> OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
> THE SOFTWARE.

## MeeTube (phone YouTube tab)

Phone builds include MeeTube (https://github.com/yashoncode/meetube) by yashoncode, which builds on
SmartTube by yuliskov, under the GNU General Public License v3.0. The source, upstream commit and
StreamCloud's changes are listed in `StreamCloud/streamcloudYT/README.md`; license texts and
MeeTube's own third-party notices are in `StreamCloud/streamcloudYT/`.

## Android TV YouTube tab

The Android TV YouTube tab includes the Android TV client from
https://github.com/yashoncode/meetube-tv by yashoncode, under the GNU General Public License v3.0.
StreamCloud vendors upstream commit `9396ad297b967d983fd6d61f51115418ce9e1863`; the source, build
instructions, and StreamCloud-specific changes are in `StreamCloud/streamcloudYTTV/`. The upstream license
is included at `StreamCloud/streamcloudYTTV/upstream/LICENSE`.
