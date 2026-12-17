package com.example.meditakip.ui

import com.example.meditakip.model.UserRole

object Routes {
    const val LOADING = "loading"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val USER_HOME = "user_home"
    const val MANAGER_HOME = "manager_home"
    const val ADMIN_HOME = "admin_home"
}

fun homeRouteFor(role: UserRole): String = when (role) {
    UserRole.USER -> Routes.USER_HOME
    UserRole.MANAGER -> Routes.MANAGER_HOME
    UserRole.ADMIN -> Routes.ADMIN_HOME
}