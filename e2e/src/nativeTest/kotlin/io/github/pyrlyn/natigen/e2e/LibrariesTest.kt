package io.github.pyrlyn.natigen.e2e

import cnames.structs.sqlite3
import cnames.structs.sqlite3_stmt

import e2e.curl.curl_easy_cleanup
import e2e.curl.curl_easy_escape
import e2e.curl.curl_easy_init
import e2e.curl.curl_free
import e2e.curl.curl_version
import e2e.sqlite3.SQLITE_OK
import e2e.sqlite3.SQLITE_ROW
import e2e.sqlite3.sqlite3_close
import e2e.sqlite3.sqlite3_column_int
import e2e.sqlite3.sqlite3_exec
import e2e.sqlite3.sqlite3_finalize
import e2e.sqlite3.sqlite3_open
import e2e.sqlite3.sqlite3_prepare_v2
import e2e.sqlite3.sqlite3_step
import e2e.zlib.Z_OK
import e2e.zlib.compress
import e2e.zlib.compressBound
import e2e.zlib.uncompress
import e2e.zlib.zlibVersion
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Calls each library through bindings built from natigen's .def files. */
class LibrariesTest {
    @Test
    fun zlibRoundTrips(): Unit = memScoped {
        assertTrue(zlibVersion()!!.toKString().isNotEmpty())
        val input = "natigen ".repeat(REPEAT).encodeToByteArray()
        val bound = compressBound(input.size.toULong())
        val compressed = allocArray<UByteVar>(bound.toInt())
        val compressedSize = alloc<ULongVar>().apply { value = bound }
        input.usePinned { assertEquals(Z_OK, compress(compressed, compressedSize.ptr, it.addressOf(0).reinterpret(), input.size.toULong())) }
        val restored = allocArray<UByteVar>(input.size)
        val restoredSize = alloc<ULongVar>().apply { value = input.size.toULong() }
        assertEquals(Z_OK, uncompress(restored, restoredSize.ptr, compressed, compressedSize.value))
        assertEquals(input.decodeToString(), restored.readBytes(input.size).decodeToString())
    }

    @Test
    fun sqliteRunsAQuery(): Unit = memScoped {
        val db = alloc<CPointerVar<sqlite3>>()
        assertEquals(SQLITE_OK, sqlite3_open(":memory:", db.ptr))
        val connection = assertNotNull(db.value)
        try {
            val sql = "CREATE TABLE t(x INTEGER); INSERT INTO t VALUES (1), (2), (3);"
            assertEquals(SQLITE_OK, sqlite3_exec(connection, sql, null, null, null))
            val statement = alloc<CPointerVar<sqlite3_stmt>>()
            assertEquals(SQLITE_OK, sqlite3_prepare_v2(connection, "SELECT SUM(x) FROM t", -1, statement.ptr, null))
            assertEquals(SQLITE_ROW, sqlite3_step(statement.value))
            assertEquals(EXPECTED_SUM, sqlite3_column_int(statement.value, 0))
            sqlite3_finalize(statement.value)
        } finally {
            sqlite3_close(connection)
        }
    }

    @Test
    fun curlEscapesAUrl() {
        assertTrue(curl_version()!!.toKString().startsWith("libcurl/"))
        val handle = assertNotNull(curl_easy_init())
        try {
            val escaped = assertNotNull(curl_easy_escape(handle, "a b&c", 0))
            assertEquals("a%20b%26c", escaped.toKString())
            curl_free(escaped)
        } finally {
            curl_easy_cleanup(handle)
        }
    }

    private companion object {
        const val REPEAT = 64
        const val EXPECTED_SUM = 6
    }
}
