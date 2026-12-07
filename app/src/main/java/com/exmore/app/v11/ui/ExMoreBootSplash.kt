package com.exmore.app.v11.ui

import androidx.compose.runtime.Composable

/** The static frame used when the app must wait without playing its entrance motion. */
@Composable
internal fun ExMoreBootSplash() = ExMoreOpeningArtwork(progress = 1f)
