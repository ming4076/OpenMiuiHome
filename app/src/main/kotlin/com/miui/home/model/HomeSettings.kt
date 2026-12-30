package com.miui.home.model

object Preference {
    const val APPEARANCE = "appearance_style"
    const val IOS_SHOW_SEARCH = "ios_show_home_search"
    const val IOS_LIBRARY_BADGES = "ios_badges_in_app_library"
    const val IOS_ADD_TO_HOME = "ios_add_to_home"
    const val IOS_LARGE_ICONS = "ios_large_icons"
    const val IOS_DOCK_RECENTS = "ios_dock_recents"
    const val IOS_DOCK_LIBRARY = "ios_dock_library"
    const val MODE = "launcher_mode"
    internal const val BEFORE_SIMPLE = "mode_before_simple"
    const val NO_WORD = "no_word_model"
    const val LOCK = "lock_layout"
    const val FILL = "auto_fill_empty"
    const val DOUBLE_TAP = "double_tap_lock"
    const val GRID = "screen_grid"
    const val UP = "slide_up_gesture"
    const val DOWN = "pull_down_gesture"
    const val ASSISTANT = "personal_assistant"
    const val SEARCH = "key_home_screen_search_bar"
    const val DOCK_ASSISTANT = "launcher_xiaoai_icon_status"
    const val DOCK_SEARCH = "launcher_search_icon_status"
    const val SPEED = "miui_home_animation_rate"
    const val EFFECT = "screen_transition"
    const val SCALE = "iconCurrentScale"
    const val RECENTS = "recents_layout_style"
    const val DRAWER_COLOR = "drawer_color"
    const val DRAWER_ALPHA = "drawer_alpha"
    const val DRAWER_CATEGORIES = "drawer_categories"
    const val SHOW_SUGGESTIONS = "drawer_suggestions"
    const val DRAWER_SCROLL = "drawer_scroll"
    const val ADD_TO_HOME = "add_to_home"
    const val BADGES = "badges"
    const val AUTO_SEARCH = "auto_search"
    const val COLOR_FILTER = "all_apps_color_filter_switch"
    const val COLOR_ANIMATION = "key_color_group_anim_open"
    const val MEMORY = "show_memory"
    const val HIDDEN = "hidden_apps"
    const val PROTECTED = "protected_tasks"
    const val BLURRED = "blurred_tasks"

    val taskStyles = listOf("vertical", "horizontal", "stack")
    val tabletTaskStyles = taskStyles.take(2)
    internal val appearanceLayouts = setOf("ios:desktop", "ios:drawer", "ios:pad:desktop", "ios:pad:drawer")
    val pageEffects = linkedMapOf(
        "1" to "slide", "2" to "fade", "3" to "carousel", "5" to "page",
        "7" to "stack", "8" to "rotate", "4" to "cube",
    )
    val toolKeys = setOf(NO_WORD, FILL, LOCK, DOUBLE_TAP, GRID, UP, DOWN, ASSISTANT, MODE)
    val choices = mapOf(
        APPEARANCE to listOf("miuix", "ios"),
        MODE to listOf("desktop", "drawer", "elderlyMan"),
        NO_WORD to listOf("off", "all", "widget_only"),
        UP to listOf("global_search", "content_center", "no_action"),
        DOWN to listOf("notification_bar", "pull_down_global_search"),
        SEARCH to listOf("2", "3", "1", "4", "0"),
        SPEED to listOf("0", "1", "2"),
        EFFECT to pageEffects.values.toList(),
        RECENTS to taskStyles,
        DRAWER_COLOR to listOf("system", "light", "dark"),
        DRAWER_SCROLL to listOf("bar", "letters"),
    )
    val toggles = mapOf(
        LOCK to false, FILL to true, DOUBLE_TAP to false, ASSISTANT to true,
        DRAWER_CATEGORIES to true, SHOW_SUGGESTIONS to true, ADD_TO_HOME to true,
        COLOR_FILTER to false, COLOR_ANIMATION to false,
        BADGES to true, AUTO_SEARCH to false, MEMORY to false, DOCK_ASSISTANT to true, DOCK_SEARCH to true,
        IOS_SHOW_SEARCH to true, IOS_LIBRARY_BADGES to false, IOS_ADD_TO_HOME to true,
        IOS_LARGE_ICONS to false, IOS_DOCK_RECENTS to true, IOS_DOCK_LIBRARY to true,
    )
}

data class HomeState(
    val workspace: Workspace,
    val preferences: Map<String, String> = emptyMap(),
    val savedLayouts: Map<String, Workspace> = emptyMap(),
    internal val layoutOverride: String? = null,
) {
    val appearance get() = get(Preference.APPEARANCE).takeIf { it in Preference.choices.getValue(Preference.APPEARANCE) } ?: "miuix"
    val iosAppearance get() = appearance == "ios"
    internal val iosHome get() = iosAppearance && !simple && !laptop
    val mode get() = get(Preference.MODE)
    val drawer get() = mode == "drawer"
    val laptop get() = mode == LAPTOP
    internal val layoutKey get() = layoutOverride ?: mode
    private fun stackKey(id: Long) = "widget_stack_top_id_${layoutKey}_$id"

    // The provider, backups and system preferences always see the primary layout.
    internal fun primaryLayout(): HomeState {
        val key = layoutOverride ?: return this
        return copy(
            workspace = savedLayouts[mode] ?: workspace,
            savedLayouts = savedLayouts - mode + (key to workspace),
            layoutOverride = null,
        )
    }

    internal fun addsNewApps(layout: String = layoutKey): Boolean = when {
        layout in Preference.appearanceLayouts -> enabled(Preference.IOS_ADD_TO_HOME)
        layout == "drawer" -> enabled(Preference.ADD_TO_HOME)
        else -> true
    }

    fun stackTop(id: Long, members: List<Item> = workspace.children(id)): Item? {
        val selected = preferences[stackKey(id)]?.toLongOrNull()
        return members.firstOrNull { it.id == selected } ?: members.firstOrNull()
    }

    fun selectStackWidget(id: Long, member: Long): HomeState {
        if (workspace.items.none { it.id == member && it.cell.container == id && it.isWidget }) return this
        val key = stackKey(id)
        val selected = if (workspace.children(id).firstOrNull()?.id == member) preferences - key
            else preferences + (key to member.toString())
        return copy(preferences = selected)
    }

    internal fun clearMissingStackSelections(): HomeState {
        val prefix = "widget_stack_top_id_${layoutKey}_"
        val missing = preferences.filter { (key, value) ->
            if (!key.startsWith(prefix)) return@filter false
            val stackId = key.removePrefix(prefix).toLongOrNull()
            val widgetId = value.toLongOrNull()
            workspace.items.none { it.id == widgetId && it.cell.container == stackId && it.isWidget }
        }
        return if (missing.isEmpty()) this else copy(preferences = preferences - missing.keys)
    }

    internal fun restoreOrganization(saved: HomeState): HomeState {
        val target = if (layoutOverride != null) saved.savedLayouts[layoutOverride] ?: return this else saved.workspace
        require(mode == saved.mode && workspace.grid == target.grid)
        val restored = target.items.filter(Item::isStack).map { stackKey(it.id) }.toSet()
        val selections = saved.preferences.filterKeys { it in restored }
        return copy(workspace = target, preferences = preferences - restored + selections)
    }

    val simple get() = mode == "elderlyMan"
    val locked get() = enabled(Preference.LOCK)
    val maximumScale get() = when (workspace.grid.columns) {
        3 -> .72f
        4 -> .69f
        else -> .68f
    }
    val defaultScale get() = when (workspace.grid.columns) {
        3 -> .69f
        4 -> .6506969f
        else -> .65f
    }
    val iconScale get() = get(Preference.SCALE).toFloatOrNull()?.coerceIn(.52f, maximumScale) ?: defaultScale
    val iconProgress: Float get() {
        val delta = iconScale - defaultScale
        val span = if (delta < 0f) defaultScale - .52f else maximumScale - defaultScale
        return (.5f + .5f * delta / span).coerceIn(0f, 1f)
    }

    fun iconScaleAt(progress: Float): Float {
        val span = if (progress < .5f) defaultScale - .52f else maximumScale - defaultScale
        return defaultScale + (progress.coerceIn(0f, 1f) * 2f - 1f) * span
    }

    val hidden by lazy(LazyThreadSafetyMode.PUBLICATION) { entries(Preference.HIDDEN) }
    val durationScale get() = if (iosHome) 1f else when (get(Preference.SPEED)) {
        "1" -> .86f
        "2" -> .75f
        else -> 1f
    }

    fun get(key: String): String {
        if (key == Preference.GRID) return workspace.grid.toString()
        return preferences[key] ?: when (key) {
            Preference.RECENTS -> "stack"
            Preference.DRAWER_SCROLL -> "letters"
            Preference.SCALE -> defaultScale.toString()
            Preference.DRAWER_ALPHA -> "1"
            else -> Preference.choices[key]?.first() ?: Preference.toggles[key]?.toString().orEmpty()
        }
    }

    fun enabled(key: String): Boolean {
        if (laptop && key == Preference.ASSISTANT) return false
        if (simple && (key == Preference.ASSISTANT || key == Preference.DOUBLE_TAP || key == Preference.BADGES)) return false
        return get(key) == "true"
    }
    fun entries(key: String) = get(key).split('\n').filterTo(linkedSetOf()) { it.isNotEmpty() }

    fun toggleEntry(key: String, entry: String): HomeState {
        val list = entries(key)
        if (!list.add(entry)) list.remove(entry)
        return copy(preferences = preferences + (key to list.joinToString("\n")))
    }

    fun ownsWidget(id: Int) = id > 0 && (workspace.items.any { it.type == ItemType.WIDGET && it.widgetId == id } ||
        savedLayouts.values.any { layout -> layout.items.any { it.type == ItemType.WIDGET && it.widgetId == id } })

    // Versions 1-3 of open_home.db used two native placeholder values for local widgets.
    internal fun upgradeBuiltIns(): HomeState = updateLayouts { _, layout ->
        layout.copy(items = layout.items.map { item ->
            when {
                item.widgetId >= 0 || item.provider != null -> item
                item.type == ItemType.WIDGET_SEARCH -> {
                    val clock = Gadget.entries.firstOrNull {
                        it.clockSize != null && it.spanX == item.spanX && it.spanY == item.spanY
                    } ?: Gadget.Clock
                    item.copy(type = ItemType.GADGET, widgetId = clock.id)
                }
                item.type == ItemType.WIDGET_PHOTO_FRAME -> item.copy(type = ItemType.WEATHER)
                else -> item
            }
        })
    }

    fun remapWidgets(ids: Map<Int, Int>): HomeState = updateLayouts { _, layout ->
        val items = layout.items.map { item ->
            val next = ids[item.widgetId]
            if (item.type == ItemType.WIDGET && next != null && next > 0) item.copy(widgetId = next) else item
        }
        layout.copy(items = items)
    }

    fun updateLayouts(transform: (String, Workspace) -> Workspace) = copy(
        workspace = transform(layoutKey, workspace),
        savedLayouts = savedLayouts.mapValues { (mode, layout) -> transform(mode, layout) }
    )

    fun setting(key: String, value: String): HomeState? {
        if (layoutOverride != null && (key == Preference.MODE || key == Preference.APPEARANCE || key == Preference.GRID)) {
            return primaryLayout().setting(key, value)
        }
        if (laptop && (key == Preference.MODE || key == Preference.GRID)) return null
        if (key !in Preference.toggles && key !in Preference.choices && key !in setOf(
                Preference.GRID, Preference.SCALE, Preference.DRAWER_ALPHA)) return null
        if (get(key) == value) return this
        if (key == Preference.GRID) {
            val grid = Grid.parse(value) ?: return null
            if (grid.columns !in 3..8 || grid.rows !in 4..12) return null
            val next = copy(workspace = workspace.changeGrid(grid))
            return if (kotlin.math.abs(iconScale - defaultScale) < .001f)
                next.copy(preferences = preferences - Preference.SCALE) else next
        }
        val valid = when (key) {
            Preference.DRAWER_ALPHA -> value.toFloatOrNull()?.let { it in 0f..1f } == true
            Preference.SCALE -> value.toFloatOrNull()?.let { it in .52f..maximumScale } == true
            in Preference.toggles -> value.toBooleanStrictOrNull() != null
            else -> value in Preference.choices[key].orEmpty()
        }
        if (!valid) return null
        val updated = preferences + (key to value)
        if (key != Preference.MODE) return copy(preferences = updated)
        val layout = when {
            value == "elderlyMan" -> (savedLayouts[value] ?: workspace).simpleLayout()
            value in savedLayouts -> savedLayouts.getValue(value)
            simple -> savedLayouts["desktop"] ?: workspace.changeGrid(Grid.parse(get("previousGrid")) ?: Grid(4, 6))
            else -> workspace
        }
        val prefs = if (value == "elderlyMan") updated + (Preference.BEFORE_SIMPLE to mode)
            else updated - Preference.BEFORE_SIMPLE
        return HomeState(layout, prefs - "previousGrid", savedLayouts - value + (mode to workspace))
    }
}
