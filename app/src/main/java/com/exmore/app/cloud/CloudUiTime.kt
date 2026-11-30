package com.exmore.app.cloud

internal fun cloudUiTime(millis: Long,arabic: Boolean): String = java.time.format.DateTimeFormatter
    .ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM)
    .withLocale(if(arabic)java.util.Locale("ar") else java.util.Locale.ENGLISH)
    .withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.ofEpochMilli(millis))
