# Search genre template and global content handoff — 2026-12-26

## Changes
- Before: each genre card called HubArtwork/rememberListArtwork (384px) on mounting its lazy row. While ArtworkLoad.Loading, the full tile including title was absent; individual decodes and 150ms fade yielded visible gaps and sequential emergence.
- Now: HubCatalog precomputes immutable SearchGenreSlot values for real nonempty tags only, using ten fixed vivid reference-color templates in slot order, cycling for additional genres. No hidden blank slots are mounted or shown. The original 1.78 aspect ratio, 13dp corners, grid count (portrait 2 / landscape 4), title placement and label are unchanged. Existing actual genre-cover artwork stays above template with original tint and bottom shade; a missing image leaves the template + title visible.
- Existing artwork cache/IO dispatcher deduplicates album IDs and prepares an atomic cover batch for up to 24 entry slots (all ten present on the device). No per-tile decode/visibility gate/reveal animation on Search entry. Very large catalogs retain all slots, prepare farther covers in complete rows without hiding rectangles/titles, and avoid unbounded retained bitmap allocations.
- Warm batch waits until visible navigation content first submits/records its initial prepared frame, or selection of Search starts it immediately; an 800ms background scheduling fallback avoids indefinite deferral if navigation changes before the ready callback. If search is selected before batch readiness, the existing route-local loading handoff covers content; no additional artificial delay. Active search is not deliberately blocked by landing-card preparation.
- Global loader can detect initially unready, mounted artwork in ordinary navigation destinations, mask incomplete first content and use the existing render-commit fade. Once first presentation is ready, scroll/later cover loads do not reactivate it. Prepared pages go straight through. Matched album-cover navigation keeps its existing source-anchor flight, and player/lyrics/queue reside exclusively in the existing independent overlay (no global loader added to it). Tab bar/mini-player remain above the page content loader.

## Real Release verification
vivo V2426A, isolated perfRelease R8 with no DEBUGGABLE flag. Previous baseline at 10:17:05. Baseline screen recording at 20fps analysis resolution shows four blank bordered genre tiles on first search frame, then individual fades. Candidate has all ten cards and the covers visible together on first search frame. Exact text/bounds signature matched the baseline, all real genres retained. Tapping genre opens its tracks and Back works. Landscape uses four columns. Player and queue opened normally without page loading; original player position unchanged.

Perfetto early launch → search after 900ms, three repetitions per variant:
| version | start -W ms | startup ImageDecoder counts / sum ms | search ImageDecoder counts / sum ms | search app deadline misses |
|---|---:|---:|---:|---:|
| before 1 | 222 | 5 / 28.27 | 3 / 9.59 | 0 |
| before 2 | 209 | 5 / 31.39 | 3 / 10.07 | 0 |
| before 3 | 189 | 5 / 30.09 | 3 / 13.35 | 0 |
| eager 1 | 221 | 10 / 48.96 | 0 / 0 | 0 |
| eager 2 | 229 | 10 / 52.66 | 0 / 0 | 1 |
| eager 3 | 203 | 10 / 54.26 | 0 / 0 | 0 |
| final 1 | 214 | 8 / 36.47 | 0 / 0 | 0 |
| final 2 | 206 | 8 / 37.53 | 0 / 0 | 0 |
| final 3 | 230 | 8 / 38.36 | 0 / 0 | 0 |

Final total decode count equals baseline (8), instead of eager candidate 10, and all decodes finish before Search. App cold launch median 209→214ms (no claim of improved startup); search P95 17.51/22.02/21.56→20.54/17.12/20.50ms, no app deadline misses either baseline or final. Main user-visible result is simultaneous presentation and avoiding card-level loading, not a guaranteed overall FPS gain. All source changes are shared by both production variants; final isolated package installed 10:49:39, original signed Apple package preserved.