package com.exmore.app.appcore

/** Pure HTTP resume checks, shared with transport tests. Strong ETags bind Range when supplied; a pinned digest/length and exact range remain mandatory. */
object ResumeProtocol {
    fun strongETag(value: String?): Boolean = value != null && value.length in 2..512 &&
        value.startsWith('"') && value.endsWith('"') && value.substring(1,value.length-1).none { it == '"' || it.code < 33 || it.code == 127 }
    fun validRange(header: String?, offset: Long, total: Long, bodyLength: Long): Boolean {
        val m = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matchEntire(header ?: "") ?: return false
        val start = m.groupValues[1].toLongOrNull() ?: return false
        val end = m.groupValues[2].toLongOrNull() ?: return false
        val full = m.groupValues[3].toLongOrNull() ?: return false
        return offset > 0 && start == offset && end >= start && end < full && full == total &&
            (bodyLength == -1L || bodyLength == end - start + 1)
    }
}
