# Top control sampling isolation and phase reads – 2026-12-25 18:50–18:56

A single isolated R8 APK, original real artwork in all conditions. A = normal controlBackdrop. B = replace only header control group source with uniform CanvasBackdrop(ground); leave actual content, status mask, bottom glass and geometry intact. C = keep original visual source but use derivedStateOf for status mask visible and toolbar settled booleans, based on Glasmio PR20. Every mode verified via StarsHeaderProbe PID log; empty playlist collection verified via screenshot. The user's new requirement about divider mask is separate from this top lens control sampling test.

| Run | Tabs misses/frames peak ms | Empty playlist collection | Album scroll |
|---|---:|---:|---:|
| A1 normal |21/479 69.63|8/295 40.95|0/381 32.64|
| B1 flat top |6/497 61.39|7/298 47.90|1/380 29.43|
| C1 phase reads |3/503 53.38|32/281 47.35|3/378 53.66|
| A2 normal |5/489 61.97|5/292 41.06|3/379 33.40|
| B2 flat top |12/479 68.41|8/297 40.09|3/410 32.74|
| C2 phase reads |5/494 62.69|4/288 44.26|1/380 33.09|

Normal 26/968 vs flat top 18/976 Tab misses, but A2 5 beats both B runs. Empty collection 13/587 vs 15/595; no stable improvement, even though individual B1 tabs look better. Frame capture B1 shows original 10 decoder calls still exist, 12 readbacks vs same A1, prepareTree mean ~1.56ms in both, buffer-release wait max20.77ms A1 vs4.70ms B1; one run cannot establish causality. C shows 8/997 tab misses but empty collection 36/569 including one severe regression; test repeat C2 alone improves, not enough evidence to retain. No production header-control behavior changes; source MainActivity and LibraryToolbarMenus restored exact backups before device testing. No repeated forced refresh rates or cache sizing changes. Real artwork A/B from previous stage is a clearer contributor to Tab render peaks than header-control sampling by itself. Next step if needed: isolate actual bitmap upload/first paint readiness with same content, or compare firmware/presentation path on another device; no visual downgrade.