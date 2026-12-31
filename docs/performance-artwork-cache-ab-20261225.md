# Artwork cache capacity A/B — 2026-12-25

Isolated R8 perfRelease only, vivo V2426A, app heap class 256 MiB. 24 MiB control (8 small +16 large) vs Coil-style 20% heap, 51 MiB candidate (17 small +34 large). Same source except test-only intent mode and stats, image dimensions/decoders/reveal/AMLBG untouched. Fresh process each trial, same test library, speed-profile compiled. No system refresh rate modifications. All production APKs remain at 14:09.

## Results
Each run: six tab changes, two passes of six upward + six downward album-grid swipes. A2/B2/A4 additionally returned to Home, Browse, Library twice. All started on same Home/library/album grid by screenshot. LRU hit/miss counters are internal lookups (not request hit rate). Provider count is actual loadArtwork provider path after cache/resize checks, total over entire run including Home startup. CPU timing is wall clock across workers, not a main-thread cost.

| Run | Cache | Provider calls / ms | Reuse resize | Large evict | Cache actual small+large | PSS KiB | Tabs misses / frames | Album pass 1 | Album pass 2 | Return tabs |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| A1 |24|32 /289|7|4|17.3 MiB|348552|8/490|22/1124 max95.01|11/1145 max33.90|-|
| B1 |51|33 /397|6|0|20.4 MiB|336135|6/489|7/1143 max36.89|8/1137 max34.80|-|
| A2 |24 requested, missing log|unverified|unverified|unverified|unverified|600434|3/492|11/1152 max34.65|9/1130 max40.86|9/535 max78.88|
| B2 |51|33 /323|6|0|20.4 MiB|604341|4/492|8/1134 max38.00|12/1139 max45.83|3/540 max47.13|
| A4 |24|33 /314|8|6|16.9 MiB|573106|8/536|7/1144 max35.09|9/1136 max43.81|5/538 max56.55|

A3 aborted before gestures because mode log missing, not a measured run. A2 frame numbers retained as supplementary only. A4 verified config and summary for PID 10056; A1/B1/B2 mode and stats valid. A4 restored first diagnostic APK with identical 24 MiB control behavior, B1/B2 use 51-cap diagnostic APK. Initially A1 high first-scroll peak reduced in B1; A4 confirmed same 24 MiB cache also yields 35 ms peak, fewer misses than B2. Candidate eliminates 4–6 LRU evictions and 1–2 reuse-resize operations, **not provider reads or provider wall time**. B2 returned tabs without any extra provider calls compared with B1, but A4 likewise ended at 33. Overall PSS highly variable by navigation; B2/A4 extended route PSS differs +31 MiB (only +3.5 MiB in retained artwork), not proof of cache-related increase. No stable scroll-frame improvement. Therefore reject globally larger cache as a jank fix. Current small local dataset fits most visible covers; retained evicted entries were not being requested repeatedly enough to affect measured decoding. A disk cache could be tested separately for true cold process load but is not supported as cause of current warm-scroll jank; Android MediaProvider already caches thumbnails.

No reduction of image size, no altering page lifetime/animation, no new cache in production. Existing cache holds bitmaps across close until LRU eviction; visible components retain references even when cache entry evicted. The user asked whether covers are removed before closing the page; normal visible covers do not disappear.

Screen asleep verified, test package uninstalled; com.apple.android.music lastUpdateTime unchanged 07:28:37. Exact production sources restored, tests rerun.
