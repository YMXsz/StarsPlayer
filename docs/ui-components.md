# StarsPlayer UI components

Views pass state, callbacks and a placement modifier. Keep the hit target, stock icon and effect in the component.
Multiple visible controls may use the same component, but each retains its own hit target, accessibility node and backdrop.

| Family | Entry point |
| --- | --- |
| Icon, text and pill actions | StarsButtons.kt (StarsActionButton, StarsGlassGlyphButton, StarsLabelButton, StarsPillButton) |
| Toolbar and back | StarsGlassToolbar.kt, StarsBackButton.kt |
| Playback, skip and mini strip | StarsPlaybackButtons.kt (StarsPlayPauseButton, StarsSkipButton, StarsMiniPlayerContent) |
| Bottom navigation and search scope | StarsBottomTabs.kt (StarsBottomTabs, StarsSearchScopeTabs) |
| Glass menu and submenu shell | ui/theme/StarsGlass.kt (StarsGlassMenu, StarsOverlappingMenu) |
| Song menus | StarsSongMenus.kt (SharedSongMenu, SongRowMenuHost) |
| Common detail-menu rows and confirmation | StarsDetailMenuParts.kt |

Keep navigation stacks, playlist changes and playback policy in the owning view/controller. Do not redraw a common control to change its action.
Cover cards, list rows, gesture handles and input controls keep their own behavior; they are not interchangeable with toolbar buttons.
The Tab bar and mini player have one resident StarsAppBottomChrome host above the route content. Route transitions do not own either control. Expanded playback takes input above the Tab bar throughout its morph; Settings and Add Music are modal windows over the same retained scene.

Modal coverage does not change the background route or its toolbar scene. Covered chrome keeps Glasmio refraction, uses a more tinted Clear-to-Tinted diffusion value (0.75), and pauses adaptive chrome luminance probes. Playback, Settings and Add Music share a single black backdrop scrim at 25% opacity, animated by sheet presentation. The foreground modal uses its normal appearance.

Anchored menus share a 194–260 dp width range. Long menus show eight full rows, the continuation divider and half the following gap; the ninth row itself is hidden until scrolling. Portrait uses the system-bar bounds; landscape uses the whole display with no per-menu vertical exclusion bands.
