package com.samco.trackandgraph.backupandrestore.dto

import android.net.Uri
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

data class AutoBackupInfo(
    val uri: Uri,
    val nextScheduled: OffsetDateTime,
    val interval: Int,
    val units: ChronoUnit,
    val lastSuccessful: OffsetDateTime?
)