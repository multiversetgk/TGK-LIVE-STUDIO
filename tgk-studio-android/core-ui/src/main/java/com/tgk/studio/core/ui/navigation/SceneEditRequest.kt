package com.tgk.studio.core.ui.navigation

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * One-shot "open the Scene edit canvas" request. The Studio tab (a different feature module) sets it and
 * navigates to LIVE, whose screen owns the editor dialog and consumes the request.
 */
object SceneEditRequest {
    val pending = MutableStateFlow(false)
}
