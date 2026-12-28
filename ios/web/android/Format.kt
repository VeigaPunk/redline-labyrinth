package kotlin.text

/** `%d`, `%06d` and `%,d`: the conversions the games use. */
fun String.format(vararg args: Any?): String {
    var next = 0
    return Regex("%(,?)(0?)(\\d*)d").replace(this) { m ->
        val (group, zero, width) = m.destructured
        var digits = args[next++].toString()
        if (group.isNotEmpty()) digits = digits.replace(Regex("\\B(?=(\\d{3})+$)"), ",")
        if (width.isEmpty()) digits else digits.padStart(width.toInt(), if (zero.isEmpty()) ' ' else '0')
    }
}
