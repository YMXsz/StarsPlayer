# 星辰播放器真机 Release 性能回归 — 2026-12-25

## 环境与范围
- vivo V2426A，1260×2800；系统动态刷新率。使用当前源代码构建的独立 Release 测试包 mx.starsplayer.music.perftest，非 Debug；不覆盖用户的 Apple 包。
- Perfetto FrameTimeline、gfx/view/wm/dalvik、线程调度；每场景 3 次打开/返回或 4 次滚动；实际操作时间窗口统计。播放器展开、拖动、歌词和队列开合为暂停状态测试；自动换行持续性能另有此前专项测试。
- 22 个有效场景，7462 个应用帧，168 个 App Deadline Missed。最大帧耗时指 FrameTimeline 帧生命周期，不等同于屏幕冻结时长；不同刷新率、静止间隔及窗口不直接按统一 FPS 比较。
- 无源代码或视觉效果改动；测试应用已卸载，原 Apple 包最后更新时间仍为 07:28:37；测试机已熄屏。

## 优先发现
1. 首次资料库滚动：13/317 missed，175.14ms 峰值；Vulkan CreateGraphicsPipeline-CompileAfterCacheMiss 83.03/58.23ms，Vulkan finish frame 154ms。热态复测 2/351 missed、34.75ms 最大值。建议针对闲时管线准备，而不是削减玻璃效果。
2. 空播放列表打开/退出：6/36 missed，69.72ms 最大值，样本较少但三次打开均有迟帧；主线程 traversal 30.34ms、Record View#draw 25.91ms、Recomposer 26.12ms。播放列表集合入口 18/281 missed，三轮仍出现迟帧。建议优先查重组及覆盖层绘制。21 首列表滚动出现一次集中峰值（69.61ms，Vulkan finish frame 38.26ms）；同期 NativeAlloc GC 为相关线索，尚未确认直接因果。
3. 专辑详情首次打开：8/43 missed，71.23ms 最大值；后两次打开各 1 帧 missed（29.34/34.75ms）。首次有重组 32.64ms、Vulkan finish frame 43.50ms、flush layers 37.96ms。首次准备仍需优化，详情内滚动 0/351 missed。
4. 播放器首次展开 122.78ms、首次返回 88.50ms，后续展开最大 37.76ms；主线程 postAndWait 64.43ms，与 RenderThread 绘制同窗。拖动返回三轮分别 6/92、4/94、2/94 missed，最大 52.95ms。仍有残余迟帧，不能直接断定背景或某一个组件为原因。
5. Tab 切换最大 97.19ms，三轮有偶发长帧；主页首次垂直滚动最大 59.44ms，之后无 missed。歌词开合 18/378 missed、最大 28.61ms；队列开合 8/358 missed、最大 35.09ms；较大帧间隔包含低刷新率/静止尾部，需独立复测播放态。

## 统计
| 场景 | 应用帧 | Missed | 占比 | 最大帧生命周期 ms | >50ms |
|---|---:|---:|---:|---:|---:|
| playlist_empty_open_close | 36 | 6 | 16.7% | 69.72 | 5 |
| playlist_entry | 281 | 18 | 6.4% | 49.29 | 0 |
| lyrics_toggle | 378 | 18 | 4.8% | 28.61 | 0 |
| player_expand_close | 275 | 13 | 4.7% | 122.78 | 5 |
| library_root_scroll | 317 | 13 | 4.1% | 175.14 | 7 |
| album_open_close | 400 | 12 | 3% | 71.23 | 5 |
| player_drag_close | 436 | 13 | 3% | 52.95 | 2 |
| songs_scroll | 339 | 9 | 2.7% | 43.63 | 0 |
| artist_open_close | 284 | 7 | 2.5% | 38.88 | 0 |
| queue_toggle | 358 | 8 | 2.2% | 35.09 | 0 |
| browse_vertical_scroll | 356 | 8 | 2.2% | 45.11 | 0 |
| tab_switch | 491 | 9 | 1.8% | 97.19 | 4 |
| artist_detail_scroll | 351 | 6 | 1.7% | 25.01 | 0 |
| playlist_populated_scroll | 344 | 6 | 1.7% | 69.61 | 4 |
| album_grid_scroll | 349 | 6 | 1.7% | 48.47 | 0 |
| home_vertical_scroll | 352 | 4 | 1.1% | 59.44 | 2 |
| playlist_populated_open_close | 484 | 5 | 1% | 52.09 | 2 |
| home_card_horizontal_scroll | 250 | 2 | 0.8% | 31.23 | 0 |
| playlist_empty_scroll | 349 | 2 | 0.6% | 37.84 | 0 |
| library_root_scroll_warm | 351 | 2 | 0.6% | 34.75 | 0 |
| artist_list_scroll | 330 | 1 | 0.3% | 29.73 | 0 |
| album_detail_scroll | 351 | 0 | 0% | 36.87 | 0 |
## 备注
艺人详情样本仅含两个专辑，主要覆盖边界手势。空列表打开样本帧数少，不与持续滚动比例直接比较。一次添加歌曲专辑界面手势触发关闭，已剔除。当前测试包库内有 21 首临时播放列表和空列表，设备原 Apple 包与数据未替换。
原始 trace、逐动作统计与汇总保留在本机临时测试目录 stars-audit-20261225。应通过相同操作、同设备、同刷新条件 A/B 验证优化，不改变动画或背景效果。
