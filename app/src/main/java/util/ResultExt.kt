package com.example.meditakip.util

import kotlinx.coroutines.CancellationException

/** Hatayı Result'a çevirir, ama coroutine iptalini yutmaz. */
inline fun <T> resultOf(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }