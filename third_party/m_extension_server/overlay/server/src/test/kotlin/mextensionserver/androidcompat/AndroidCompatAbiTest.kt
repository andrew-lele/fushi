package mextensionserver.androidcompat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * 真扩展 APK 的 dex 从 `android.*` 链接的成员，桌面侧车必须给得出来。
 *
 * 为什么源码层「能编译」证明不了任何事：dex 按描述符链接，`AndroidCompat` 只是手写的 SDK 子集，
 * 而 Suwayomi 的 `android-jar` stub 包**故意不收 AndroidCompat 已经实现的类**（里面根本没有
 * `Rect.class`），所以这些类在运行时只有侧车这一份实现——少一个成员就是扩展第一次调用时的
 * `NoSuchMethodError`，而宿主那边只看到 500（BUG-6055：gigaviewer 的 `#scramble` 调
 * `Rect.set(int,int,int,int)`，整类打乱页全 500）。
 *
 * 夹具 `androidcompat-abi-refs.txt` 是真 APK 的 dex 表里抽出来的（只读 `method_ids` /
 * `field_ids`，一行扩展代码都没跑），头部记着语料与 sha256。
 */
class AndroidCompatAbiTest {
    private val loader: ClassLoader = javaClass.classLoader

    @Test
    fun `every android member real extensions link against resolves on the sidecar`() {
        val lines = AbiRefs.load("/androidcompat-abi-refs.txt", loader)
        assertTrue(lines.size > 50, "fixture unexpectedly small: ${lines.size}")
        // 夹具是重新抽出来的（换语料就会重生成），这条钉住那个把 BUG-6055 钉死的方法：
        // 语料一旦被缩到只剩几个 grep 得到的东西，这条会先红。
        assertTrue(
            lines.any { it.endsWith("Landroid/graphics/Rect;->set(IIII)V") },
            "夹具里没有 Rect.set(int,int,int,int) —— 语料退化了，BUG-6055 的回归点丢了",
        )
        val missing = lines.filterNot { AbiRefs.resolves(it, loader) }
        if (missing.isNotEmpty()) {
            fail(
                "sidecar 缺少 ${missing.size} 个真扩展会链接的 android 成员" +
                    "（扩展按描述符链接，缺一个就是运行期 NoSuchMethodError）：\n" +
                    missing.joinToString("\n"),
            )
        }
    }

    @Test
    fun `the pinned members come from AndroidCompat, not from the android-jar stub`() {
        // 整条规则的支点：stub 包不收 AndroidCompat 已实现的类，所以 Rect 只可能是侧车这份。
        // 哪天 stub 开始收它，夹具的前提就变了（于是「缺成员」不再必然是 NoSuchMethodError，
        // 而是可能被 stub 的 Stub! 顶掉），这条会先红，逼人重新读夹具头部。
        val rect = AbiRefs.classFor("Landroid/graphics/Rect;", loader) ?: fail("Rect 取不到")
        val origin =
            rect.protectionDomain?.codeSource?.location?.toString()
                ?: fail("Rect 没有 code source —— 夹具前提无法核对")
        assertTrue(
            origin.contains("AndroidCompat"),
            "Rect 来自 $origin，不是 AndroidCompat —— android-jar 开始收侧车已实现的类了，" +
                "androidcompat-abi-refs.txt 头的说法需要重写",
        )
    }

    @Test
    fun `fixture rejects a member nothing implements`() {
        // 变异自检：夹具里追加一条不存在的描述符，解析必须红——否则上面那条测试是个恒真式。
        assertEquals(
            false,
            AbiRefs.resolves("M Landroid/graphics/Rect;->noSuchMemberToolExists(II)V", loader),
        )
        assertEquals(false, AbiRefs.resolves("M Lno/such/Tool;->boom()V", loader))
    }
}
