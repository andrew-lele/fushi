## BUG-6055 · 桌面 sidecar 里 GigaViewer `#scramble` 页永远取不到——AndroidCompat 的 Rect 少了 set()

- **报告**：2026-12-11（用户：本地构建的 Shonen Jump+ 扩展读杂志号，Fushi 报「The source returned an error (HTTP 500)」）
- **真实性**：✅ 真 bug（根因 `third_party/m_extension_server/upstream_src/AndroidCompat/src/main/java/android/graphics/Rect.java`：整类只有字段、构造器与 `getWidth()/getHeight()`，`set(int,int,int,int)` 等几何方法一个都没有；扩展 dex 是对着真 android.jar 编的，运行期才在 sidecar 里解析，所以缺方法不是编译错，而是 `NoSuchMethodError`）
- **[x] ① 已修复** — `third_party/m_extension_server/overlay/AndroidCompat/src/main/java/android/graphics/Rect.java`：按 AOSP 补齐 `set`×2 / `setEmpty` / `isEmpty` / `width` / `height` / `centerX` / `centerY` / `exactCenterX` / `exactCenterY` / `sort` / `offset`×2 / `offsetTo` / `inset` / `contains`×3 / `intersect`×2 / `intersects`×2 / `setIntersect` / `union`×3 / `equals` / `hashCode` / `toString`，并修掉上游拷贝构造器从 `this` 而非入参取值的错写（分支 `fix/mihon-androidcompat-rect`）
- **[x] ② 已加自动化测试** — `third_party/m_extension_server/overlay/server/src/test/kotlin/mextensionserver/androidcompat/RectTest.kt`（10 个用例按 AOSP 语义钉住几何与空矩形规则，含拷贝构造器回归）
- **[x] ③ 已补整类防线** — `overlay/server/src/test/kotlin/mextensionserver/androidcompat/AndroidCompatAbiTest.kt` + 夹具 `overlay/server/src/test/resources/androidcompat-abi-refs.txt`（13 个真 keiyoushi release APK 的 dex 里抽出的 77 条 `android.*` 引用，含 `Rect.set(IIII)V`；把 overlay 的 `Rect.java` 换回上游原样，这条测试即以「sidecar 缺少 1 个真扩展会链接的 android 成员：M Landroid/graphics/Rect;->set(IIII)V」变红）
- **[x] ④ 已核对可解析面** — 同一批 dex 另有 27 条引用落在 `android/app/Activity`、`android/content/res/Resources`、`android/widget/TextView`、`android/graphics/Point`、`android/util/DisplayMetrics`、`android/os/LocaleList`、WebView 回调类型上：这些类 `AndroidCompat` 不实现，由 Suwayomi 的 `com.github.Suwayomi:android-jar` 提供（该 jar **故意不收 AndroidCompat 已有的类**，所以运行时 `android.graphics.Rect` 只有侧车这一份实现），API 恒在、方法体抛 `RuntimeException: Stub!`，因此不进夹具——它们不是 `NoSuchMethodError` 那一类
- **[x] ⑤ 已不再伪装成源站错误** — sidecar `DalvikHandler.errorResponse` 把「`LinkageError` 缺的是 `android.*` 成员」归成 `errorKind: shimMissing` 并回传 `missingMember`（签名）；宿主 `decodeErrorResponse` 变成 `MihonRuntimeException(SHIM_MISSING)`，`describeOnlineSourceErrorText` 渲染成「该来源需要 <签名>，而此桌面版的 Android 运行时尚未实现它」（17 种语言的 `online_source_error_shim_missing`）。以前这一类只能是 `BRIDGE_HTTP_500` → 界面一句「源站返回错误」
- **备注**：桌面 only——Android 上是真的 `android.graphics`，同一条路径本来就能跑。用户侧现象是「源站报 HTTP 500」，真实栈在 `~/Library/Application Support/app.fushi.reader/mihon/logs/sidecar.log`。

### 根因

GigaViewer 系的源把「拼图打乱」的页用 `Page.imageUrl` 上的 `#scramble` 片段标记，扩展自带的
`ImageInterceptor` 在 OkHttp 链上重排：`BitmapFactory.decodeStream` → `unscramble()` → `compress`。
`unscramble()` 每块都调一次 `Rect.set(int,int,int,int)`（`lib-multisrc/gigaviewer/.../ImageInterceptor.kt`），
而桌面 sidecar 的 `AndroidCompat` 里 `Rect` 只有字段和两个尺寸方法：

```
java.lang.NoSuchMethodError: 'void android.graphics.Rect.set(int, int, int, int)'
	at eu.kanade.tachiyomi.multisrc.gigaviewer.ImageInterceptor.unscramble(Unknown Source)
	at mextensionserver.impl.MihonImageProxy.open(MihonImageProxy.kt:100)
```

同一份扩展在 Android 宿主上正常（真 `android.graphics.Rect`），桌面 sidecar 的图片代理直接 500，
宿主侧只看到 `MihonRuntimeException(IMAGE_HTTP_500)`。

这一类问题的机制是：`AndroidCompat` 是手写的 Android SDK 子集，缺哪个方法只有在某个扩展真的调用它时才炸，
且炸点在运行期、报错被宿主概括成「HTTP 500」。同一个类里还躺着一处同源的错写——`Rect(Rect r)` 拷贝
构造器把 `this` 的字段赋回自己（永远得到 0），一并按 AOSP 修掉。

**这不是「补一个方法」就能收尾的 bug，而是一类 bug 的样本**：`AndroidCompat` 手写覆盖了哪些类，运行时
就只有这一份实现（stub jar 不重复提供），所以「侧车实现过的类」必须对扩展按描述符完整——而在此之前
没有任何东西审计过这件事，`anime-extension-abi-refs.txt` 那套 dex 引用夹具只覆盖**宿主 ABI**（178 条里
`android.*` 有 0 条）。现在两条夹具用同一个解析器（`androidcompat/AbiRefs.kt`）：宿主 ABI 一份、
`android.*` 一份，下一个缺失成员会在 `:server:test` 里带着描述符变红，而不是等谁来打开一张打乱页。

### 影响面

所有走「打乱页」的 GigaViewer 源（少年ジャンプ＋ 的杂志号与部分连载、以及共用该 theme 的其它站）在**桌面**上都读不到页；
纯色/未打乱的页不受影响，所以症状看起来像「某些章节能读、某些不能」。
