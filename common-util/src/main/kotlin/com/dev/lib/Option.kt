package com.dev.lib

sealed class Option<out T : Any> {

    fun orElseThrow(): T = when (this) {
        is None -> throw NoSuchElementException("Option is None")
        is Some -> value
    }

    fun orElseThrow(exception: () -> Throwable): T = when (this) {
        is None -> throw exception()
        is Some -> value
    }
}

data object None : Option<Nothing>()

data class Some<T : Any>(val value: T) : Option<T>()