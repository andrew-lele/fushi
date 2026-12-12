package mextensionserver.androidcompat

/**
 * 按 dex 描述符解析 ABI 引用行 —— `M <owner>-><name><descriptor>` / `F <owner>-><name>:<type>`。
 *
 * 扩展的 dex 是**按描述符链接**的：宿主少一个方法，源码层怎么改都编译得过，第一次调用才
 * `NoSuchMethodError`。两份夹具（`anime-extension-abi-refs.txt` 的宿主 ABI、
 * `androidcompat-abi-refs.txt` 的 AndroidCompat ABI）都靠这里逐条解析，规则必须完全一致，
 * 否则「这条能解析」本身就不值得信。
 *
 * 反射全程兜 `LinkageError`：类取得到、`getDeclaredMethods()` 却可能因为某个成员签名引用了缺失
 * 的类型而整个炸掉（`android-jar` 的 `TextView` 就是——签名里有 Java 侧不存在的
 * `android.text.TextWatcher`）。这里把「查不了」一律降级成 false：这类类只有 stub jar 提供，
 * 夹具不收它们（见 `androidcompat-abi-refs.txt` 的头部）。
 */
internal object AbiRefs {
    /** 读夹具：剔除 `#` 注释与空行。[resource] 带不带前导 `/` 都行（ClassLoader 不认它）。 */
    fun load(
        resource: String,
        loader: ClassLoader,
    ): List<String> =
        loader.getResourceAsStream(resource.removePrefix("/"))!!
            .bufferedReader()
            .readLines()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") }

    /** 引用行在 [loader] 上是否可解析（字段按名字+类型，方法按名字+参数+返回类型）。 */
    fun resolves(
        line: String,
        loader: ClassLoader,
    ): Boolean =
        try {
            resolve(line, loader)
        } catch (_: ClassNotFoundException) {
            false
        } catch (_: LinkageError) {
            false
        }

    private fun resolve(
        line: String,
        loader: ClassLoader,
    ): Boolean {
        val kind = line.substringBefore(' ')
        val ref = line.substringAfter(' ')
        val owner = classFor(ref.substringBefore("->"), loader) ?: return false
        val member = ref.substringAfter("->")
        return when (kind) {
            "F" -> {
                val name = member.substringBefore(':')
                val type = classFor(member.substringAfter(':'), loader) ?: return false
                hierarchy(owner).any { cls -> cls.declaredFields.any { it.name == name && it.type == type } }
            }
            "M" -> {
                val name = member.substringBefore('(')
                val descriptor = member.substring(name.length)
                val params = parseParams(descriptor.substring(1, descriptor.indexOf(')')), loader) ?: return false
                val returns = classFor(descriptor.substringAfter(')'), loader) ?: return false
                if (name == "<init>") {
                    owner.declaredConstructors.any { it.parameterTypes.contentEquals(params) }
                } else {
                    hierarchy(owner).any { cls ->
                        cls.declaredMethods.any {
                            it.name == name && it.parameterTypes.contentEquals(params) && it.returnType == returns
                        }
                    }
                }
            }
            else -> false
        }
    }

    /** 描述符 → 类；解析不出来返回 null（缺类型本身就是「不可解析」）。 */
    fun classFor(
        descriptor: String,
        loader: ClassLoader,
    ): Class<*>? =
        when (descriptor) {
            "V" -> Void.TYPE
            "Z" -> java.lang.Boolean.TYPE
            "B" -> java.lang.Byte.TYPE
            "C" -> Character.TYPE
            "S" -> java.lang.Short.TYPE
            "I" -> Integer.TYPE
            "J" -> java.lang.Long.TYPE
            "F" -> java.lang.Float.TYPE
            "D" -> java.lang.Double.TYPE
            else ->
                try {
                    if (descriptor.startsWith("[")) {
                        Class.forName(descriptor.replace('/', '.'), false, loader)
                    } else {
                        Class.forName(descriptor.substring(1, descriptor.length - 1).replace('/', '.'), false, loader)
                    }
                } catch (_: ClassNotFoundException) {
                    null
                } catch (_: LinkageError) {
                    null
                }
        }

    private fun hierarchy(start: Class<*>): Sequence<Class<*>> =
        sequence {
            val seen = HashSet<Class<*>>()
            val queue = ArrayDeque(listOf(start))
            while (queue.isNotEmpty()) {
                val cls = queue.removeFirst()
                if (!seen.add(cls)) continue
                yield(cls)
                cls.superclass?.let(queue::add)
                queue.addAll(cls.interfaces)
            }
        }

    private fun parseParams(
        spec: String,
        loader: ClassLoader,
    ): Array<Class<*>>? {
        val result = mutableListOf<Class<*>>()
        var i = 0
        while (i < spec.length) {
            var end = i
            while (spec[end] == '[') end++
            end = if (spec[end] == 'L') spec.indexOf(';', end) + 1 else end + 1
            result += classFor(spec.substring(i, end), loader) ?: return null
            i = end
        }
        return result.toTypedArray()
    }
}
