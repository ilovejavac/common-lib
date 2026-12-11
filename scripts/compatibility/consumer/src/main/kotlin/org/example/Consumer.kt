package org.example

import com.dev.lib.Ok
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

class Consumer {
    fun value(): String = runBlocking { async { Ok("transitive").value }.await() }
}
