package com.kirayabook.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue

/** Screens on top of the three tabs. */
sealed class Screen {
    data object Main : Screen()
    data class Tenant(val id: String) : Screen()
    data class TenantForm(val tenancyId: String? = null, val bedId: String? = null) : Screen()
    data class Room(val id: String) : Screen()
    data class Readings(val propertyId: String) : Screen()
    data class MoveOut(val id: String) : Screen()
    data class Reminders(val propertyId: String?) : Screen()
    data class Receipt(val tenancyId: String, val paymentId: String) : Screen()
    data object Reports : Screen()
    data object Expenses : Screen()
    data object Settings : Screen()
    data object Backup : Screen()
    data object Properties : Screen()
    data class PropertyEdit(val id: String) : Screen()
    data object NewProperty : Screen()
    data object Templates : Screen()
}

/** A tiny back stack. Tab 0 = Kiraya, 1 = Rooms, 2 = More. */
class Nav {
    val stack = mutableStateListOf<Screen>(Screen.Main)
    var tab by mutableIntStateOf(0)

    val top: Screen get() = stack.last()

    fun push(s: Screen) { stack.add(s) }

    /** Replaces the top screen (e.g. the tenant form becomes the tenant screen). */
    fun replace(s: Screen) {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
        stack.add(s)
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    fun home(tab: Int = 0) {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        this.tab = tab
    }
}
