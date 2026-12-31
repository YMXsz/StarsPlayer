# Debug startup VerifyError (2026-12-25)

Android Studio Run installed `mx.starsplayer.music` at 19:48:58. Logcat recorded `VerifyError` instantiating MainActivity at 19:49:01, with `Rejecting invocation, expected 0 argument registers, method signature has 1 or more`. `javap -p` on Debug MainActivity.class showed a generated `GlasmioMenuHost` content closure, `onCreate$lambda$1$0$0$0$11$498`, with 256 parameter register words. DEX invoke-range has an 8-bit argument count; its generated invoke overflowed. This is an unoptimized/Debug bytecode issue, independent of AMLBG rendering.

`RootScrollStates` now groups 16 existing independently remembered/savable list and grid states into a stable holder. Each retains exactly the same state semantics; no layout, scroll effect, or renderer is altered. The maximum MainActivity method is now 241 parameter words (next largest 178). New development unit test `MainActivityDexRegisterBudgetTest` checks the 255-word DEX invocation limit including receiver and wide parameters. No test code is packaged into release.

Debug assembled and installed in place without clearing data. ADB `am start -W` returned `Status: ok`, cold launch 878 ms; the real vivo showed the welcome page with stable foreground activity and live PID. No new crash was present at subsequent check. The new regression unit test passed.
